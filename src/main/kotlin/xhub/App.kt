package xhub

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File

enum class AppMode(val label: String) {
    DEVICES("设备"),
    PROJECTS("本地项目"),
    FILES("文件管理"),
    BATCH("批量执行"),
    MONITOR("监控"),
    AUDIT("审计日志"),
}

@Composable
fun App() {
    XHubTheme {
        var mode by remember { mutableStateOf(AppMode.DEVICES) }
        var filterGroup by remember { mutableStateOf<String?>(null) }
        var selectedId by remember { mutableStateOf<String?>(null) }
        var hint by remember { mutableStateOf<String?>(null) }
        var notice by remember { mutableStateOf<String?>(null) }
        var devices by remember { mutableStateOf<List<Device>>(DeviceStore.load()) }
        var formOpen by remember { mutableStateOf(false) }
        var formInitial by remember { mutableStateOf<Device?>(null) }
        var projects by remember { mutableStateOf<List<Project>>(ProjectStore.load()) }
        var projFormOpen by remember { mutableStateOf(false) }
        var projFormInitial by remember { mutableStateOf<Project?>(null) }
        val files = remember { FilesState(File(System.getProperty("user.home"))) }
        val scope = rememberCoroutineScope()
        val batch = remember(scope) { BatchState(scope) }

        // ── 多终端标签（底部 dock）───────────────────────
        val terminals = remember { mutableStateListOf<TerminalSession>() }
        var activeTermId by remember { mutableStateOf<String?>(null) }
        var dockVisible by remember { mutableStateOf(false) }
        var dockExpanded by remember { mutableStateOf(false) }

        fun openTerminal(title: String, subtitle: String, cmd: List<String>, cwd: File? = null): Boolean {
            return try {
                val s = createTerminalSession(
                    id = "t-" + System.currentTimeMillis().toString(36),
                    title = title,
                    subtitle = subtitle,
                    cmd = cmd,
                    workDir = cwd,
                )
                terminals += s
                activeTermId = s.id
                dockVisible = true
                notice = null
                true
            } catch (t: Throwable) {
                notice = "打开终端失败：" + (t.message ?: "")
                dockVisible = true
                false
            }
        }

        fun openSshTerminal(d: Device) {
            val command = sshCommandFor(d)
            if (openTerminal(d.name, command.joinToString(" "), command)) {
                Audit.append(AuditType.TERMINAL, d.name, "打开 SSH 终端")
            }
        }

        fun openLocalTerminal(cwd: File? = null, label: String = "本地") {
            val dir = cwd ?: File(System.getProperty("user.home"))
            val title = "终端 · $label"
            if (openTerminal(title, dir.absolutePath, localShellCommand(), dir)) {
                Audit.append(AuditType.TERMINAL, title, "打开本地终端")
            }
        }

        fun closeTerminal(id: String) {
            terminals.firstOrNull { it.id == id }?.let {
                it.close()
                terminals.remove(it)
            }
            if (activeTermId == id) activeTermId = terminals.lastOrNull()?.id
            if (terminals.isEmpty()) dockVisible = false
        }

        val all = devices
        var statuses by remember { mutableStateOf<Map<String, DeviceStatus>>(emptyMap()) }
        var probing by remember { mutableStateOf(false) }
        var probeTick by remember { mutableStateOf(0) }

        val statusOf: (Device) -> DeviceStatus = { d -> statuses[d.id] ?: d.status }

        LaunchedEffect(devices, probeTick) {
            probing = true
            statuses = Probe.probeAll(devices)
            probing = false
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(30_000)
                probeTick++
            }
        }

        val shown = all.filter {
            when {
                filterGroup == null -> true
                filterGroup == "" -> it.groups.isEmpty()
                else -> it.groups.contains(filterGroup)
            }
        }
        val groups = all.flatMap { it.groups }.filter { it.isNotBlank() }.distinct().sorted()
        val hasUngrouped = all.any { it.groups.isEmpty() }
        val selected = all.firstOrNull { it.id == selectedId }
        val online = all.count { statusOf(it) == DeviceStatus.CONNECTED }
        val errors = all.count { statusOf(it) == DeviceStatus.ERROR }

        val saveDevice: (Device) -> Unit = { d ->
            val exists = all.any { it.id == d.id }
            val next = if (exists) all.map { if (it.id == d.id) d else it } else all + d
            devices = next
            if (DeviceStore.save(next)) Audit.append(AuditType.DEVICE, d.name, if (exists) "编辑设备" else "新增设备")
            selectedId = d.id
            formOpen = false
            formInitial = null
            hint = null
        }
        val deleteDevice: (Device) -> Unit = { d ->
            val next = all.filter { it.id != d.id }
            devices = next
            if (DeviceStore.save(next)) Audit.append(AuditType.DEVICE, d.name, "删除设备")
            if (selectedId == d.id) selectedId = null
            hint = null
        }

        fun saveProject(p: Project) {
            val exists = projects.any { it.id == p.id }
            val next = if (exists) projects.map { if (it.id == p.id) p else it } else projects + p
            projects = next
            if (ProjectStore.save(next)) Audit.append(AuditType.PROJECT, p.name, if (exists) "编辑项目" else "新增项目")
            projFormOpen = false
            projFormInitial = null
        }

        fun deleteProject(p: Project) {
            val next = projects.filter { it.id != p.id }
            projects = next
            if (ProjectStore.save(next)) Audit.append(AuditType.PROJECT, p.name, "删除项目")
        }

        Surface(Modifier.fillMaxSize(), color = Bg) {
            Box(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxSize()) {
                    Sidebar(
                        mode = mode,
                        onMode = { mode = it; notice = null },
                        all = all,
                        groups = groups,
                        hasUngrouped = hasUngrouped,
                        filterGroup = filterGroup,
                        onFilter = { filterGroup = it; hint = null; mode = AppMode.DEVICES },
                        onAddDevice = { formInitial = null; formOpen = true },
                        projects = projects,
                        onAddProject = { projFormInitial = null; projFormOpen = true; mode = AppMode.PROJECTS },
                        onOpenProjectFiles = { p ->
                            val f = File(p.path)
                            if (f.isDirectory) files.navigate(f)
                            mode = AppMode.FILES
                        },
                        onOpenLocalTerminal = { openLocalTerminal() },
                    )

                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            when (mode) {
                                AppMode.DEVICES -> Row(Modifier.fillMaxSize()) {
                                    Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 28.dp, vertical = 22.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    "家庭服务器统一管理中心",
                                                    color = TextPri,
                                                    fontSize = 22.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    "设备状态 · SSH · 本地项目 · 文件管理（v0.9.0）",
                                                    color = TextSec,
                                                    fontSize = 12.sp,
                                                )
                                            }
                                            if (terminals.isNotEmpty() && !dockVisible) {
                                                Btn("终端 (${terminals.size})") { dockVisible = true }
                                                Spacer(Modifier.width(8.dp))
                                            }
                                            Btn("本地终端") { openLocalTerminal() }
                                            Spacer(Modifier.width(8.dp))
                                            Btn(if (probing) "探活中…" else "刷新探活", enabled = !probing) { probeTick++ }
                                        }

                                        notice?.let {
                                            Spacer(Modifier.height(8.dp))
                                            Text(it, color = Warn, fontSize = 12.sp, modifier = Modifier.clickable { notice = null })
                                        }

                                        Spacer(Modifier.height(18.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            StatCard(all.size.toString(), "已登记设备", TextPri, Modifier.weight(1f))
                                            StatCard(online.toString(), "在线设备", Ok, Modifier.weight(1f))
                                            StatCard(errors.toString(), "SSH 连接异常", if (errors > 0) Warn else TextSec, Modifier.weight(1f))
                                        }

                                        Spacer(Modifier.height(20.dp))
                                        Text(
                                            "${filterGroup?.let { if (it == "") "未分组" else it } ?: "全部设备"} · ${shown.size}",
                                            color = TextSec,
                                            fontSize = 12.sp,
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        LazyColumn(
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            contentPadding = PaddingValues(bottom = 12.dp),
                                        ) {
                                            items(shown, key = { it.id }) { d ->
                                                DeviceCard(d, statusOf(d), d.id == selectedId) {
                                                    selectedId = if (selectedId == d.id) null else d.id
                                                    hint = null
                                                }
                                            }
                                        }
                                    }

                                    if (selected != null) {
                                        DetailPanel(
                                            selected,
                                            statusOf(selected),
                                            hint,
                                            onAction = { hint = it },
                                            onOpenTerminal = { openSshTerminal(selected) },
                                            onEdit = {
                                                formInitial = selected
                                                formOpen = true
                                            },
                                            onDelete = { deleteDevice(selected) },
                                        ) { selectedId = null }
                                    }
                                }

                                AppMode.PROJECTS -> Column(Modifier.fillMaxSize()) {
                                    notice?.let {
                                        Text(it, color = Warn, fontSize = 12.sp, modifier = Modifier.padding(start = 28.dp, top = 10.dp).clickable { notice = null })
                                    }
                                    ProjectsView(
                                        projects = projects,
                                        onOpenFiles = { p ->
                                            val f = File(p.path)
                                            if (f.isDirectory) files.navigate(f)
                                            mode = AppMode.FILES
                                        },
                                        onOpenTerminal = { p ->
                                            val f = File(p.path)
                                            openLocalTerminal(if (f.isDirectory) f else null, p.name)
                                        },
                                        onOpenVscode = { p ->
                                            try {
                                                ProcessBuilder("code", p.path).start()
                                            } catch (t: Throwable) {
                                                val os = System.getProperty("os.name").lowercase()
                                                if (os.contains("win")) {
                                                    try {
                                                        ProcessBuilder("cmd", "/c", "code", p.path).start()
                                                    } catch (t2: Throwable) {
                                                        notice = "打不开 VSCode：没找到 code 命令"
                                                    }
                                                } else {
                                                    notice = "打不开 VSCode：没找到 code 命令"
                                                }
                                            }
                                        },
                                        onAdd = { projFormInitial = null; projFormOpen = true },
                                        onEdit = { projFormInitial = it; projFormOpen = true },
                                        onDelete = { deleteProject(it) },
                                    )
                                }

                                AppMode.BATCH -> BatchView(all, batch)
                                AppMode.MONITOR -> MonitorView(all)
                                AppMode.AUDIT -> AuditView()

                                AppMode.FILES -> Column(Modifier.fillMaxSize()) {
                                    notice?.let {
                                        Text(it, color = Warn, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, top = 8.dp).clickable { notice = null })
                                    }
                                    FilesView(
                                        files = files,
                                        onOpenTerminal = { dir -> openLocalTerminal(dir, dir.name) },
                                    )
                                }
                            }
                        }

                        if (dockVisible && terminals.isNotEmpty()) {
                            TerminalDock(
                                sessions = terminals.toList(),
                                activeId = activeTermId,
                                expanded = dockExpanded,
                                onSelect = { activeTermId = it },
                                onClose = { closeTerminal(it) },
                                onNewLocal = { openLocalTerminal() },
                                onToggleExpand = { dockExpanded = !dockExpanded },
                                onHide = { dockVisible = false },
                            )
                        }
                    }
                }

                if (formOpen) {
                    DeviceFormDialog(
                        initial = formInitial,
                        existingGroups = groups,
                        onSave = saveDevice,
                        onCancel = { formOpen = false; formInitial = null },
                    )
                }

                if (projFormOpen) {
                    ProjectFormDialog(
                        initial = projFormInitial,
                        onSave = { saveProject(it) },
                        onCancel = { projFormOpen = false; projFormInitial = null },
                    )
                }
            }
        }
    }
}

