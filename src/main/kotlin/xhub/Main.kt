package xhub

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

fun main() = application {
    val state = rememberWindowState(width = 1120.dp, height = 780.dp)
    Window(
        onCloseRequest = ::exitApplication,
        title = "汐枢 · XHub",
        state = state,
    ) {
        App()
    }
}
