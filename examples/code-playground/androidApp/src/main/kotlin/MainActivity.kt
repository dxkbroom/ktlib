package io.github.dxkbroom.examples.code.playground

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.dxkbroom.uikit.Appearance

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updateSystemBars(Appearance.Dark)
        setContent {
            Playground(onAppearanceChange = ::updateSystemBars)
        }
    }

    private fun updateSystemBars(appearance: Appearance) {
        val style =
            if (appearance == Appearance.Dark) SystemBarStyle.dark(Color.TRANSPARENT)
            else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}
