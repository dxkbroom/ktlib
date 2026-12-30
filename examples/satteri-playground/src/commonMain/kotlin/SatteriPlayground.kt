package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** One shared UI: Android, desktop JVM and browser use the same composable. */
@Composable
fun SatteriPlayground(sharedUrl: String? = null, onSharedUrlConsumed: () -> Unit = {}) {
    val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = colors) {
        Surface(modifier = Modifier.fillMaxSize()) {
            val platform = rememberReaderPlatform()
            val controller = remember(platform) { GithubReaderController(platform) }
            var readerMode by rememberSaveable { mutableStateOf(false) }
            val pages = rememberSaveableStateHolder()
            LaunchedEffect(controller) {
                controller.restore()
                if (controller.library.active != null) readerMode = true
                if (controller.storageAvailable) {
                    snapshotFlow { controller.library to controller.saveRetry }.conflate().collect { (value, _) -> controller.persist(value) }
                }
            }
            val pending = controller.pending
            LaunchedEffect(pending) { if (pending != null) controller.fetch(pending) }
            LaunchedEffect(sharedUrl, controller.ready) {
                if (sharedUrl != null && controller.ready) {
                    readerMode = true
                    val request = controller.open(sharedUrl)
                    if (request != null) snapshotFlow { controller.pending }.first { it != request }
                    onSharedUrlConsumed()
                }
            }
            val navigation: @Composable () -> Unit = {
                PlaygroundNavigation(readerMode, controller, { readerMode = false }, { readerMode = true })
            }
            val modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 8.dp)
            if (readerMode) {
                pages.SaveableStateProvider("github") {
                    GithubReaderScreen(controller, navigation, modifier)
                }
            } else {
                pages.SaveableStateProvider("sample") { MarkdownPreview(navigation, modifier) }
            }
        }
    }
}

/** Shared compact, accessible menu trigger using Material's own animated indicator. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MenuButton(
    label: String,
    expanded: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    TextButton(onClick = onClick, enabled = enabled) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        ExposedDropdownMenuDefaults.TrailingIcon(
            expanded = expanded,
            modifier = Modifier.size(18.dp),
        )
    }
}
