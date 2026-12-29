package io.github.dxkbroom.examples.multiplatform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.dxkbroom.satteri.MdText
import io.github.dxkbroom.satteri.Satteri
import io.github.dxkbroom.satteri.compose.SatteriMarkdown
import io.github.dxkbroom.satteri.defineMdastPlugin

private val sampleMarkdown =
    """
    ## A small Markdown document

    Convert **storage units** using the `formatBytes` function.

    - [x] Parse Markdown into a typed AST.
    - Transform `inline code` with a plugin.
    - Render on Android, desktop, iOS and the web.

    > The core parser has no Compose dependency.

    [Sätteri inspiration](https://satteri.bruits.org/docs/)
    """
        .trimIndent()

@Composable
internal fun MarkdownPreview(modifier: Modifier = Modifier) {
    var stripCode by remember { mutableStateOf(false) }
    var clickedLink by remember { mutableStateOf<String?>(null) }
    val transformedProcessor = remember {
        Satteri {
            mdast(
                defineMdastPlugin("strip-inline-code") {
                    inlineCode { node, ctx -> ctx.replaceNode(node, MdText(node.value)) }
                },
            )
        }
    }
    Card(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Markdown and AST plugins", style = MaterialTheme.typography.titleLarge)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Strip inline-code style", Modifier.weight(1f))
                Switch(
                    checked = stripCode,
                    onCheckedChange = { stripCode = it },
                    modifier =
                        Modifier.semantics { contentDescription = "Strip inline-code style" },
                )
            }
            Text(
                "The same source is parsed with or without a typed MDAST plugin.",
                style = MaterialTheme.typography.bodyMedium,
            )
            SatteriMarkdown(
                source = sampleMarkdown,
                processor = if (stripCode) transformedProcessor else Satteri.Default,
                modifier = Modifier.fillMaxWidth(),
                onLinkClick = { clickedLink = it },
            )
            clickedLink?.let {
                Text("Link requested: $it", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
