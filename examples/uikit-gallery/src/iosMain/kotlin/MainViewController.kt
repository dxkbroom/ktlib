package io.github.dxkbroom.examples.uikit.gallery

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

fun MainViewController(): UIViewController = ComposeUIViewController { Gallery() }
