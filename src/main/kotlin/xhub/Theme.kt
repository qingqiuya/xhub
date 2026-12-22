package xhub

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// 暗色底（照 XHub 概念图：黑底、绿已连接、灰离线、橙/红异常）
val Bg = Color(0xFF0E1013)
val Panel = Color(0xFF171A1F)
val PanelHi = Color(0xFF1F242B)
val Line = Color(0xFF272C34)
val TextPri = Color(0xFFE9EDF2)
val TextSec = Color(0xFF8A93A0)
val Ok = Color(0xFF39D98A)
val Warn = Color(0xFFF5A524)
val Err = Color(0xFFFF5A5F)
val Accent = Color(0xFF6EA8FE)

@Composable
fun XHubTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = Bg,
            surface = Panel,
            onSurface = TextPri,
            onBackground = TextPri,
        ),
        content = content,
    )
}
