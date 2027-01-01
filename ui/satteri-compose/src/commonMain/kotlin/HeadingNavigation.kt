package io.github.dxkbroom.satteri.compose

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.dxkbroom.satteri.*
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One actual heading and its document-scoped anchor; path holds native AST child indexes. */
data class HeadingEntry(
    val id: String,
    val title: String,
    val depth: Int,
    val path: List<Int>,
    val heading: MdHeading,
)

/** Source-order inventory, including headings inside quotes, lists, and directives. */
class HeadingOutline
private constructor(
    private val root: MdRoot,
    val entries: List<HeadingEntry>,
) {
    internal fun matches(document: MdRoot): Boolean = root === document

    fun entryFor(heading: MdHeading): HeadingEntry? = entries.firstOrNull {
        it.heading === heading
    }

    /** Resolve only same-document fragment links, never full URLs containing a fragment. */
    fun resolveFragment(url: String): HeadingEntry? {
        if (!url.startsWith("#")) return null
        val fragment = decodeFragment(url.drop(1)) ?: return null
        return entries.firstOrNull { it.id == fragment }
    }

    companion object {
        fun from(root: MdRoot): HeadingOutline {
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
fun headingSlug(title: String): String = buildString {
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
class HeadingNavigationState internal constructor(val outline: HeadingOutline) {
    private val requesters = mutableMapOf<String, BringIntoViewRequester>()
    private val revealers = mutableMapOf<String, MutableList<() -> Unit>>()
    var selectedId: String? by mutableStateOf(null)
        private set

    private val headingPositions = mutableStateMapOf<String, Float>()
    private var viewportTop by mutableStateOf<Float?>(null)
    private var viewportScroll by mutableStateOf<ScrollState?>(null)
    private var readingOffsetPx by mutableStateOf(0f)
    private var clearancePx by mutableStateOf(0f)

    /** Heading at the viewport reading line, independent of explicit navigation selection. */
    val activeHeadingId: String? by derivedStateOf {
        val scroll = viewportScroll
        val atEnd =
            scroll != null &&
                scroll.maxValue in 1 until Int.MAX_VALUE &&
                scroll.value >= scroll.maxValue
        activeHeading(
            outline.entries.map { it.id },
            headingPositions,
            viewportTop,
            atEnd,
            readingOffsetPx,
        )
    }

    /**
     * Attach to the scroll viewport before verticalScroll, not the document content. Supplying its
     * same ScrollState allows exact top alignment rather than merely revealing a heading.
     */
    @Composable
    fun viewport(
        scrollState: ScrollState? = null,
        readingLineOffset: Dp = 17.dp,
        headingClearance: Dp = 14.dp,
    ): Modifier {
        val density = LocalDensity.current
        val reading = with(density) { readingLineOffset.toPx() }
        val clearance = with(density) { headingClearance.toPx() }
        return Modifier.onGloballyPositioned {
            viewportTop = it.positionInRoot().y
            viewportScroll = scrollState
            readingOffsetPx = reading.coerceAtLeast(0f)
            clearancePx = clearance.coerceAtLeast(0f)
        }
    }

    /** Scroll to a placed heading. Return false for unknown or not-yet-composed anchors. */
    suspend fun navigateTo(id: String): Boolean {
        val key = if (id.startsWith("#")) outline.resolveFragment(id)?.id ?: return false else id
        if (outline.entries.none { it.id == key }) return false
        repeat(8) {
            requesters[key]?.let {
                val scroll = viewportScroll
                val target = headingPositions[key]
                val top = viewportTop
                if (
                    scroll != null &&
                        target != null &&
                        top != null &&
                        scroll.maxValue != Int.MAX_VALUE
                ) {
                    val offset =
                        scrollTarget(scroll.value, scroll.maxValue, target, top, clearancePx)
                    scroll.animateScrollTo(offset)
                } else {
                    it.bringIntoView()
                }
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
    fun anchor(node: MdNode): Modifier {
        val heading = node as? MdHeading ?: return Modifier
        val entry = outline.entryFor(heading) ?: return Modifier
        return anchor(entry)
    }

    /**
     * Exact entry overload for renderers that render the same heading instance at multiple paths.
     */
    @Composable
    fun anchor(entry: HeadingEntry): Modifier {
        val requester = remember(this, entry.id) { BringIntoViewRequester() }
        DisposableEffect(this, entry.id, requester) {
            onDispose {
                if (requesters[entry.id] === requester) {
                    requesters.remove(entry.id)
                    headingPositions.remove(entry.id)
                }
            }
        }
        return Modifier.bringIntoViewRequester(requester).onGloballyPositioned {
            requesters[entry.id] = requester
            headingPositions[entry.id] = it.positionInRoot().y
        }
    }

    /** Known local fragments are relocated. Other safe links go to the host callback. */
    @Composable
    fun linkHandler(
        onExternalLink: ((String) -> Unit)? = null,
        onNavigate: ((HeadingEntry) -> Unit)? = null,
    ): (String) -> Unit {
        val scope = rememberCoroutineScope()
        val external by rememberUpdatedState(onExternalLink)
        val navigated by rememberUpdatedState(onNavigate)
        return remember(this, scope) {
            { url ->
                val entry = outline.resolveFragment(url)
                if (entry != null) {
                    scope.launch {
                        if (navigateTo(entry.id)) navigated?.invoke(entry)
                    }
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

/** Source-order selection over placed heading positions; folded/unplaced entries do not win. */
internal fun activeHeading(
    ids: List<String>,
    positions: Map<String, Float>,
    viewportTop: Float?,
    atEnd: Boolean = false,
    readingOffset: Float = 1f,
): String? {
    val placed = ids.filter { positions[it]?.isFinite() == true }
    if (placed.isEmpty()) return null
    if (atEnd) return placed.last()
    if (viewportTop == null || !viewportTop.isFinite()) return placed.first()
    return placed.lastOrNull {
        positions.getValue(it) <= viewportTop + readingOffset.coerceAtLeast(0f)
    } ?: placed.first()
}

internal fun scrollTarget(
    value: Int,
    maxValue: Int,
    headingY: Float,
    viewportY: Float,
    clearance: Float = 0f,
): Int =
    (value.toDouble() + headingY - viewportY - clearance.coerceAtLeast(0f))
        .coerceIn(0.0, maxValue.coerceAtLeast(0).toDouble())
        .roundToInt()

@Composable
fun rememberHeadingNavigationState(outline: HeadingOutline): HeadingNavigationState =
    remember(outline) { HeadingNavigationState(outline) }

/** Accessible native navigation list; depth controls indentation rather than hit area. */
@Composable
fun HeadingToc(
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
