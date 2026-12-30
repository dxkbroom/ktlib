package io.github.dxkbroom.examples.satteri.playground

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

public class MainActivity : ComponentActivity() {
    private var pendingShare by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingShare =
            if (savedInstanceState == null) intent.sharedText()
            else savedInstanceState.getString(PENDING_SHARE)
        enableEdgeToEdge()
        setContent {
            val sharedText = pendingShare
            SatteriPlayground(
                sharedUrl = sharedText,
                onSharedUrlConsumed = {
                    if (pendingShare == sharedText) pendingShare = null
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.sharedText()?.let { pendingShare = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(PENDING_SHARE, pendingShare)
        super.onSaveInstanceState(outState)
    }

    private companion object {
        const val PENDING_SHARE = "pendingShare"
    }
}

private fun Intent?.sharedText(): String? =
    if (this != null && action == Intent.ACTION_SEND && type == "text/plain") {
        runCatching { getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() }.getOrNull()
    } else {
        null
    }
