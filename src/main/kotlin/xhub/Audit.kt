package xhub

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class AuditType(val label: String) {
    DEVICE("设备"), PROJECT("项目"), TERMINAL("终端"), BATCH("批量执行"), FILE("文件"),
}

data class AuditEntry(val time: String, val type: AuditType, val target: String, val detail: String)

object Audit {
    private val file get() = File(DeviceStore.configDir, "audit.log")
    private val gson = Gson()
    private const val BLOCK = 8192
    private const val MAX_LINE = 32 * 1024
    private val safeBareCommands = setOf("uptime", "hostname", "whoami", "date", "uname", "free", "df", "id", "pwd")
    private const val WRITE_ERROR = "审计日志写入失败，请检查配置目录的权限或可用空间。"
    private val _writeWarning = mutableStateOf<String?>(null)
    internal val writeWarning get() = _writeWarning.value

    /** Only pass display metadata and fixed action text, never credentials, shell input/output or file contents. */
    @Synchronized
    fun append(type: AuditType, target: String, detail: String) {
        try {
            val log = file
            log.parentFile.mkdirs()
            val entry = AuditEntry(Instant.now().toString(), type, target.take(2400), detail.take(1000))
            log.appendText(gson.toJson(entry) + "\n", Charsets.UTF_8)
        } catch (_: IOException) {
            _writeWarning.value = WRITE_ERROR
        } catch (_: SecurityException) {
            _writeWarning.value = WRITE_ERROR
        }
    }

    internal fun appendBatch(targets: List<String>, command: String, success: Int, failed: Int) {
        // Arbitrary arguments, shell syntax and even arbitrary first words can contain credentials.
        val summary = command.trim().takeIf { it in safeBareCommands }
            ?: "自定义命令（${command.lineSequence().count()} 行、${command.length} 字符；不记录原文）"
        val names = targets.joinToString("、")
        val target = if (names.length <= 2400) names else names.take(2350) + "…（共 ${targets.size} 台）"
        append(AuditType.BATCH, target, "$summary · 成功 $success · 失败 $failed")
    }

    /** Newest first. Scan backward in blocks; keep at most one bounded line plus the requested records. */
    @Synchronized
    fun recent(limit: Int): List<AuditEntry> {
        val log = file
        if (!log.exists() || limit <= 0) return emptyList()
        val result = ArrayList<AuditEntry>()
        val block = ByteArray(BLOCK)
        val line = ByteArray(MAX_LINE)
        var count = 0
        var overflow = false
        fun finishLine() {
            if (count > 0 && !overflow) {
                // The line is filled right to left, so UTF-8 is decoded only after reconstruction.
                val raw = line.decodeToString(MAX_LINE - count, MAX_LINE)
                runCatching {
                    val json = JsonParser.parseString(raw).asJsonObject
                    AuditEntry(
                        json.get("time").asString,
                        AuditType.valueOf(json.get("type").asString),
                        json.get("target").asString,
                        json.get("detail").asString,
                    )
                }.getOrNull()?.let(result::add)
            }
            count = 0
            overflow = false
        }
        RandomAccessFile(log, "r").use { input ->
            var pos = input.length()
            // Avoid unbounded work if external edits leave a very large corrupt tail.
            val lowerBound = (pos - 16L * 1024 * 1024).coerceAtLeast(0)
            while (pos > lowerBound && result.size < limit) {
                val size = minOf(BLOCK.toLong(), pos - lowerBound).toInt()
                pos -= size
                input.seek(pos)
                input.readFully(block, 0, size)
                for (i in size - 1 downTo 0) {
                    if (block[i] == '\n'.code.toByte()) {
                        finishLine()
                        if (result.size >= limit) break
                    } else if (count < MAX_LINE) {
                        line[MAX_LINE - ++count] = block[i]
                    } else {
                        overflow = true
                    }
                }
            }
            if (pos == 0L && result.size < limit) finishLine()
        }
        return result
    }
}

private val auditTimeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())

@Composable
internal fun AuditView() {
    var entries by remember { mutableStateOf(emptyList<AuditEntry>()) }
    var query by remember { mutableStateOf("") }
    var type by remember { mutableStateOf<AuditType?>(null) }
    var tick by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var readError by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(tick) {
        loading = true
        val result = withContext(Dispatchers.IO) { runCatching { Audit.recent(500) } }
        entries = result.getOrDefault(emptyList())
        readError = result.isFailure
        loading = false
    }
    val shown = remember(entries, query, type) {
        val term = query.trim()
        entries.filter { e ->
            (type == null || type == e.type) &&
                listOf(e.target, e.detail, e.type.label, e.time).any { it.contains(term, ignoreCase = true) }
        }
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OpsTitle("审计日志", "最近 500 条 · ~/.config/xhub/audit.log", Modifier.weight(1f))
            Btn(if (loading) "读取中…" else "刷新", enabled = !loading) { tick++ }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OpsInput(query, { query = it }, "按关键字筛选", Modifier.weight(1f))
            Box {
                Btn(type?.label ?: "全部类型") { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = PanelHi) {
                    DropdownMenuItem(text = { Text("全部类型", color = TextPri) }, onClick = { type = null; menu = false })
                    AuditType.entries.forEach { value ->
                        DropdownMenuItem(text = { Text(value.label, color = TextPri) }, onClick = { type = value; menu = false })
                    }
                }
            }
        }
        Audit.writeWarning?.let { Text(it, color = Warn, fontSize = 12.sp) }
        if (readError) Text("读取日志失败，请检查权限。", color = Warn, fontSize = 12.sp)
        val label = when {
            loading -> "读取中…"
            readError -> "未能读取记录"
            entries.isEmpty() -> "暂无审计记录"
            shown.isEmpty() -> "没有匹配的记录"
            else -> "显示 ${shown.size}/${entries.size} 条"
        }
        Text(label, color = TextSec, fontSize = 12.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown) { e ->
                Column(Modifier.opsCard(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        val localTime = remember(e.time) { runCatching { auditTimeFormat.format(Instant.parse(e.time)) }.getOrDefault(e.time) }
                        Text(localTime, color = TextSec, fontSize = 11.sp)
                        Text(e.type.label, color = Accent, fontSize = 12.sp)
                    }
                    Text(e.target, color = TextPri, fontSize = 14.sp)
                    Text(e.detail, color = TextSec, fontSize = 12.sp)
                }
            }
        }
    }
}
