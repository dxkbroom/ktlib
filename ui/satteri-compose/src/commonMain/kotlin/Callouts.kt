package io.github.dxkbroom.satteri.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.dxkbroom.satteri.*
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Folding marker semantics taken from Obsidian's callout syntax. */
enum class CalloutFold {
    AlwaysOpen,
    InitiallyOpen,
    InitiallyClosed,
}

/** Type identifier (including custom names), display title, and folding mode. */
data class CalloutInfo(val type: String, val title: String, val fold: CalloutFold) {
    val styleType: String
        get() =
            when (type.lowercase()) {
                "abstract",
                "summary",
                "tldr" -> "abstract"
                "tip",
                "hint",
                "important" -> "tip"
                "success",
                "check",
                "done" -> "success"
                "question",
                "help",
                "faq" -> "question"
                "warning",
                "caution",
                "attention" -> "warning"
                "failure",
                "fail",
                "missing" -> "failure"
                "danger",
                "error" -> "danger"
                "quote",
                "cite" -> "quote"
                "info",
                "todo",
                "bug",
                "example" -> type.lowercase()
                else -> "note"
            }
}

private const val dataKey = "ktlib.callout"
private val marker = Regex("^\\[!([A-Za-z][A-Za-z0-9_-]*)\\]([+-])?[ \\t]*")

/** Read only typed metadata produced by the plugin or explicitly constructed by the caller. */
fun calloutInfo(node: MdBlockQuote): CalloutInfo? {
    val data = node.metadata.data?.get(dataKey) as? JsonObject ?: return null
    fun string(name: String): String? =
        (data[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
    val type = string("type") ?: return null
    val title = string("title") ?: return null
    val fold = CalloutFold.entries.firstOrNull { it.name == string("fold") } ?: return null
    return CalloutInfo(type, title, fold)
}

/** Typed MDAST plugin: recognizes a literal marker on the first line of an actual blockquote. */
fun obsidianCallouts(): MdastPlugin =
    defineMdastPlugin("ktlib-obsidian-callouts") {
        blockQuote { node, context ->
            val transformed = transformCallout(node) ?: return@blockQuote
            context.setData(node, transformed.metadata.data)
            val markerParagraph = node.children.first()
            if (transformed.children.size == node.children.size) {
                context.replaceNode(markerParagraph, transformed.children.first())
            } else {
                context.removeNode(markerParagraph)
            }
        }
    }

internal fun transformCallout(node: MdBlockQuote): MdBlockQuote? {
    if (calloutInfo(node) != null) return null
    val paragraph = node.children.firstOrNull() as? MdParagraph ?: return null
    val initial = paragraph.children.firstOrNull() as? MdText ?: return null
    val match = marker.find(initial.value) ?: return null
    val type = match.groupValues[1].lowercase()
    val fold =
        when (match.groupValues[2]) {
            "+" -> CalloutFold.InitiallyOpen
            "-" -> CalloutFold.InitiallyClosed
            else -> CalloutFold.AlwaysOpen
        }
    val tail = initial.value.substring(match.range.last + 1)
    val afterMarker = buildList {
        if (tail.isNotEmpty())
            add(initial.copy(value = tail, metadata = initial.metadata.copy(position = null)))
        addAll(paragraph.children.drop(1))
    }
    val title = mutableListOf<MdInline>()
    val body = mutableListOf<MdInline>()
    var lineEnded = false
    for (inline in afterMarker) {
        if (lineEnded) {
            body.add(inline)
            continue
        }
        when (inline) {
            is MdBreak -> lineEnded = true
            is MdText -> {
                val newline = inline.value.indexOf('\n')
                if (newline < 0) title.add(inline)
                else {
                    val titlePart = inline.value.substring(0, newline).trimEnd('\r')
                    val bodyPart = inline.value.substring(newline + 1)
                    if (titlePart.isNotEmpty())
                        title.add(
                            inline.copy(
                                value = titlePart,
                                metadata = inline.metadata.copy(position = null),
                            ),
                        )
                    if (bodyPart.isNotEmpty())
                        body.add(
                            inline.copy(
                                value = bodyPart,
                                metadata = inline.metadata.copy(position = null),
                            ),
                        )
                    lineEnded = true
                }
            }
            else -> title.add(inline)
        }
    }
    val defaultTitle = type.replaceFirstChar { it.uppercase() }
    val info = CalloutInfo(type, inlinePlainText(title).trim().ifEmpty { defaultTitle }, fold)
    val data = buildJsonObject {
        node.metadata.data?.forEach { (key, value) -> put(key, value) }
        put(
            dataKey,
            buildJsonObject {
                put("type", info.type)
                put("title", info.title)
                put("fold", info.fold.name)
            },
        )
    }
    val children = buildList {
        if (body.isNotEmpty())
            add(
                paragraph.copy(
                    children = body,
                    metadata = paragraph.metadata.copy(position = null),
                ),
            )
        addAll(node.children.drop(1))
    }
    return node.copy(children = children, metadata = node.metadata.copy(data = data))
}

/** Native themed card with an accessible fold control. The body stays native Compose UI. */
@Composable
fun CalloutCard(
    info: CalloutInfo,
    modifier: Modifier = Modifier,
    navigation: HeadingNavigationState? = null,
    node: MdBlockQuote? = null,
    content: @Composable () -> Unit,
) {
    var expanded by
        rememberSaveable(info) { mutableStateOf(info.fold != CalloutFold.InitiallyClosed) }
    val foldable = info.fold != CalloutFold.AlwaysOpen
    if (navigation != null && node != null && foldable)
        navigation.revealDescendants(node) { expanded = true }
    val colors = MaterialTheme.colorScheme
    val background =
        when (info.styleType) {
            "failure",
            "danger",
            "bug" -> colors.errorContainer
            "tip",
            "success",
            "example" -> colors.tertiaryContainer
            else -> colors.secondaryContainer
        }
    val foreground =
        when (info.styleType) {
            "failure",
            "danger",
            "bug" -> colors.onErrorContainer
            "tip",
            "success",
            "example" -> colors.onTertiaryContainer
            else -> colors.onSecondaryContainer
        }
    Surface(
        color = background,
        contentColor = foreground,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            val header =
                if (foldable)
                    Modifier.clickable(role = Role.Button) { expanded = !expanded }
                        .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                else Modifier
            Row(
                header
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    SatteriIcons.callout(info.styleType),
                    contentDescription = "${info.type} callout",
                    tint = foreground,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    info.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (foldable)
                    Icon(
                        if (expanded) SatteriIcons.collapse else SatteriIcons.expand,
                        contentDescription = null,
                        tint = foreground,
                        modifier = Modifier.size(20.dp),
                    )
            }
            if (expanded)
                Column(
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    content()
                }
        }
    }
}
