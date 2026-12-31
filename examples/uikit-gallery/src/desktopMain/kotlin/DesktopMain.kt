package io.github.dxkbroom.examples.uikit.gallery

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import javax.imageio.ImageIO

fun main() = application {
    val icon = remember {
        val resource =
            checkNotNull(Thread.currentThread().contextClassLoader.getResource("uikit.png"))
        BitmapPainter(ImageIO.read(resource).toComposeImageBitmap())
    }
    Window(
        onCloseRequest = ::exitApplication,
        title = "UIKit Gallery",
        icon = icon,
        state = rememberWindowState(width = 1080.dp, height = 720.dp),
    ) {
        Gallery()
    }
}
