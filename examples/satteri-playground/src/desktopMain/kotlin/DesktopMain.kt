package io.github.dxkbroom.examples.multiplatform

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Satteri Playground",
        state = rememberWindowState(width = 680.dp, height = 580.dp),
    ) {
        MultiplatformApp()
    }
}
