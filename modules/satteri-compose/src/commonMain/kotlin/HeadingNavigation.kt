package io.github.dxkbroom.satteri.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.dxkbroom.satteri.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One actual heading and its document-scoped anchor; path holds native AST child indexes. */
public data class HeadingEntry(
    val id: String,
    val title: String,
    val depth: Int,
    val path: List<Int>,
    val heading: MdHeading,
)

/** Source-order inventory, including headings inside quotes, lists, and directives. */
public class HeadingOutline
private constructor(
    private val root: MdRoot,
    public val entries: List<HeadingEntry>,
) {
    internal fun matches(document: MdRoot): Boolean = root === document

    public fun entryFor(heading: MdHeading): HeadingEntry? = entries.firstOrNull {
        it.heading === heading
    }

    /** Resolve only same-document fragment links, never full URLs containing a fragment. */
    public fun resolveFragment(url: String): HeadingEntry? {
        if (!url.startsWith("#")) return null
        val fragment = decodeFragment(url.drop(1)) ?: return null
        return entries.firstOrNull { it.id == fragment }
    }

    public companion object {
        public fun from(root: MdRoot): HeadingOutline {
            val used = mutableSetOf<String>()
            val entries = mutableListOf<HeadingEntry>()
            fun visit(node: MdNode, path: List<Int>) {
                if (node is MdHeading) {
                    val title = inlinePlainText(node.children).trim()
                    val explicit =
                        ((node.metadata.data?.get("hProperties") as? JsonObject)?.get("id")
                                as? JsonPrimitive)
                            ?.takeIf { it.isString }
                            ?.content
                            ?.takeIf {
                                it.isNotBlank() &&
                                    it.none { char ->
                                        char.isWhitespace() || char == '#' || char.code < 32
                                    }
                            }
                    val base = explicit ?: headingSlug(title)
                    var id = base
                    var suffix = 2
                    while (!used.add(id)) id = "$base-${suffix++}"
                    entries.add(
                        HeadingEntry(
                            id,
                            title.ifEmpty { "Untitled heading" },
                            node.depth,
                            path,
                            node,
                        ),
                    )
                }
                nodeChildren(node).forEachIndexed { index, child -> visit(child, path + index) }
            }
            visit(root, emptyList())
            return HeadingOutline(root, entries.toList())
        }
    }
}

private fun decodeFragment(value: String): String? = runCatching {
    buildString {
        var index = 0
        while (index < value.length) {
            if (value[index] != '%') {
                append(value[index++])
                continue
            }
            val bytes = mutableListOf<Byte>()
            while (index < value.length && value[index] == '%') {
                require(index + 2 < value.length)
                bytes.add(value.substring(index + 1, index + 3).toInt(16).toByte())
                index += 3
            }
            append(bytes.toByteArray().decodeToString(throwOnInvalidSequence = true))
        }
    }
}
    .getOrNull()

/** Locale-independent, Unicode-friendly anchor slug. A non-letter/digit run is one separator. */
public fun headingSlug(title: String): String = buildString {
    var separator = false
    for (char in title.lowercase()) {
        when {
            char.isLetterOrDigit() -> {
                if (separator && isNotEmpty()) append('-')
                append(char)
                separator = false
            }
            else -> separator = true
        }
    }
}
    .ifEmpty { "heading" }

internal fun nodeChildren(node: MdNode): List<MdNode> =
    when (node) {
        is MdRoot -> node.children
        is MdParagraph -> node.children
        is MdHeading -> node.children
        is MdBlockQuote -> node.children
        is MdList -> node.items
        is MdListItem -> node.children
        is MdTable -> node.rows
        is MdTableRow -> node.cells
        is MdTableCell -> node.children
        is MdDescriptionList -> node.children
        is MdDescriptionTerm -> node.children
        is MdDescriptionDetails -> node.children
        is MdFootnoteDefinition -> node.children
        is MdContainerDirective -> node.children
        is MdLeafDirective -> node.children
        is MdTextDirective -> node.children
        is MdLink -> node.children
        is MdLinkReference -> node.children
        is MdStrong -> node.children
        is MdEmphasis -> node.children
        is MdDelete -> node.children
        is MdSuperscript -> node.children
        is MdSubscript -> node.children
        is MdCustom -> node.children.orEmpty()
        else -> emptyList()
    }

