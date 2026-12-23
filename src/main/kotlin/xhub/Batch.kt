package xhub

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal enum class BatchStatus(val label: String) {
    QUEUED("等待中"), RUNNING("运行中"), OK("成功"), FAILED("失败"), TIMEOUT("超时"), UNAVAILABLE("连不上"),
}

internal data class BatchRow(val device: Device, val status: BatchStatus = BatchStatus.QUEUED, val result: SshResult? = null)

internal class BatchState(private val scope: CoroutineScope) {
    var command by mutableStateOf("")
    var multiline by mutableStateOf(false)
    val selected = mutableStateMapOf<String, Boolean>()
    val rows = mutableStateListOf<BatchRow>()
    var running by mutableStateOf(false)
        private set

    fun execute(devices: List<Device>) {
        val cmd = command
        if (running || devices.isEmpty() || cmd.isBlank()) return
        running = true
        rows.clear()
        rows.addAll(devices.map { BatchRow(it) })
        scope.launch {
            try {
                coroutineScope {
                    val slots = Semaphore(8)
                    devices.forEachIndexed { index, device ->
                        launch {
                            slots.withPermit {
                                rows[index] = BatchRow(device, BatchStatus.RUNNING)
                                val r = SshExec.run(device, cmd, 30)
                                val status = when {
                                    r.timedOut -> BatchStatus.TIMEOUT
                                    r.unavailable -> BatchStatus.UNAVAILABLE
                                    r.exitCode == 0 -> BatchStatus.OK
                                    else -> BatchStatus.FAILED
                                }
                                rows[index] = BatchRow(device, status, r)
                            }
                        }
                    }
                }
                val ok = rows.count { it.status == BatchStatus.OK }
                Audit.appendBatch(devices.map { it.name }, cmd, ok, devices.size - ok)
            } finally {
                running = false
            }
        }
    }
}

@Composable
internal fun BatchView(devices: List<Device>, state: BatchState) {
    val targets = devices.filter { state.selected[it.id] == true }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OpsTitle("批量执行", "对所选设备执行 SSH 命令 · 最多 8 台并行 · 每台 30 秒")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OpsInput(state.command, { state.command = it }, "输入命令，例如 uptime", Modifier.weight(1f), state.multiline, !state.running)
            Btn(if (state.multiline) "单行" else "多行", enabled = !state.running) {
                state.multiline = !state.multiline
                if (!state.multiline) state.command = state.command.replace(Regex("[\r\n]+"), " ")
            }
            Btn(if (state.running) "执行中…" else "执行", enabled = !state.running && targets.isNotEmpty() && state.command.isNotBlank()) {
                state.execute(targets)
            }
            Btn("清空结果", enabled = !state.running && state.rows.isNotEmpty()) { state.rows.clear() }
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(0.85f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("设备 · ${targets.size}/${devices.size}", color = TextSec, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Btn("全选", enabled = !state.running && devices.isNotEmpty()) { devices.forEach { state.selected[it.id] = true } }
                    Btn("取消全选", enabled = !state.running && targets.isNotEmpty()) { state.selected.clear() }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(devices, key = { it.id }) { d ->
                        val checked = state.selected[d.id] == true
                        Row(
                            Modifier.toggleable(checked, enabled = !state.running, role = Role.Checkbox) {
                                if (it) state.selected[d.id] = true else state.selected.remove(d.id)
                            }.opsCard(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(if (checked) "[x]" else "[ ]", color = if (checked) Accent else TextSec, fontFamily = FontFamily.Monospace)
                            Column {
                                Text(d.name, color = TextPri, fontSize = 13.sp)
                                Text(d.sshAlias ?: "${d.host}:${d.port}", color = TextSec, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
            Column(Modifier.weight(1.6f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val complete = state.rows.count { it.result != null }
                Text("执行结果 · $complete/${state.rows.size}", color = TextSec, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
                if (state.rows.isEmpty()) Text("选中设备并执行后，结果将显示在这里。", color = TextSec, fontSize = 13.sp)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.rows, key = { it.device.id }) { row ->
                        Column(Modifier.opsCard(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(row.device.name, color = TextPri, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                val color = when (row.status) {
                                    BatchStatus.OK -> Ok
                                    BatchStatus.FAILED, BatchStatus.UNAVAILABLE -> Err
                                    BatchStatus.TIMEOUT -> Warn
                                    BatchStatus.RUNNING -> Accent
                                    BatchStatus.QUEUED -> TextSec
                                }
                                Text(row.status.label, color = color, fontSize = 12.sp)
                            }
                            row.result?.let { r ->
                                Text(
                                    "退出码 ${r.exitCode ?: "—"} · ${r.elapsedMs} ms" + if (r.truncated) " · 仅保留最后 12 KiB" else "",
                                    color = TextSec, fontSize = 11.sp,
                                )
                                val output = remember(r) { r.output.trimEnd().ifEmpty { "（无输出）" } }
                                val preview = remember(output) { output.takeLast(420).lines().takeLast(5).joinToString("\n") }
                                var expanded by remember(r) { mutableStateOf(false) }
                                if (preview != output) {
                                    Btn(if (expanded) "收起输出" else "展开输出") { expanded = !expanded }
                                }
                                SelectionContainer {
                                    Text(if (expanded) output else preview, color = TextPri, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