@Composable
internal fun Btn(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(PanelHi)
            .border(1.dp, Line, RoundedCornerShape(8.dp))
            .let { if (enabled) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(text, color = if (enabled) Accent else TextSec, fontSize = 12.sp)
    }
}

@Composable
private fun Sidebar(
    mode: AppMode,
    onMode: (AppMode) -> Unit,
    all: List<Device>,
    groups: List<String>,
    hasUngrouped: Boolean,
    filterGroup: String?,
    onFilter: (String?) -> Unit,
    onAddDevice: () -> Unit,
    projects: List<Project>,
    onAddProject: () -> Unit,
    onOpenProjectFiles: (Project) -> Unit,
    onOpenLocalTerminal: () -> Unit,
) {
    Column(Modifier.width(232.dp).fillMaxHeight().background(Panel).padding(20.dp)) {
        Text("汐枢 · XHub", color = TextPri, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text("家庭服务器统一管理中心", color = TextSec, fontSize = 11.sp)
        Spacer(Modifier.height(18.dp))

        SideItem("设备", all.size, mode == AppMode.DEVICES) { onMode(AppMode.DEVICES) }
        Spacer(Modifier.height(4.dp))
        SideItem("本地项目", projects.size, mode == AppMode.PROJECTS) { onMode(AppMode.PROJECTS) }
        Spacer(Modifier.height(4.dp))
        SideItem("文件管理", 0, mode == AppMode.FILES) { onMode(AppMode.FILES) }
        for (entry in listOf(AppMode.BATCH, AppMode.MONITOR, AppMode.AUDIT)) {
            Spacer(Modifier.height(4.dp))
            SideItem(entry.label, 0, mode == entry) { onMode(entry) }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        Spacer(Modifier.height(10.dp))

        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            when (mode) {
                AppMode.DEVICES -> {
                    Text("分组", color = TextSec.copy(alpha = 0.7f), fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                    SideItem("全部设备", all.size, filterGroup == null) { onFilter(null) }
                    Spacer(Modifier.height(4.dp))
                    groups.forEach { g ->
                        SideItem(g, all.count { it.groups.contains(g) }, filterGroup == g) { onFilter(g) }
                        Spacer(Modifier.height(4.dp))
                    }
                    if (hasUngrouped) {
                        SideItem("未分组", all.count { it.groups.isEmpty() }, filterGroup == "") { onFilter("") }
                        Spacer(Modifier.height(4.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    AddButton("＋ 添加设备", Ok, onAddDevice)
                }

                AppMode.PROJECTS -> {
                    Text("快捷入口", color = TextSec.copy(alpha = 0.7f), fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                    projects.forEach { p ->
                        SideItem(p.name, 0, false) { onOpenProjectFiles(p) }
                        Spacer(Modifier.height(4.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    AddButton("＋ 添加项目", Ok, onAddProject)
                    Spacer(Modifier.height(8.dp))
                    AddButton("本地终端", Accent, onOpenLocalTerminal)
                }

                AppMode.BATCH, AppMode.MONITOR, AppMode.AUDIT -> Unit

                AppMode.FILES -> {
                    Text("快捷位置", color = TextSec.copy(alpha = 0.7f), fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                    projects.forEach { p ->
                        SideItem(p.name, 0, false) { onOpenProjectFiles(p) }
                        Spacer(Modifier.height(4.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    AddButton("本地终端", Accent, onOpenLocalTerminal)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            "v0.9.0 · 批量执行 / 监控 / 审计\n配置在 ~/.config/xhub/",
            color = TextSec.copy(alpha = 0.65f),
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun AddButton(label: String, color: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.45f), shape)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SideItem(label: String, count: Int, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) PanelHi else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = if (active) TextPri else TextSec,
            fontSize = 13.sp,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (count > 0) Text(count.toString(), color = if (active) Ok else TextSec, fontSize = 12.sp)
    }
}

@Composable
private fun StatCard(value: String, label: String, color: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .background(Panel)
            .border(1.dp, Line, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(label, color = TextSec, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Text(value, color = color, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DeviceCard(d: Device, status: DeviceStatus, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) PanelHi else Panel)
            .border(1.dp, if (selected) Accent.copy(alpha = 0.55f) else Line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ServerGlyph(if (status == DeviceStatus.OFFLINE) TextSec else TextPri)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                d.name,
                color = if (status == DeviceStatus.OFFLINE) TextSec else TextPri,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(2.dp))
            Text(d.subtitle.ifBlank { d.host }, color = TextSec, fontSize = 12.sp)
        }
        if (d.jump != null) {
            Text("经 ${d.jump}", color = TextSec, fontSize = 11.sp)
            Spacer(Modifier.width(10.dp))
        }
        d.groups.forEach { g ->
            Text(g, color = Accent, fontSize = 11.sp)
            Spacer(Modifier.width(6.dp))
        }
        if (d.groups.isNotEmpty()) Spacer(Modifier.width(4.dp))
        StatusPill(status)
    }
}

@Composable
fun StatusPill(status: DeviceStatus) {
    val fg = when (status) {
        DeviceStatus.CONNECTED -> Ok
        DeviceStatus.OFFLINE -> TextSec
        DeviceStatus.ERROR -> Err
    }
    val bg = when (status) {
        DeviceStatus.CONNECTED -> Ok.copy(alpha = 0.14f)
        DeviceStatus.OFFLINE -> Color(0xFF2A2F37)
        DeviceStatus.ERROR -> Err.copy(alpha = 0.14f)
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(fg))
        Spacer(Modifier.width(6.dp))
        Text(status.label, color = fg, fontSize = 12.sp)
    }
}

@Composable
private fun ServerGlyph(tint: Color, size: Dp = 34.dp) {
    Canvas(Modifier.size(size)) {
        val stroke = Stroke(width = 1.8.dp.toPx())
        val w = this.size.width
        val h = this.size.height
        val cr = CornerRadius(w * 0.12f)
        drawRoundRect(
            color = tint.copy(alpha = 0.85f),
            topLeft = Offset(w * 0.10f, h * 0.10f),
            size = Size(w * 0.80f, h * 0.32f),
            cornerRadius = cr,
            style = stroke,
        )
        drawRoundRect(
            color = tint.copy(alpha = 0.85f),
            topLeft = Offset(w * 0.10f, h * 0.58f),
            size = Size(w * 0.80f, h * 0.32f),
            cornerRadius = cr,
            style = stroke,
        )
        drawCircle(color = tint, radius = w * 0.035f, center = Offset(w * 0.25f, h * 0.26f))
        drawCircle(color = tint, radius = w * 0.035f, center = Offset(w * 0.25f, h * 0.74f))
    }
}

@Composable
private fun DetailPanel(
    d: Device,
    status: DeviceStatus,
    hint: String?,
    onAction: (String) -> Unit,
    onOpenTerminal: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    var confirmDelete by remember(d.id) { mutableStateOf(false) }

    Column(Modifier.width(300.dp).fillMaxHeight().background(Panel).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("设备详情", color = TextSec, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text("关闭", color = Accent, fontSize = 12.sp, modifier = Modifier.clickable(onClick = onClose))
        }
        Spacer(Modifier.height(14.dp))
        Text(d.name, color = TextPri, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(d.subtitle.ifBlank { d.host }, color = TextSec, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        StatusPill(status)

        Spacer(Modifier.height(18.dp))
        InfoRow("主机", d.host)
        InfoRow("用户", d.user)
        InfoRow("端口", d.port.toString())
        InfoRow("SSH 别名", d.sshAlias ?: "—")
        InfoRow("跳板机", d.jump ?: "—")
        InfoRow("分组", d.groups.joinToString(" · ").ifBlank { "未分组" })
        if (d.role.isNotBlank()) InfoRow("用途", d.role)

        Spacer(Modifier.height(18.dp))
        ActionButton("打开 SSH 终端", primary = true) { onOpenTerminal() }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { ActionButton("编辑设备", onClick = onEdit) }
            Box(Modifier.weight(1f)) {
                ActionButton(
                    if (confirmDelete) "确认删除" else "删除设备",
                    danger = true,
                ) {
                    if (confirmDelete) onDelete() else {
                        confirmDelete = true
                        onAction("再点一次「确认删除」才会删掉「${d.name}」。")
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        ActionButton("唤醒设备（仅手动）") {
            onAction("按规矩：唤醒只接受你手动点，不会自动触发。")
        }
        hint?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = Warn, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, color = TextSec, fontSize = 12.sp, modifier = Modifier.width(70.dp))
        Text(value, color = TextPri, fontSize = 12.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ActionButton(
    text: String,
    primary: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val fg = when {
        danger -> Err
        primary -> Ok
        else -> TextPri
    }
    val bg = when {
        danger -> Err.copy(alpha = 0.14f)
        primary -> Ok.copy(alpha = 0.16f)
        else -> PanelHi
    }
    val edge = when {
        danger -> Err.copy(alpha = 0.5f)
        primary -> Ok.copy(alpha = 0.5f)
        else -> Line
    }
    Box(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, edge, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun FormField(label: String, value: String, placeholder: String = "", onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Text(label, color = TextSec, fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(PanelHi)
                .border(1.dp, Line, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 9.dp),
        ) {
            if (value.isEmpty()) {
                Text(placeholder, color = TextSec.copy(alpha = 0.5f), fontSize = 13.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = TextPri, fontSize = 13.sp),
                cursorBrush = SolidColor(Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun GroupChip(label: String, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(if (active) Accent.copy(alpha = 0.18f) else PanelHi)
            .border(1.dp, if (active) Accent.copy(alpha = 0.6f) else Line, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(label, color = if (active) Accent else TextSec, fontSize = 12.sp)
    }
}

@Composable
private fun DeviceFormDialog(
    initial: Device?,
    existingGroups: List<String>,
    onSave: (Device) -> Unit,
    onCancel: () -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var subtitle by remember { mutableStateOf(initial?.subtitle ?: "") }
    var host by remember { mutableStateOf(initial?.host ?: "") }
    var user by remember { mutableStateOf(initial?.user ?: "root") }
    var port by remember { mutableStateOf((initial?.port ?: 22).toString()) }
    var alias by remember { mutableStateOf(initial?.sshAlias ?: "") }
    var jump by remember { mutableStateOf(initial?.jump ?: "") }
    var role by remember { mutableStateOf(initial?.role ?: "") }
    var groups by remember { mutableStateOf(initial?.groups ?: emptyList()) }
    var newGroup by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize().background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(16.dp)
        Column(Modifier.width(500.dp).clip(shape).background(Panel).border(1.dp, Line, shape).padding(22.dp)) {
            Text(
                if (initial == null) "添加设备" else "编辑设备",
                color = TextPri,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { FormField("名称 *", name, "例如：NAS", { name = it }) }
                Box(Modifier.weight(1f)) { FormField("型号 / 副标题", subtitle, "例如：N100 · 4 盘位", { subtitle = it }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1.5f)) { FormField("主机 IP / 域名 *", host, "例如：192.168.1.10", { host = it }) }
                Box(Modifier.weight(1f)) { FormField("用户", user, "root / qingqiu", { user = it }) }
                Box(Modifier.width(72.dp)) { FormField("端口", port, "22", { port = it }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { FormField("SSH 别名（~/.ssh/config）", alias, "可选，如 nas", { alias = it }) }
                Box(Modifier.weight(1f)) { FormField("跳板机（ProxyJump 别名）", jump, "可选", { jump = it }) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f)) {
                    FormField("分组（可多个，随便起名）", newGroup, "输入分组名，如：内网 / 常用 / 存储", { newGroup = it })
                }
                Box(Modifier.width(92.dp).padding(bottom = 10.dp)) {
                    ActionButton("＋ 添加") {
                        val g = newGroup.trim()
                        if (g.isNotEmpty() && !groups.contains(g)) groups = groups + g
                        newGroup = ""
                    }
                }
            }
            if (groups.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("已选", color = TextSec, fontSize = 11.sp)
                    groups.forEach { g ->
                        GroupChip("$g  ✕", true) { groups = groups - g }
                    }
                }
            }
            val suggest = existingGroups.filter { it !in groups }
            if (suggest.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("已有分组", color = TextSec, fontSize = 11.sp)
                    suggest.forEach { g -> GroupChip(g, false) { groups = groups + g } }
                }
            }
            FormField("用途", role, "可选，例如：文件存储", { role = it })

            err?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, color = Err, fontSize = 12.sp)
            }

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { ActionButton("取消", onClick = onCancel) }
                Box(Modifier.weight(1f)) {
                    ActionButton("保存", primary = true) {
                        val nm = name.trim()
                        val h = host.trim()
                        val p = port.trim().toIntOrNull()
                        when {
                            nm.isEmpty() -> err = "名称不能为空"
                            h.isEmpty() -> err = "主机不能为空"
                            p == null || p !in 1..65535 -> err = "端口要是 1-65535 的数字"
                            else -> {
                                val base = initial ?: Device(
                                    id = "d-" + System.currentTimeMillis().toString(36),
                                    name = nm,
                                    host = h,
                                )
                                onSave(
                                    base.copy(
                                        name = nm,
                                        subtitle = subtitle.trim(),
                                        host = h,
                                        user = user.trim().ifEmpty { "root" },
                                        port = p,
                                        sshAlias = alias.trim().ifEmpty { null },
                                        jump = jump.trim().ifEmpty { null },
                                        groups = groups,
                                        role = role.trim(),
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
