/** AWT derives the X11 window class satteri-playground from the JVM name satteri.playground. */
@file:JvmName("playground")

package satteri

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.dxkbroom.examples.satteri.playground.SatteriPlayground
import io.github.dxkbroom.examples.satteri.playground.rememberDesktopReaderPlatform
import io.github.dxkbroom.examples.satteri.playground.rememberReaderState
import javax.imageio.ImageIO

fun main() = application {
    val icon = remember {
        val resource =
            checkNotNull(Thread.currentThread().contextClassLoader.getResource("satteri.png"))
        BitmapPainter(ImageIO.read(resource).toComposeImageBitmap())
    }
    Window(
        onCloseRequest = ::exitApplication,
        icon = icon,
        title = "Satteri Playground",
        state = rememberWindowState(width = 680.dp, height = 580.dp),
    ) {
        SatteriPlayground(rememberReaderState(rememberDesktopReaderPlatform()))
    }
}
