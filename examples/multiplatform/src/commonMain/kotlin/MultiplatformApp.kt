package io.github.dxkbroom.examples.multiplatform

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/** One shared UI: Android, desktop JVM and browser use the same composable. */
@Composable
fun MultiplatformApp() {
    val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = colors) {
        Surface(modifier = Modifier.fillMaxSize()) {
            var showStorage by rememberSaveable { mutableStateOf(false) }
            val pageState = rememberSaveableStateHolder()
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "ktlib",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    FilterChip(
                        !showStorage,
                        { showStorage = false },
                        label = { Text("Markdown playground") },
                    )
                    FilterChip(
                        showStorage,
                        { showStorage = true },
                        label = { Text("Storage converter") },
                    )
                }
                if (showStorage) {
                    pageState.SaveableStateProvider("storage") {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                            Column(
                                Modifier.widthIn(max = 640.dp)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Text(
                                    "Storage converter",
                                    style = MaterialTheme.typography.headlineLarge,
                                )
                                Text(
                                    "Convert a whole quantity into an exact byte count and a readable binary size.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                StorageConverter()
                            }
                        }
                    }
                } else {
                    pageState.SaveableStateProvider("markdown") {
                        MarkdownPreview(Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageConverter() {
    var input by rememberSaveable { mutableStateOf("1536") }
    var selectedUnit by rememberSaveable { mutableStateOf(StorageUnit.MiB.ordinal) }
    val unit = StorageUnit.entries[selectedUnit]
    val conversion = convertStorage(input, unit)

    OutlinedTextField(
        value = input,
        onValueChange = { input = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Quantity") },
        singleLine = true,
        isError = conversion is StorageConversion.Invalid,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    Text("Input unit", style = MaterialTheme.typography.titleSmall)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StorageUnit.entries.forEach { option ->
            FilterChip(
                selected = unit == option,
                onClick = { selectedUnit = option.ordinal },
                label = { Text(option.label) },
            )
        }
    }

    Card(modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Converted size", style = MaterialTheme.typography.titleSmall)
            when (conversion) {
                StorageConversion.Empty -> Text("Enter a quantity to begin.")
                is StorageConversion.Invalid ->
                    Text(conversion.message, color = MaterialTheme.colorScheme.error)
                is StorageConversion.Value ->
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                conversion.formatted,
                                style = MaterialTheme.typography.displaySmall,
                            )
                            Text(
                                text = "${conversion.bytes} bytes",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
            }
        }
    }
    Text(
        text =
            "Binary units: 1 KiB = 1024 B. The readable value rounds to one decimal place; the byte count stays exact.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