internal fun inlinePlainText(nodes: List<MdInline>): String = buildString {
    fun appendNode(node: MdNode) {
        when (node) {
            is MdText -> append(node.value)
            is MdInlineCode -> append(node.value)
            is MdInlineMath -> append(node.value)
            is MdInlineHtml -> append(node.value)
            is MdImage -> append(node.alt.orEmpty())
            is MdImageReference -> append(node.alt.orEmpty())
            is MdFootnoteReference -> append(node.label ?: node.identifier)
            is MdBreak -> append(' ')
            is MdCustom -> {
                val children = node.children
                if (children == null) append(node.value.orEmpty())
                else children.forEach(::appendNode)
            }
            else -> nodeChildren(node).forEach(::appendNode)
        }
    }
    nodes.forEach(::appendNode)
}

/**
 * Document-scoped relocation controller. A scrollable Compose parent supplies actual positioning.
 */
public class HeadingNavigationState internal constructor(public val outline: HeadingOutline) {
    private val requesters = mutableMapOf<String, BringIntoViewRequester>()
    private val revealers = mutableMapOf<String, MutableList<() -> Unit>>()
    public var selectedId: String? by mutableStateOf(null)
        private set

    /** Scroll to a placed heading. Return false for unknown or not-yet-composed anchors. */
    public suspend fun navigateTo(id: String): Boolean {
        val key = if (id.startsWith("#")) outline.resolveFragment(id)?.id ?: return false else id
        if (outline.entries.none { it.id == key }) return false
        repeat(8) {
            requesters[key]?.let {
                it.bringIntoView()
                selectedId = key
                return true
            }
            val actions = revealers[key]?.toList().orEmpty()
            if (actions.isEmpty()) return false
            actions.forEach { it() }
            withFrameNanos {}
        }
        return false
    }

    /** Attach via SatteriMarkdown's nodeModifier; non-heading nodes are unchanged. */
    @Composable
    public fun anchor(node: MdNode): Modifier {
        val heading = node as? MdHeading ?: return Modifier
        val entry = outline.entryFor(heading) ?: return Modifier
        return anchor(entry)
    }

    /**
     * Exact entry overload for renderers that render the same heading instance at multiple paths.
     */
    @Composable
    public fun anchor(entry: HeadingEntry): Modifier {
        val requester = remember(this, entry.id) { BringIntoViewRequester() }
        DisposableEffect(this, entry.id, requester) {
            onDispose {
                if (requesters[entry.id] === requester) requesters.remove(entry.id)
            }
        }
        return Modifier.bringIntoViewRequester(requester).onGloballyPositioned {
            requesters[entry.id] = requester
        }
    }

    /** Known local fragments are relocated. Other safe links go to the host callback. */
    @Composable
    public fun linkHandler(onExternalLink: ((String) -> Unit)? = null): (String) -> Unit {
        val scope = rememberCoroutineScope()
        val external by rememberUpdatedState(onExternalLink)
        return remember(this, scope) {
            { url ->
                val entry = outline.resolveFragment(url)
                if (entry != null) {
                    scope.launch { navigateTo(entry.id) }
                } else if (isSafeLink(url)) {
                    external?.invoke(url)
                }
            }
        }
    }

    /** Register a native fold revealer for descendant headings while a callout is composed. */
    @Composable
    internal fun revealDescendants(node: MdNode, reveal: () -> Unit) {
        val ids =
            remember(this, node) {
                val headings = mutableListOf<MdHeading>()
                fun collect(child: MdNode) {
                    if (child is MdHeading) headings.add(child)
                    nodeChildren(child).forEach(::collect)
                }
                collect(node)
                outline.entries
                    .filter { entry -> headings.any { it === entry.heading } }
                    .map { it.id }
            }
        DisposableEffect(this, ids, reveal) {
            for (id in ids) revealers.getOrPut(id) { mutableListOf() }.add(reveal)
            onDispose {
                for (id in ids) {
                    revealers[id]?.remove(reveal)
                    if (revealers[id].isNullOrEmpty()) revealers.remove(id)
                }
            }
        }
    }
}

@Composable
public fun rememberHeadingNavigationState(outline: HeadingOutline): HeadingNavigationState =
    remember(outline) { HeadingNavigationState(outline) }

/** Accessible native navigation list; depth controls indentation rather than hit area. */
@Composable
public fun HeadingToc(
    outline: HeadingOutline,
    navigation: HeadingNavigationState,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val minimumDepth = outline.entries.minOfOrNull { it.depth } ?: 1
    Column(modifier) {
        for (entry in outline.entries) {
            TextButton(
                onClick = { scope.launch { navigation.navigateTo(entry.id) } },
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(start = ((entry.depth - minimumDepth) * 12).dp)
                        .semantics { selected = navigation.selectedId == entry.id },
            ) {
                Text(entry.title, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
