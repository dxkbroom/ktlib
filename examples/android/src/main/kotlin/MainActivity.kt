package io.github.dxkbroom.examples.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.dxkbroom.android.appStorageSnapshot
import io.github.dxkbroom.android.storageReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

public class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme(),
            ) {
                StorageScreen()
            }
        }
    }
}

private sealed interface StorageState {
    data object Loading : StorageState

    data class Ready(val report: String) : StorageState

    data object Unavailable : StorageState
}

@Composable
private fun StorageScreen() {
    val context = LocalContext.current.applicationContext
    var refreshRequest by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<StorageState>(StorageState.Loading) }

    // Composition owns this coroutine: leaving the screen cancels it. The
    // filesystem query runs on IO, and the result is applied on the UI thread.
    LaunchedEffect(refreshRequest) {
        state = StorageState.Loading
        state =
            withContext(Dispatchers.IO) {
                try {
                    StorageState.Ready(storageReport("App storage", context.appStorageSnapshot()))
                } catch (_: IllegalArgumentException) {
                    StorageState.Unavailable
                } catch (_: SecurityException) {
                    StorageState.Unavailable
                }
            }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("App storage volume", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Capacity of the volume containing this app’s private files. " +
                        "No storage permission is needed.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Card(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp).semantics {
                            liveRegion = LiveRegionMode.Polite
                        },
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Storage report", style = MaterialTheme.typography.titleMedium)
                        when (val current = state) {
                            StorageState.Loading -> {
                                CircularProgressIndicator()
                                Text("Reading storage capacity…")
                            }
                            is StorageState.Ready ->
                                SelectionContainer {
                                    Text(current.report, style = MaterialTheme.typography.bodyLarge)
                                }
                            StorageState.Unavailable ->
                                Text(
                                    "Storage capacity unavailable. Try refreshing.",
                                    color = MaterialTheme.colorScheme.error,
                                )
                        }
                    }
                }
                Button(
                    onClick = { refreshRequest++ },
                    enabled = state != StorageState.Loading,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text("Refresh")
                }
            }
        }
    }
}
