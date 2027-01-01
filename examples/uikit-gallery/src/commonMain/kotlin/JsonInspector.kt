package io.github.dxkbroom.examples.uikit.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.*
import io.github.dxkbroom.uikit.*
import kotlinx.serialization.json.*

private const val SampleJson =
    """{
  "project": "ktlib",
  "tags": ["kt", "kt", "compose"],
  "settings": { "readOnly": true, "limit": 128, "cursor": null }
}"""

internal class JsonNode(val label: String, val pointer: String, val value: JsonElement) {
    val children: List<JsonNode> by lazy {
        when (value) {
            is JsonArray ->
                value.mapIndexed { index, child -> JsonNode("[$index]", "$pointer/$index", child) }
            is JsonObject ->
                value.map { (key, child) ->
                    val segment = key.replace("~", "~0").replace("/", "~1")
                    JsonNode(JsonPrimitive(key).toString(), "$pointer/$segment", child)
                }
            is JsonPrimitive -> emptyList()
        }
    }
}

@Composable
internal fun JsonInspector(compact: Boolean) {
    val colors = LocalUIKitTheme.current
    val input = rememberTextFieldState(SampleJson)
    val text = input.text.toString()
    val root =
        remember(text) {
            try {
                JsonNode("root", "", Json.parseToJsonElement(text))
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    BasicText("JSON inspector", style = colors.typography.title.copy(color = colors.text))
    BasicTextField(
        input,
        Modifier.fillMaxWidth()
            .semantics { contentDescription = "JSON input" }
            .background(colors.raised, RoundedCornerShape(8.dp))
            .border(1.dp, colors.border, RoundedCornerShape(8.dp))
            .padding(12.dp),
        inputTransformation = InputTransformation.maxLengthReject(16384),
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 4, maxHeightInLines = 8),
        textStyle = colors.typography.code.copy(color = colors.text),
        cursorBrush = SolidColor(colors.focus),
    )
    if (root == null) {
        BasicText(
            "Enter valid JSON to inspect its values.",
            style = colors.typography.body.copy(color = colors.danger),
        )
        return
    }
    val state =
        remember(root) {
            TreeState().apply {
                expand("root")
                expand("root/tags")
                expand("root/settings")
            }
        }
    val clipboard = LocalClipboard.current
    val copyPointer = rememberActionFeedbackState()
    val copyValue = rememberActionFeedbackState()
    Column(
        Modifier.fillMaxWidth()
            .height(412.dp)
            .border(1.dp, colors.border, RoundedCornerShape(8.dp))
            .padding(6.dp),
    ) {
        PanelHeader(
            "Structure",
            listOf(
                Action.Command(
                    "collapse",
                    "Collapse all",
                    Lucide.ChevronsDownUp,
                    state::collapseAll,
                ),
            ),
            compact = compact,
        )
        TreeView(
            roots = listOf(root),
            key = { "root" + it.pointer },
            children = { it.children },
            state = state,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            compact = compact,
            label = { it.label.trim('"') },
            actions = { node, _ ->
                listOf(
                    Action.OneShot(
                        "value",
                        "Copy JSON value",
                        Lucide.Copy,
                        copyValue,
                        { clipboard.setClipEntry(plainTextClipEntry(node.value.toString())) },
                    ),
                    Action.OneShot(
                        "pointer",
                        "Copy JSON pointer",
                        Lucide.Link,
                        copyPointer,
                        { clipboard.setClipEntry(plainTextClipEntry(node.pointer)) },
                    ),
                )
            },
        ) { node ->
            val (preview, tint) =
                when (val value = node.value) {
                    is JsonObject -> "{ ${value.size} }" to colors.muted
                    is JsonArray -> "[ ${value.size} ]" to colors.muted
                    is JsonPrimitive ->
                        value.toString() to
                            when {
                                value is JsonNull -> colors.muted
                                value.isString -> colors.success
                                else -> colors.warning
                            }
                }
            val fill =
                when {
                    selected -> colors.selection
                    hovered -> colors.hover
                    else -> Color.Transparent
                }
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = if (compact) 28.dp else colors.metrics.touchTarget)
                    .background(fill)
                    .then(if (focused) Modifier.border(1.dp, colors.focus) else Modifier)
                    .treeGuides(colors.border)
                    .treeIndent(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TreeDisclosure()
                BasicText(
                    node.label,
                    Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = colors.typography.code.copy(color = colors.text),
                )
                BasicText(
                    preview,
                    Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = colors.typography.code.copy(color = tint),
                )
                if (hovered || selected || focused || !compact)
                    IconButton(
                        Lucide.Ellipsis,
                        "Actions for ${node.label}",
                        checkNotNull(showMenu),
                        Modifier.size(if (compact) 28.dp else colors.metrics.touchTarget),
                    )
                else Spacer(Modifier.size(28.dp))
            }
        }
        val pointer = state.focusedKey?.removePrefix("root").orEmpty()
        BasicText(
            pointer.ifEmpty { "Document root" },
            Modifier.padding(8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = colors.typography.small.copy(color = colors.muted),
        )
    }
}
