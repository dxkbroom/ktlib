package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    ComposeViewport { SatteriPlayground(rememberReaderState(rememberBrowserReaderPlatform())) }
}
