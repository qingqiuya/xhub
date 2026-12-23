package xhub

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jediterm.core.util.TermSize
import com.jediterm.terminal.TerminalColor
import com.jediterm.terminal.TextStyle
import com.jediterm.terminal.TtyConnector
import com.jediterm.terminal.ui.JediTermWidget
import com.jediterm.terminal.ui.settings.DefaultSettingsProvider
import java.awt.Font
import java.io.File
import com.pty4j.PtyProcess
import com.pty4j.PtyProcessBuilder
import com.pty4j.WinSize
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/** 把 pty4j 的 PTY 进程接到 JediTerm 的 TtyConnector 上（Linux / Windows 同一套）。 */
private class PtyTtyConnector(
    private val process: PtyProcess,
    private val charset: Charset = StandardCharsets.UTF_8,
    private val label: String,
) : TtyConnector {
    private val reader = process.inputStream.reader(charset)
    private val writer = process.outputStream

    override fun read(buf: CharArray, offset: Int, length: Int): Int = reader.read(buf, offset, length)

    override fun write(bytes: ByteArray) {
        writer.write(bytes)
        writer.flush()
    }

    override fun write(text: String) = write(text.toByteArray(charset))

    override fun isConnected(): Boolean = process.isAlive

    override fun waitFor(): Int = process.waitFor()

    override fun ready(): Boolean = reader.ready()

    override fun getName(): String = label

    override fun close() {
        runCatching { process.destroy() }
    }

    override fun resize(termSize: TermSize) {
        runCatching { process.setWinSize(WinSize(termSize.columns, termSize.rows)) }
    }
}

/** 暗色终端配主题色，跟 XHub 黑底面板保持一致。 */
private class XHubTerminalSettings : DefaultSettingsProvider() {
    private val darkStyle = TextStyle(TerminalColor.rgb(0xE6, 0xEC, 0xF2), TerminalColor.rgb(0x0B, 0x0D, 0x10))

    override fun getDefaultStyle(): TextStyle = darkStyle
    override fun getDefaultForeground(): TerminalColor = darkStyle.foreground!!
    override fun getDefaultBackground(): TerminalColor = darkStyle.background!!
    override fun getTerminalFont(): Font = Font("Monospaced", Font.PLAIN, 14)
    override fun getTerminalFontSize(): Float = 14f
}

/** 有 ssh 别名就走 ~/.ssh/config（自带 IdentityFile / ProxyJump / KexAlgorithms）；VPS 走 user@host。 */
fun sshCommandFor(d: Device): List<String> {
    val args = mutableListOf("ssh")
    if (d.port != 22) {
        args += "-p"
        args += d.port.toString()
    }
    args += (d.sshAlias ?: "${d.user}@${d.host}")
    return args
}

/** 本地 shell（Windows 用 PowerShell）。 */
fun localShellCommand(): List<String> {
    if (System.getProperty("os.name").lowercase().contains("win")) return listOf("powershell.exe")
    val shell = System.getenv("SHELL")?.takeIf { it.isNotBlank() } ?: "/bin/bash"
    return listOf(shell, "-l")
}

/** 一个终端标签：PTY 进程 + JediTerm 组件，切标签/关标签都由它管理。 */
class TerminalSession(
    val id: String,
    val title: String,
    val subtitle: String,
    val widget: JediTermWidget,
    private val process: PtyProcess,
) {
    fun close() {
        runCatching { widget.stop() }
        runCatching { widget.close() }
        runCatching { process.destroy() }
    }
}

fun createTerminalSession(
    id: String,
    title: String,
    subtitle: String,
    cmd: List<String>,
    workDir: File? = null,
): TerminalSession {
    val env = HashMap(System.getenv())
    env["TERM"] = "xterm-256color"
    if (env["LANG"].isNullOrBlank()) env["LANG"] = "en_US.UTF-8"

    val pb = PtyProcessBuilder(cmd.toTypedArray())
        .setEnvironment(env)
        .setInitialColumns(110)
        .setInitialRows(32)
        .setConsole(false)
        .setUseWinConPty(true)
    if (workDir != null && workDir.isDirectory) {
        runCatching { pb.setDirectory(workDir.absolutePath) }
    }
    val process = pb.start()

    val widget = JediTermWidget(110, 32, XHubTerminalSettings())
    widget.setTtyConnector(PtyTtyConnector(process, StandardCharsets.UTF_8, cmd.joinToString(" ")))
    widget.start()
    return TerminalSession(id, title, subtitle, widget, process)
}

/** 把一个 TerminalSession 的 Swing 组件挂到 Compose 里（切标签时自动从旧容器摘下来）。 */
@Composable
fun TerminalPane(session: TerminalSession, modifier: Modifier = Modifier) {
    Box(modifier.background(Color(0xFF0B0D10))) {
        key(session.id) {
            SwingPanel(
                modifier = Modifier.fillMaxSize(),
                background = Color(0xFF0B0D10),
                factory = {
                    val w = session.widget
                    (w.parent as? java.awt.Container)?.remove(w)
                    w
                },
            )
        }
    }
}

/** 底部终端区：多标签 + 新建本地终端 + 收起/展开。 */
@Composable
fun TerminalDock(
    sessions: List<TerminalSession>,
    activeId: String?,
    expanded: Boolean,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onNewLocal: () -> Unit,
    onToggleExpand: () -> Unit,
    onHide: () -> Unit,
) {
    val active = sessions.firstOrNull { it.id == activeId } ?: sessions.firstOrNull()
    Column(
        Modifier
            .fillMaxWidth()
            .height(if (expanded) 460.dp else 280.dp)
            .background(Panel)
            .border(1.dp, Line, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(38.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                sessions.forEach { s ->
                    val activeTab = s.id == active?.id
                    Row(
                        Modifier
                            .padding(end = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (activeTab) PanelHi else Color.Transparent)
                            .border(1.dp, if (activeTab) Accent.copy(alpha = 0.5f) else Line, RoundedCornerShape(8.dp))
                            .clickable { onSelect(s.id) }
                            .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            s.title,
                            color = if (activeTab) TextPri else TextSec,
                            fontSize = 12.sp,
                            fontWeight = if (activeTab) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "✕",
                            color = TextSec,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { onClose(s.id) }.padding(2.dp),
                        )
                    }
                }
                Box(
                    Modifier
                        .padding(start = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(PanelHi)
                        .border(1.dp, Line, RoundedCornerShape(8.dp))
                        .clickable(onClick = onNewLocal)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text("＋ 本地终端", color = Ok, fontSize = 12.sp)
                }
            }
            Text(
                if (expanded) "收起" else "展开",
                color = Accent,
                fontSize = 12.sp,
                modifier = Modifier.clickable(onClick = onToggleExpand).padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Text(
                "隐藏",
                color = TextSec,
                fontSize = 12.sp,
                modifier = Modifier.clickable(onClick = onHide).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Box(Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp, bottom = 8.dp).clip(RoundedCornerShape(8.dp))) {
            if (active != null) {
                TerminalPane(active, Modifier.fillMaxSize())
            } else {
                Text("终端已关闭，点「＋ 本地终端」或从设备详情打开 SSH。", color = TextSec, fontSize = 12.sp, modifier = Modifier.padding(14.dp))
            }
        }
    }
}
