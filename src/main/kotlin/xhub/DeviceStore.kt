package xhub

import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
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
            val type = object : TypeToken<MutableList<Device>>() {}.type
            val list: MutableList<Device>? = gson.fromJson(file.readText(), type)
            if (list.isNullOrEmpty()) SampleDevices.devices.toMutableList() else list
        } catch (t: Throwable) {
            SampleDevices.devices.toMutableList()
        }
    }

    fun save(devices: List<Device>) {
        try {
            configDir.mkdirs()
            file.writeText(gson.toJson(devices))
        } catch (t: Throwable) {
            System.err.println("xhub: 保存设备清单失败: ${t.message}")
        }
    }
}
