package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

public fun MainViewController(): UIViewController = ComposeUIViewController { SatteriPlayground() }
