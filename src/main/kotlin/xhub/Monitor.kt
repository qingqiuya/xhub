package xhub

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong

// One non-interactive SSH session, one read-only command. Prefix records so shell startup noise is ignored.
private val linuxMetricsCommand = """
    printf 'XH_REACHED=1\n'
    [ "${'$'}(uname -s)" = Linux ] || exit 0
    export LC_ALL=C
    printf 'XH_HOST=%s\n' "${'$'}(hostname)"
    awk '{print "XH_UP=" int(${'$'}1)}' /proc/uptime
    awk '{print "XH_LOAD=" ${'$'}1 " / " ${'$'}2 " / " ${'$'}3}' /proc/loadavg
    awk '/^MemTotal:/ {t=${'$'}2} /^MemAvailable:/ {a=${'$'}2; found=1} END {if (t && found) printf "XH_MEM=%.2f / %.2f GiB\n", (t-a)/1048576, t/1048576}' /proc/meminfo
    df -Ph / | awk 'NR==2 {print "XH_DISK=" ${'$'}3 " / " ${'$'}2 " (" ${'$'}5 ")"}'
    for f in /sys/class/thermal/thermal_zone*/temp; do
        [ -r "${'$'}f" ] || continue
        awk '{if (${'$'}1 ~ /^-?[0-9]+${'$'}/ && ${'$'}1 >= -50000 && ${'$'}1 <= 200000) printf "XH_TEMP=%.1f °C\n", ${'$'}1/1000}' "${'$'}f"
        break
    done
""".trimIndent()

private data class LinuxMetrics(
    val hostname: String?, val uptime: String?, val load: String?, val memory: String?, val disk: String?, val temperature: String?,
)

private data class MonitorRow(
    val probe: Probe.Sample, val collecting: Boolean, val metrics: LinuxMetrics? = null, val reachedViaAlias: Boolean = false,
) {
    val online get() = probe.status == DeviceStatus.CONNECTED || reachedViaAlias
}

private fun parseMetrics(output: String): LinuxMetrics? {
    val values = output.lineSequence().filter { it.startsWith("XH_") && '=' in it }.associate {
        it.substringBefore('=') to it.substringAfter('=').trim().take(160)
    }.filterValues { it.isNotBlank() }
    if (values.keys.none { it in setOf("XH_HOST", "XH_UP", "XH_LOAD", "XH_MEM", "XH_DISK", "XH_TEMP") }) return null
    val uptime = values["XH_UP"]?.toLongOrNull()?.takeIf { it >= 0 }?.let { seconds ->
        val days = seconds / 86_400
        (if (days > 0) "${days}天 " else "") + "${seconds / 3600 % 24}小时 ${seconds / 60 % 60}分"
    }
    return LinuxMetrics(values["XH_HOST"], uptime, values["XH_LOAD"], values["XH_MEM"], values["XH_DISK"], values["XH_TEMP"])
}

private val refreshFormat = DateTimeFormatter.ofPattern("HH:mm:ss")

@Composable
internal fun MonitorView(devices: List<Device>) {
    val rows = remember { mutableStateMapOf<Device, MonitorRow>() }
    var tick by remember { mutableStateOf(0) }
    var refreshing by remember { mutableStateOf(devices.isNotEmpty()) }
    var lastUpdated by remember { mutableStateOf<LocalTime?>(null) }
    LaunchedEffect(devices, tick) {
        rows.keys.retainAll(devices.toSet())
        val slots = Semaphore(8)
        while (true) {
            val started = System.nanoTime()
            refreshing = devices.isNotEmpty()
            coroutineScope {
                devices.forEach { device ->
                    launch {
                        slots.withPermit {
                            val probe = Probe.measure(device)
                            // An alias may work via ProxyJump even when the registered address isn't directly reachable.
                            val collect = probe.status == DeviceStatus.CONNECTED || !device.sshAlias.isNullOrBlank()
                            rows[device] = MonitorRow(probe, collect)
                            if (collect) {
                                val r = SshExec.run(device, linuxMetricsCommand, 8)
                                val reached = r.exitCode == 0 && r.output.lineSequence().any { it.trimEnd() == "XH_REACHED=1" }
                                rows[device] = MonitorRow(
                                    probe, false, if (reached) parseMetrics(r.output) else null,
                                    reachedViaAlias = reached && probe.status != DeviceStatus.CONNECTED,
                                )
                            }
                        }
                    }
                }
            }
            refreshing = false
            lastUpdated = LocalTime.now()
            delay((30_000 - (System.nanoTime() - started) / 1_000_000).coerceAtLeast(1_000))
        }
    }
    val latencies = devices.mapNotNull { rows[it]?.probe?.latencyMs }
    val online = devices.count { rows[it]?.online == true }
    val average = if (latencies.isEmpty()) "—" else "${latencies.average().roundToLong()} ms"
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OpsTitle("监控", "每 30 秒刷新 · SSH 延迟为直连至收到 banner 的耗时", Modifier.weight(1f))
            Btn(if (refreshing) "刷新中…" else "刷新", enabled = !refreshing && devices.isNotEmpty()) { tick++ }
        }
        Row(Modifier.opsCard(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("在线 $online/${devices.size}", color = Ok, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text("平均 SSH 延迟 $average", color = Accent, fontSize = 13.sp)
            lastUpdated?.let { Text("上次完成 ${it.format(refreshFormat)}", color = TextSec, fontSize = 12.sp) }
        }
        if (devices.isEmpty()) Text("没有已登记的设备。", color = TextSec, fontSize = 13.sp)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(devices, key = { it.id }) { device ->
                val row = rows[device]
                val status = row?.probe?.status
                val color = when {
                    row?.online == true -> Ok
                    status == DeviceStatus.ERROR -> Warn
                    else -> TextSec
                }
                val label = when {
                    row?.reachedViaAlias == true -> "在线（别名）"
                    status == DeviceStatus.CONNECTED -> "在线"
                    else -> status?.label ?: "待探测"
                }
                Column(Modifier.opsCard(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(device.name, color = TextPri, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text(label, color = color, fontSize = 12.sp)
                        Text(row?.probe?.latencyMs?.let { "$it ms" } ?: "—", color = color, fontSize = 12.sp)
                    }
                    val metrics = row?.metrics
                    if (metrics == null) {
                        val metricsLabel = when {
                            row == null -> "等待探测"
                            row.collecting -> "采集中…"
                            else -> "Linux 指标：取不到"
                        }
                        Text(metricsLabel, color = TextSec, fontSize = 12.sp)
                    } else {
                        MetricLine("主机名" to metrics.hostname, "运行时间" to metrics.uptime, "负载（1/5/15 分）" to metrics.load)
                        MetricLine("内存（已用 / 总量）" to metrics.memory, "根分区（已用 / 总量）" to metrics.disk, "温度" to metrics.temperature)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricLine(vararg fields: Pair<String, String?>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for ((label, value) in fields) {
            Column(Modifier.weight(1f)) {
                Text(label, color = TextSec, fontSize = 11.sp)
                Text(value ?: "—", color = TextPri, fontSize = 12.sp)
            }
        }
    }
}
