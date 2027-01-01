package io.github.dxkbroom.experiments.webcomponents

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal data class CounterProps(val label: String, val value: Int, val step: Int, val dark: Boolean)

@Composable
internal fun Counter(props: CounterProps, onChange: (Int) -> Unit) {
    MaterialTheme(colorScheme = if (props.dark) darkColorScheme() else lightColorScheme()) {
        androidx.compose.material3.Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(props.label, style = MaterialTheme.typography.titleMedium)
                Text(props.value.toString(), style = MaterialTheme.typography.headlineLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onChange(props.value - props.step) }) { Text("Decrease") }
                    Button(onClick = { onChange(props.value + props.step) }) { Text("Increase") }
                }
            }
        }
    }
}
