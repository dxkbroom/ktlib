package io.github.dxkbroom.examples.multiplatform

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

public fun MainViewController(): UIViewController = ComposeUIViewController { MultiplatformApp() }
