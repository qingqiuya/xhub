package xhub

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.IOException
import java.util.concurrent.TimeUnit

internal data class SshResult(
    val exitCode: Int?,
    val timedOut: Boolean,
    val unavailable: Boolean,
    val elapsedMs: Long,
    val output: String,
    val truncated: Boolean = false,
)

internal object SshExec {
    private const val OUTPUT_LIMIT = 12 * 1024
    // OpenSSH also uses 255 for transport/auth errors. A remote exit 255 by itself isn't one.
    private val sshDiagnostic = Regex(
        """(?im)^(?:ssh: |kex_exchange_identification:|host key verification failed\.|.+: permission denied \(|connection (?:closed|reset|timed out) (?:by |during |with )|banner exchange:)""",
    )

    suspend fun run(device: Device, command: String, timeoutSeconds: Long): SshResult =
        runInterruptible(Dispatchers.IO) {
            val start = System.nanoTime()
            fun elapsed() = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
            val base = sshCommandFor(device)
            val args = base.dropLast(1) + listOf(
                "-n", "-T",
                "-o", "BatchMode=yes",
                "-o", "ConnectTimeout=8",
                "-o", "ClearAllForwardings=yes",
                "-o", "ControlPath=none",
                "-o", "ForkAfterAuthentication=no",
                "--", base.last(), command,
            )
            val process = try {
                ProcessBuilder(args).redirectErrorStream(true)
                    .apply { environment()["LC_ALL"] = "C" }
                    .start()
            } catch (_: IOException) {
                return@runInterruptible SshResult(null, false, true, elapsed(), "无法启动本地 ssh 客户端")
            }
            val tail = OutputTail(OUTPUT_LIMIT)
            // Drain while waiting, otherwise a noisy command can fill the pipe and deadlock.
            val reader = Thread({
                try {
                    process.inputStream.use { stream ->
                        val buf = ByteArray(4096)
                        while (true) {
                            val n = stream.read(buf)
                            if (n < 0) break
                            tail.append(buf, n)
                        }
                    }
                } catch (_: IOException) {
                    // The pipe may be closed when the process is killed.
                }
            }, "xhub-ssh-output").apply { isDaemon = true }
            try {
                reader.start()
                val finished = process.waitFor((TimeUnit.SECONDS.toMillis(timeoutSeconds) - elapsed()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
                val duration = elapsed()
                if (!finished) kill(process)
                reader.join(400)
                val (output, truncated) = tail.snapshot()
                val code = if (finished) process.exitValue() else null
                SshResult(code, !finished, code == 255 && sshDiagnostic.containsMatchIn(output), duration, output, truncated)
            } finally {
                if (process.isAlive) kill(process)
            }
        }

    private fun kill(process: Process) {
        val children = process.descendants().use { it.toList() }
        process.destroyForcibly()
        children.asReversed().forEach { it.destroyForcibly() }
    }
}

private class OutputTail(private val capacity: Int) {
    private val data = ByteArray(capacity)
    private var written = 0L

    @Synchronized
    fun append(bytes: ByteArray, count: Int) {
        val pos = (written % capacity).toInt()
        val first = minOf(count, capacity - pos)
        bytes.copyInto(data, pos, 0, first)
        if (first < count) bytes.copyInto(data, 0, first, count)
        written += count
    }

    @Synchronized
    fun snapshot(): Pair<String, Boolean> {
        val size = minOf(written, capacity.toLong()).toInt()
        val start = ((written - size) % capacity).toInt()
        val first = minOf(size, capacity - start)
        val result = ByteArray(size)
        data.copyInto(result, 0, start, start + first)
        if (first < size) data.copyInto(result, first, 0, size - first)
        return result.toString(Charsets.UTF_8) to (written > capacity)
    }
}
