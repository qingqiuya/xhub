package xhub

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.net.InetSocketAddress
import java.net.Socket

/**
 * 真实探活：并发对每台设备做 TCP 连接 + 读 SSH banner。
 *  - TCP 连上且首行是 "SSH-"        → 已连接
 *  - TCP 连上但读不到 SSH banner    → SSH 异常
 *  - 连不上（超时 / 拒绝 / 解析失败） → 离线
 */
object Probe {
    suspend fun probeAll(devices: List<Device>, timeoutMs: Int = 1200): Map<String, DeviceStatus> = coroutineScope {
        devices.map { d ->
            async(Dispatchers.IO) { d.id to probe(d, timeoutMs) }
        }.awaitAll().toMap()
    }

    private fun probe(d: Device, timeoutMs: Int): DeviceStatus {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress(d.host, d.port), timeoutMs)
                s.soTimeout = timeoutMs
                val banner = try {
                    s.getInputStream().bufferedReader().readLine() ?: ""
                } catch (t: Throwable) {
                    ""
                }
                if (banner.startsWith("SSH-")) DeviceStatus.CONNECTED else DeviceStatus.ERROR
            }
        } catch (t: Throwable) {
            DeviceStatus.OFFLINE
        }
    }
}
