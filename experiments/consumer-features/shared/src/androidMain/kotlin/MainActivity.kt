package io.github.dxkbroom.spike

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val result by produceState("Loading Lumis…") {
                value = runCatching { probe() }.getOrElse { "FAIL: ${it.message}" }
            }
            BasicText(result, modifier = Modifier.padding(20.dp))
        }
    }
}
