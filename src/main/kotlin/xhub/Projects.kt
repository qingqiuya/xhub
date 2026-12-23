package xhub

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

/** 本地项目列表（像 VSCode 最近项目）：直接开文件管理 / 本地终端 / VSCode。 */
@Composable
fun ProjectsView(
    projects: List<Project>,
    onOpenFiles: (Project) -> Unit,
    onOpenTerminal: (Project) -> Unit,
    onOpenVscode: (Project) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Project) -> Unit,
    onDelete: (Project) -> Unit,
) {
    var confirmId by remember { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("本地项目", color = TextPri, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("常用工程目录 · 一键开文件 / 终端 / VSCode（存 ~/.config/xhub/projects.json）", color = TextSec, fontSize = 12.sp)
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Ok.copy(alpha = 0.14f))
                    .border(1.dp, Ok.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .clickable { onAdd() }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text("＋ 添加项目", color = Ok, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("共 ${projects.size} 个项目", color = TextSec, fontSize = 12.sp)
        msg?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = Warn, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        if (projects.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("还没有本地项目，点右上角「＋ 添加项目」选一个目录。", color = TextSec, fontSize = 13.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                items(projects, key = { it.id }) { p ->
                    ProjectCard(
                        p = p,
                        confirmDelete = confirmId == p.id,
                        onOpenFiles = { onOpenFiles(p) },
                        onOpenTerminal = { onOpenTerminal(p) },
                        onOpenVscode = { onOpenVscode(p) },
                        onEdit = { onEdit(p) },
                        onDelete = {
                            if (confirmId == p.id) {
                                confirmId = null
                                onDelete(p)
                                msg = "已移除项目「${p.name}」（只是从列表移除，不删文件）"
                            } else {
                                confirmId = p.id
                                msg = "再点一次「确认删除」从列表移除「${p.name}」"
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProjectCard(
    p: Project,
    confirmDelete: Boolean,
    onOpenFiles: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenVscode: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val exists = remember(p.path) { File(p.path).isDirectory }
    val isGit = remember(p.path) { File(p.path, ".git").exists() }
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Panel)
            .border(1.dp, Line, shape)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (exists) "▸" else "!", color = if (exists) Accent else Err, fontSize = 16.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, color = TextPri, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    if (isGit) {
                        Spacer(Modifier.width(8.dp))
                        Text("git", color = Accent, fontSize = 11.sp)
                    }
                    if (!exists) {
                        Spacer(Modifier.width(8.dp))
                        Text("目录不存在", color = Err, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(p.path, color = TextSec, fontSize = 12.sp)
                if (p.note.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(p.note, color = TextSec.copy(alpha = 0.8f), fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ProjBtn("打开文件", primary = true, onClick = onOpenFiles)
            ProjBtn("终端", onClick = onOpenTerminal)
            ProjBtn("VSCode", onClick = onOpenVscode)
            Spacer(Modifier.weight(1f))
            ProjBtn("编辑", onClick = onEdit)
            ProjBtn(if (confirmDelete) "确认删除" else "删除", danger = true, onClick = onDelete)
        }
    }
}

@Composable
private fun ProjBtn(text: String, primary: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val fg = when {
        danger -> Err
        primary -> Ok
        else -> TextPri
    }
    val bg = when {
        danger -> Err.copy(alpha = 0.12f)
        primary -> Ok.copy(alpha = 0.14f)
        else -> PanelHi
    }
    val edge = when {
        danger -> Err.copy(alpha = 0.45f)
        primary -> Ok.copy(alpha = 0.45f)
        else -> Line
    }
    Box(
        Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, edge, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(text, color = fg, fontSize = 12.sp)
    }
}

@Composable
fun ProjectFormDialog(
    initial: Project?,
    onSave: (Project) -> Unit,
    onCancel: () -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var path by remember { mutableStateOf(initial?.path ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var err by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize().background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(16.dp)
        Column(Modifier.width(520.dp).clip(shape).background(Panel).border(1.dp, Line, shape).padding(22.dp)) {
            Text(
                if (initial == null) "添加项目" else "编辑项目",
                color = TextPri,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(14.dp))
            PField("项目名", name, "例如：XHub", { name = it })
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    PField("目录路径", path, "例如：/home/qingqiu/xhub", { path = it })
                }
                Box(Modifier.padding(bottom = 10.dp)) {
                    ProjBtn("选择目录") {
                        try {
                            val chooser = javax.swing.JFileChooser(if (path.isNotBlank()) File(path) else File(System.getProperty("user.home")))
                            chooser.fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY
                            if (chooser.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) {
                                val f = chooser.selectedFile
                                path = f.absolutePath
                                if (name.isBlank()) name = f.name
                            }
                        } catch (t: Throwable) {
                            err = "打开目录选择器失败：" + (t.message ?: "")
                        }
                    }
                }
            }
            PField("备注", note, "可选", { note = it })
            err?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = Err, fontSize = 12.sp)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { ProjBtn("取消", onClick = onCancel) }
                Box(Modifier.weight(1f)) {
                    ProjBtn(
                        "保存",
                        primary = true,
                        onClick = {
                            val nm = name.trim()
                            val pth = path.trim()
                            val f = File(pth)
                            when {
                                nm.isEmpty() -> err = "项目名不能为空"
                                pth.isEmpty() -> err = "目录路径不能为空"
                                !f.isDirectory -> err = "目录不存在：$pth"
                                else -> {
                                    val base = initial ?: Project(
                                        id = "p-" + System.currentTimeMillis().toString(36),
                                        name = nm,
                                        path = f.absolutePath,
                                    )
                                    onSave(base.copy(name = nm, path = f.absolutePath, note = note.trim()))
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PField(label: String, value: String, placeholder: String, onChange: (String) -> Unit) {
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
            if (value.isEmpty()) Text(placeholder, color = TextSec.copy(alpha = 0.5f), fontSize = 13.sp)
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
