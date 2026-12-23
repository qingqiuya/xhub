package xhub

import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import java.io.File

/**
 * 设备清单持久化：~/.config/xhub/devices.json
 * （Windows 上 user.home 一般就是 C:\Users\<你>，同样是 .config/xhub/devices.json）
 */
object DeviceStore {
    private val gson = GsonBuilder().setPrettyPrinting().create()
    val configDir = File(System.getProperty("user.home"), ".config/xhub")
    val file = File(configDir, "devices.json")

    fun load(): MutableList<Device> {
        if (!file.exists()) return SampleDevices.devices.toMutableList()
        return try {
            val arr = JsonParser.parseString(file.readText()).asJsonArray
            val out = mutableListOf<Device>()
            for (el in arr) {
                val o = el.asJsonObject
                val raw = gson.fromJson(o, Device::class.java)
                val groups: List<String> = when {
                    o.has("groups") && o.get("groups").isJsonArray ->
                        o.getAsJsonArray("groups").mapNotNull { runCatching { it.asString }.getOrNull() }
                            .filter { it.isNotBlank() }
                    // 旧格式兼容：单个 "group" 字符串
                    o.has("group") && !o.get("group").isJsonNull ->
                        o.get("group").asString.takeIf { it.isNotBlank() }?.let { listOf(it) } ?: emptyList()
                    else -> emptyList()
                }
                out += raw.copy(groups = groups)
            }
            if (out.isEmpty()) SampleDevices.devices.toMutableList() else out
        } catch (t: Throwable) {
            SampleDevices.devices.toMutableList()
        }
    }

    fun save(devices: List<Device>): Boolean {
        return try {
            configDir.mkdirs()
            file.writeText(gson.toJson(devices))
            true
        } catch (t: Throwable) {
            System.err.println("xhub: 保存设备清单失败: ${t.message}")
            false
        }
    }
}
