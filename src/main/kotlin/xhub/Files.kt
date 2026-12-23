package xhub

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.nio.charset.StandardCharsets

/** 打开在编辑器里的一份文档。 */
class OpenDoc(val file: File) {
    var content by mutableStateOf("")
    var saved by mutableStateOf("")
    var readOnly by mutableStateOf(false)
    var notice by mutableStateOf<String?>(null)
    val dirty: Boolean get() = !readOnly && content != saved
    val name: String get() = file.name

    fun save() {
        if (readOnly) return
        try {
            file.writeText(content, StandardCharsets.UTF_8)
            Audit.append(AuditType.FILE, file.absolutePath, "保存文件")
            saved = content
            notice = null
        } catch (t: Throwable) {
            notice = "保存失败：" + (t.message ?: "")
        }
    }

    fun reload() {
        if (!file.exists() || !file.isFile) {
            notice = "文件不存在：" + file.absolutePath
            return
        }
        loadInto(this)
    }
}

private fun loadInto(doc: OpenDoc) {
    val f = doc.file
    try {
        val size = f.length()
        if (size > 1_500_000) {
            doc.readOnly = true
            doc.notice = "文件太大（${size / 1024} KB），只读展示，可用系统应用打开。"
            doc.content = ""
            doc.saved = ""
            return
        }
        val bytes = f.readBytes()
        val binary = bytes.take(8192).any { it == 0.toByte() }
        if (binary) {
            doc.readOnly = true
            doc.notice = "二进制文件，不提供文本编辑，可用系统应用打开。"
            doc.content = ""
            doc.saved = ""
            return
        }
        val text = String(bytes, StandardCharsets.UTF_8)
        doc.readOnly = false
        doc.notice = null
        doc.content = text
        doc.saved = text
    } catch (t: Throwable) {
        doc.readOnly = true
        doc.notice = "读取失败：" + (t.message ?: "")
    }
}

/** 文件管理状态（App 级持有，切页面不丢打开的文件）。 */
class FilesState(initialDir: File) {
    var dir by mutableStateOf(if (initialDir.isDirectory) initialDir else File(System.getProperty("user.home")))
    val docs = mutableStateListOf<OpenDoc>()
    var active by mutableStateOf<OpenDoc?>(null)
    var tick by mutableStateOf(0)

    fun refresh() {
        tick++
    }

    fun navigate(f: File) {
        if (f.isDirectory) {
            dir = f
            tick++
        }
    }

    fun open(f: File) {
        if (!f.isFile) return
        val found = docs.firstOrNull { it.file.absolutePath == f.absolutePath }
        if (found != null) {
            active = found
            return
        }
        val doc = OpenDoc(f)
        loadInto(doc)
        docs += doc
        active = doc
    }

    fun close(doc: OpenDoc) {
        docs.remove(doc)
        if (active === doc) active = docs.lastOrNull()
    }
}

private fun humanSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
}

private fun openWithSystem(f: File): String? = try {
    if (System.getProperty("os.name").lowercase().contains("win")) {
        ProcessBuilder("cmd", "/c", "start", "", f.absolutePath).start()
    } else {
        ProcessBuilder("xdg-open", f.absolutePath).start()
    }
    null
} catch (t: Throwable) {
    "打开失败：" + (t.message ?: "")
}

