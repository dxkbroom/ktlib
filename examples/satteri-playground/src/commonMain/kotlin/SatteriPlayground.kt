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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** One shared UI: Android, desktop JVM and browser use the same composable. */
@Composable
fun SatteriPlayground() {
    val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = colors) {
        Surface(modifier = Modifier.fillMaxSize()) {
            MarkdownPreview(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 8.dp))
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
