package xhub

enum class DeviceStatus(val label: String) {
    CONNECTED("已连接"),
    OFFLINE("离线"),
    ERROR("SSH 异常"),
}

data class Device(
    val id: String,
    val name: String,
    /** 卡片副标题：型号 / 配置 */
    val subtitle: String = "",
    val host: String,
    val user: String = "root",
    val port: Int = 22,
    val sshAlias: String? = null,
    /** 自定义分组标签：任意名字、一台设备可属于多个分组（空 = 未分组） */
    val groups: List<String> = emptyList(),
    val status: DeviceStatus = DeviceStatus.CONNECTED,
    /** ProxyJump 跳板别名 */
    val jump: String? = null,
    /** 用途一句话 */
    val role: String = "",
)

/**
 * 首次启动（没有 ~/.config/xhub/devices.json）时的通用示例设备。
 * 都是占位 IP（RFC 5737 / 内网示例段），换成你自己的设备直接改或删掉。
 */
object SampleDevices {
    val devices = listOf(
        Device(
            id = "demo-nas", name = "示例 NAS", subtitle = "家用存储 · 示例",
            host = "192.168.1.10", user = "demo", sshAlias = "nas",
            groups = listOf("内网", "存储"),
            role = "文件存储 / 备份",
        ),
        Device(
            id = "demo-pc", name = "示例工作站", subtitle = "Linux 桌面 · 示例",
            host = "192.168.1.20", user = "demo", sshAlias = "workstation",
            groups = listOf("内网", "常用"),
            role = "开发机",
        ),
        Device(
            id = "demo-vps", name = "示例 VPS", subtitle = "云主机 · 示例",
            host = "203.0.113.10", user = "root",
            groups = listOf("VPS", "公网"),
            role = "公网服务",
        ),
    )
}

/** 本地项目（类似 VSCode 的「最近项目」）：名字 + 本地目录。 */
data class Project(
    val id: String,
    val name: String,
    val path: String,
    val note: String = "",
)

object SampleProjects {
    val projects = emptyList<Project>()
}