@Composable
fun FilesView(
    files: FilesState,
    onOpenTerminal: (File) -> Unit,
) {
    var selected by remember { mutableStateOf<File?>(null) }
    var showHidden by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<String?>(null) } // "newfile" / "newdir" / "rename"
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(files.dir) {
        selected = null
        confirmDelete = false
    }

    val entries = remember(files.dir, files.tick, showHidden) {
        files.dir.listFiles()
            ?.filter { showHidden || !it.name.startsWith(".") }
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            ?: emptyList()
    }

    Row(Modifier.fillMaxSize()) {
        // ── 左侧：目录列表 ──────────────────────────────
        Column(Modifier.width(300.dp).fillMaxHeight().background(Panel).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("文件管理", color = TextPri, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                SmallBtn("上级") {
                    files.dir.parentFile?.let { files.navigate(it) }
                }
                Spacer(Modifier.width(6.dp))
                SmallBtn("刷新") { files.refresh() }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                files.dir.absolutePath,
                color = Accent,
                fontSize = 11.sp,
                maxLines = 2,
                lineHeight = 15.sp,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(PanelHi).padding(horizontal = 8.dp, vertical = 6.dp),
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallBtn("＋文件") { dialog = "newfile" }
                SmallBtn("＋目录") { dialog = "newdir" }
                SmallBtn("重命名") {
                    val s = selected
                    if (s != null) dialog = "rename" else msg = "先点选一个文件或目录"
                }
                SmallBtn("删除", danger = true) {
                    val s = selected
                    if (s == null) {
                        msg = "先点选一个文件或目录"
                    } else if (!confirmDelete) {
                        confirmDelete = true
                        msg = "再点一次「删除」确认删除 ${s.name}"
                    } else {
                        val ok = runCatching { s.deleteRecursively() }.getOrDefault(false)
                        Audit.append(AuditType.FILE, s.absolutePath, if (ok) "删除" else "删除未完成")
                        msg = if (ok) "已删除 ${s.name}" else "删除失败（权限？）"
                        confirmDelete = false
                        selected = null
                        files.refresh()
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallBtn("在终端打开") { onOpenTerminal(files.dir) }
                SmallBtn(if (showHidden) "隐藏点文件" else "显示点文件") { showHidden = !showHidden }
            }
            msg?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = Warn, fontSize = 11.sp, lineHeight = 15.sp)
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            Spacer(Modifier.height(4.dp))
            if (entries.isEmpty()) {
                Text("（空目录）", color = TextSec, fontSize = 12.sp, modifier = Modifier.padding(8.dp))
            }
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(entries, key = { it.absolutePath }) { f ->
                    val isSel = selected?.absolutePath == f.absolutePath
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSel) PanelHi else Color.Transparent)
                            .clickable {
                                selected = f
                                confirmDelete = false
                                msg = null
                                if (f.isDirectory) files.navigate(f) else files.open(f)
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (f.isDirectory) "▸" else "·", color = if (f.isDirectory) Accent else TextSec, fontSize = 12.sp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            f.name,
                            color = if (f.isDirectory) TextPri else TextSec,
                            fontSize = 12.sp,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        if (f.isFile) {
                            Text(humanSize(f.length()), color = TextSec.copy(alpha = 0.7f), fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        // ── 右侧：编辑器标签 + 编辑区 ────────────────────
        Column(Modifier.weight(1f).fillMaxHeight().background(Bg)) {
            Row(
                Modifier.fillMaxWidth().height(38.dp).background(Panel).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    files.docs.forEach { doc ->
                        val isActive = files.active === doc
                        Row(
                            Modifier
                                .padding(end = 4.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isActive) PanelHi else Color.Transparent)
                                .border(1.dp, if (isActive) Accent.copy(alpha = 0.5f) else Line, RoundedCornerShape(8.dp))
                                .clickable { files.active = doc }
                                .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(doc.name, color = if (isActive) TextPri else TextSec, fontSize = 12.sp, maxLines = 1)
                            if (doc.dirty) {
                                Spacer(Modifier.width(5.dp))
                                Text("●", color = Warn, fontSize = 9.sp)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("✕", color = TextSec, fontSize = 11.sp, modifier = Modifier.clickable { files.close(doc) }.padding(2.dp))
                        }
                    }
                }
            }

            val doc = files.active
            if (doc == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("没有打开的文件", color = TextSec, fontSize = 14.sp)
                        Spacer(Modifier.height(6.dp))
                        Text("左边点一个文件就能在这里看 / 改（Ctrl+S 保存）", color = TextSec.copy(alpha = 0.7f), fontSize = 12.sp)
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(doc.file.absolutePath, color = TextSec, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    SmallBtn("保存", disabled = !doc.dirty) { doc.save() }
                    SmallBtn("重新加载") { doc.reload() }
                    SmallBtn("用系统应用打开") { openWithSystem(doc.file)?.let { msg = it } }
                }
                doc.notice?.let {
                    Text(it, color = Warn, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                }
                if (doc.readOnly) {
                    Box(
                        Modifier.fillMaxSize().padding(12.dp).clip(RoundedCornerShape(8.dp)).background(Panel).border(1.dp, Line, RoundedCornerShape(8.dp)).padding(16.dp),
                    ) {
                        Text(
                            doc.notice ?: "只读",
                            color = TextSec,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                } else {
                    val focus = remember(doc) { FocusRequester() }
                    LaunchedEffect(doc.file.absolutePath) {
                        runCatching { focus.requestFocus() }
                    }
                    val lineCount = remember(doc.content) { doc.content.count { it == '\n' } + 1 }
                    val gutter = remember(lineCount) { (1..lineCount).joinToString("\n") }
                    val vScroll = rememberScrollState()
                    val hScroll = rememberScrollState()
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Panel)
                            .border(1.dp, Line, RoundedCornerShape(8.dp)),
                    ) {
                        Row(
                            Modifier.fillMaxSize().verticalScroll(vScroll).horizontalScroll(hScroll).padding(10.dp),
                        ) {
                            Text(
                                gutter,
                                color = TextSec.copy(alpha = 0.5f),
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(end = 12.dp),
                            )
                            BasicTextField(
                                value = doc.content,
                                onValueChange = { doc.content = it },
                                textStyle = TextStyle(
                                    color = TextPri,
                                    fontSize = 13.sp,
                                    lineHeight = 20.sp,
                                    fontFamily = FontFamily.Monospace,
                                ),
                                cursorBrush = SolidColor(Accent),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(focus)
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && ev.isCtrlPressed && ev.key == Key.S) {
                                            doc.save()
                                            true
                                        } else false
                                    },
                            )
                        }
                    }
                }
            }
        }
    }

    if (dialog != null) {
        EntryDialog(
            title = when (dialog) {
                "newfile" -> "新建文件"
                "newdir" -> "新建目录"
                else -> "重命名 ${selected?.name ?: ""}"
            },
            initial = if (dialog == "rename") selected?.name ?: "" else "",
            onCancel = { dialog = null },
            onOk = { name ->
                val nm = name.trim()
                if (nm.isEmpty() || nm.contains("/")) {
                    msg = "名字不能为空、不能带 /"
                } else {
                    val target = File(files.dir, nm)
                    when (dialog) {
                        "newfile" -> {
                            val ok = runCatching {
                                if (target.exists()) false else runCatching { target.createNewFile() }.getOrDefault(false)
                            }.getOrDefault(false)
                            if (ok) Audit.append(AuditType.FILE, target.absolutePath, "新建文件")
                            msg = if (ok) "已新建 ${target.name}" else "创建失败（已存在或无权限）"
                        }
                        "newdir" -> {
                            val ok = runCatching { target.mkdir() }.getOrDefault(false)
                            if (ok) Audit.append(AuditType.FILE, target.absolutePath, "新建目录")
                            msg = if (ok) "已新建目录 ${target.name}" else "创建失败（已存在或无权限）"
                        }
                        "rename" -> {
                            val s = selected
                            if (s == null) {
                                msg = "先点选一个文件或目录"
                            } else {
                                val dest = File(s.parentFile, nm)
                                val ok = runCatching { s.renameTo(dest) }.getOrDefault(false)
                                if (ok) {
                                    Audit.append(AuditType.FILE, s.absolutePath, "重命名为 ${dest.name}")
                                    files.docs.firstOrNull { it.file.absolutePath == s.absolutePath }?.let { d ->
                                        val idx = files.docs.indexOf(d)
                                        val nd = OpenDoc(dest)
                                        loadInto(nd)
                                        files.docs.removeAt(idx)
                                        files.docs.add(idx, nd)
                                        if (files.active === d) files.active = nd
                                    }
                                    msg = "已重命名为 ${dest.name}"
                                } else {
                                    msg = "重命名失败"
                                }
                            }
                        }
                    }
                    files.refresh()
                }
                dialog = null
            },
        )
    }
}

@Composable
private fun SmallBtn(text: String, danger: Boolean = false, disabled: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(7.dp)
    val fg = when {
        disabled -> TextSec.copy(alpha = 0.4f)
        danger -> Err
        else -> TextPri
    }
    Box(
        Modifier
            .clip(shape)
            .background(if (danger) Err.copy(alpha = 0.10f) else PanelHi)
            .border(1.dp, if (danger) Err.copy(alpha = 0.4f) else Line, shape)
            .let { if (disabled) it else it.clickable(onClick = onClick) }
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) {
        Text(text, color = fg, fontSize = 11.sp)
    }
}

@Composable
private fun EntryDialog(
    title: String,
    initial: String,
    onCancel: () -> Unit,
    onOk: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    Box(Modifier.fillMaxSize().background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(14.dp)
        Column(Modifier.width(420.dp).clip(shape).background(Panel).border(1.dp, Line, shape).padding(20.dp)) {
            Text(title, color = TextPri, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(PanelHi)
                    .border(1.dp, Line, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 9.dp),
            ) {
                BasicTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    textStyle = TextStyle(color = TextPri, fontSize = 13.sp),
                    cursorBrush = SolidColor(Accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { SmallBtn("取消", onClick = onCancel) }
                Box(Modifier.weight(1f)) { SmallBtn("确定", onClick = { onOk(value) }) }
            }
        }
    }
}
