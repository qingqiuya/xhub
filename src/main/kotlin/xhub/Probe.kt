package xhub

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

/**
 * 真实探活：并发对每台设备做 TCP 连接 + 读 SSH banner。
 *  - TCP 连上且首行是 "SSH-"        → 已连接
 *  - TCP 连上但读不到 SSH banner    → SSH 异常
 *  - 连不上（超时 / 拒绝 / 解析失败） → 离线
 */
object Probe {
    data class Sample(val status: DeviceStatus, val latencyMs: Long? = null)

    suspend fun measure(device: Device, timeoutMs: Int = 1200): Sample =
        withContext(Dispatchers.IO) { probe(device, timeoutMs) }

    suspend fun probeAll(devices: List<Device>, timeoutMs: Int = 1200): Map<String, DeviceStatus> = coroutineScope {
        devices.map { d ->
            async(Dispatchers.IO) { d.id to probe(d, timeoutMs).status }
        }.awaitAll().toMap()
    }

    private fun probe(d: Device, timeoutMs: Int): Sample {
        val start = System.nanoTime()
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress(d.host, d.port), timeoutMs)
                s.soTimeout = timeoutMs
                val banner = try {
                    s.getInputStream().bufferedReader().readLine() ?: ""
                } catch (t: Throwable) {
                    ""
                }
                if (banner.startsWith("SSH-")) {
                    Sample(DeviceStatus.CONNECTED, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start))
                } else {
                    Sample(DeviceStatus.ERROR)
                }
            }
        } catch (t: Throwable) {
            Sample(DeviceStatus.OFFLINE)
        }
    }
}
