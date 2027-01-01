package io.github.dxkbroom.examples.code.playground

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Code Playground",
        state = rememberWindowState(width = 1080.dp, height = 720.dp),
    ) {
        Playground()
    }
}
