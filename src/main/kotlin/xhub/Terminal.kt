package xhub

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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

private fun createTerminalWidget(d: Device, cmd: List<String>): JediTermWidget {
    val env = HashMap(System.getenv())
    env["TERM"] = "xterm-256color"
    if (env["LANG"].isNullOrBlank()) env["LANG"] = "en_US.UTF-8"

    val process = PtyProcessBuilder(cmd.toTypedArray())
        .setEnvironment(env)
        .setInitialColumns(110)
        .setInitialRows(32)
        .setConsole(false)
        .setUseWinConPty(true)
        .start()

    val widget = JediTermWidget(110, 32, XHubTerminalSettings())
    widget.setTtyConnector(PtyTtyConnector(process, StandardCharsets.UTF_8, cmd.joinToString(" ")))
    widget.start()
    return widget
}

@Composable
fun RowScope.TerminalScreen(d: Device, status: DeviceStatus, onBack: () -> Unit) {
    val cmd = remember(d.id) { sshCommandFor(d) }
    var widget by remember(d.id) { mutableStateOf<JediTermWidget?>(null) }
    var err by remember(d.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(d.id) {
        try {
            widget = createTerminalWidget(d, cmd)
        } catch (t: Throwable) {
            err = t.message ?: t.toString()
        }
    }

    DisposableEffect(d.id) {
        onDispose {
            widget?.let {
                runCatching { it.stop() }
                runCatching { it.close() }
            }
        }
    }

    Column(Modifier.weight(1f).fillMaxHeight().background(Bg)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(PanelHi)
                    .border(1.dp, Line, RoundedCornerShape(8.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) { Text("← 返回", color = TextPri, fontSize = 12.sp) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("${d.name} · ${d.host}", color = TextPri, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(cmd.joinToString(" "), color = TextSec, fontSize = 11.sp)
            }
            StatusPill(status)
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0B0D10)),
        ) {
            val w = widget
            if (err != null) {
                Text("启动 SSH 失败：${err}", color = Err, fontSize = 13.sp, modifier = Modifier.padding(20.dp))
            } else if (w == null) {
                Text("正在连接 ${d.name} …", color = TextSec, fontSize = 13.sp, modifier = Modifier.padding(20.dp))
            } else {
                SwingPanel(
                    modifier = Modifier.fillMaxSize(),
                    background = Color(0xFF0B0D10),
                    factory = { w },
                )
            }
        }
    }
}
