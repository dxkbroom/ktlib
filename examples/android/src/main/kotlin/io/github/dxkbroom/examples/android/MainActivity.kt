package io.github.dxkbroom.examples.android

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.dxkbroom.android.appStorageSnapshot
import io.github.dxkbroom.android.storageReport

/**
 * Minimal platform UI; the example demonstrates consuming the AAR without introducing a UI
 * framework as a dependency of the library itself.
 */
public class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val dp = resources.displayMetrics.density
        val padding = (16 * dp).toInt()
        val root =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(padding, padding, padding, padding)
            }
        root.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars =
                    insets.getInsets(
                        WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
                    )
                view.setPadding(
                    padding + bars.left,
                    padding + bars.top,
                    padding + bars.right,
                    padding + bars.bottom,
                )
            }
            insets
        }
        root.addView(
            TextView(this).apply {
                text = "App storage volume"
                textSize = 24f
            },
        )
        root.addView(
            TextView(this).apply {
                text =
                    "Capacity reported for the volume containing this app's private files; no storage permission needed."
            },
        )
        val report =
            TextView(this).apply {
                textSize = 18f
                setTextIsSelectable(true)
            }
        fun refresh() {
            report.text =
                try {
                    storageReport("App storage", appStorageSnapshot())
                } catch (error: RuntimeException) {
                    "Storage capacity unavailable: ${error.message.orEmpty()}"
                }
        }

        root.addView(
            Button(this).apply {
                text = "Refresh"
                setOnClickListener { refresh() }
            },
        )
        root.addView(report)
        setContentView(ScrollView(this).apply { addView(root) })
        root.requestApplyInsets()
        refresh()
    }
}
