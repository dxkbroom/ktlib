package io.github.dxkbroom.uikit

import androidx.compose.runtime.*

enum class TreeSelectionMode {
    None,
    Single,
    Multiple,
}

enum class TreeDropPosition {
    Before,
    Inside,
    After,
}

data class TreeDropTarget(val key: String, val position: TreeDropPosition)

/** One visible occurrence. Null expansion denotes a leaf. Noninteractive rows can host controls. */
data class TreeItem<T>(
    val key: String,
    val value: T,
    val label: String,
    val depth: Int,
    val expanded: Boolean? = null,
    val interactive: Boolean = true,
)

/**
 * A preorder projection. Consumers with asynchronous children publish a new snapshot after loading.
 */
class TreeModel<T>(
    val items: List<TreeItem<T>>,
    val onToggle: (T) -> Unit,
) {
    private val indices = mutableMapOf<String, Int>()
    private val parents = mutableMapOf<String, String>()
    internal val navigable = items.filter { it.interactive }.map { it.key }

    init {
        val stack = mutableListOf<String>()
        items.forEachIndexed { index, item ->
            require(item.key.isNotEmpty() && indices.put(item.key, index) == null) {
                "Duplicate or empty tree key: ${item.key}"
            }
            require(item.depth in 0..stack.size) { "Missing parent at ${item.key}" }
            while (stack.size > item.depth) stack.removeAt(stack.lastIndex)
            stack.lastOrNull()?.let { parents[item.key] = it }
            if (item.expanded == true) stack.add(item.key)
        }
    }

    fun parent(key: String): String? = parents[key]

    fun indexOf(key: String): Int = indices[key] ?: -1

    operator fun get(key: String): TreeItem<T>? = indices[key]?.let(items::get)

    fun acceptsMove(keys: Set<String>, target: TreeDropTarget): Boolean {
        val item = get(target.key) ?: return false
        if (!item.interactive || keys.isEmpty() || keys.any { get(it)?.interactive != true })
            return false
        if (target.position == TreeDropPosition.Inside && item.expanded == null) return false
        return generateSequence(target.key, ::parent).none { it in keys }
    }
}

/** The child function is called for visible nodes only. It must never initiate I/O. */
fun <T> treeModel(
    roots: List<T>,
    state: TreeState,
    key: (T) -> String,
    label: (T) -> String,
    children: (T) -> List<T>,
): TreeModel<T> {
    val rows = mutableListOf<TreeItem<T>>()
    val pending = ArrayDeque<Pair<T, Int>>()
    roots.asReversed().forEach { pending.addLast(it to 0) }
    val seen = mutableSetOf<String>()
    while (pending.isNotEmpty()) {
        val (value, depth) = pending.removeLast()
        val id = key(value)
        require(seen.add(id)) { "Duplicate or cyclic key: $id" }
        val next = children(value)
        val expanded = if (next.isEmpty()) null else id in state.expandedKeys
        rows += TreeItem(id, value, label(value), depth, expanded)
        if (expanded == true) next.asReversed().forEach { pending.addLast(it to depth + 1) }
    }
    return TreeModel(rows) { state.toggle(key(it)) }
}

@Stable
class TreeState(val selectionMode: TreeSelectionMode = TreeSelectionMode.Single) {
    var expandedKeys by mutableStateOf<Set<String>>(emptySet())
        private set

    var selectedKeys by mutableStateOf<Set<String>>(emptySet())
        private set

    var focusedKey by mutableStateOf<String?>(null)
        private set

    var selectionAnchor by mutableStateOf<String?>(null)
        private set

    internal var viewport = 0 to 0

    internal var pendingScroll by mutableStateOf<String?>(null)
        private set

    fun expand(key: String) {
        expandedKeys += key
    }

    fun collapse(key: String) {
        expandedKeys -= key
    }

    fun collapseAll() {
        expandedKeys = emptySet()
    }

    fun toggle(key: String) {
        if (key in expandedKeys) collapse(key) else expand(key)
    }

    fun focus(key: String?) {
        focusedKey = key
    }

    fun scrollTo(key: String) {
        pendingScroll = key
    }

    internal fun scrolled(key: String) {
        if (pendingScroll == key) pendingScroll = null
    }

    /**
     * Supply the root-to-parent chain for an in-memory model. Providers resolve their own pages.
     */
    fun reveal(key: String, ancestors: List<String> = emptyList()) {
        expandedKeys += ancestors
        focus(key)
        scrollTo(key)
    }

    fun clearSelection() {
        selectedKeys = emptySet()
        selectionAnchor = null
    }

    fun select(key: String, toggle: Boolean = false) {
        focus(key)
        if (selectionMode == TreeSelectionMode.None) return
        selectionAnchor = key
        selectedKeys =
            if (toggle && selectionMode == TreeSelectionMode.Multiple) {
                if (key in selectedKeys) selectedKeys - key else selectedKeys + key
            } else setOf(key)
    }

    fun selectRange(key: String, visible: List<String>) {
        val anchor = selectionAnchor ?: focusedKey
        val from = visible.indexOf(anchor)
        val to = visible.indexOf(key)
        if (to < 0) return
        if (selectionMode != TreeSelectionMode.Multiple || from < 0) return select(key)
        selectionAnchor = anchor
        selectedKeys = visible.subList(minOf(from, to), maxOf(from, to) + 1).toSet()
        focus(key)
    }

    fun selectAll(visible: List<String>) {
        if (selectionMode != TreeSelectionMode.Multiple) return
        selectedKeys = visible.toSet()
        selectionAnchor = visible.firstOrNull()
    }

    fun contextSelection(key: String): Set<String> {
        if (key !in selectedKeys) select(key) else focus(key)
        return selectedKeys.ifEmpty { setOf(key) }
    }

    /** Supply a parent lookup that also covers hidden selections for a partially loaded tree. */
    fun topmostSelectedKeys(parent: (String) -> String?): List<String> =
        selectedKeys.filter { key ->
            generateSequence(parent(key), parent).none { it in selectedKeys }
        }
}

@Composable
fun rememberTreeState(selectionMode: TreeSelectionMode = TreeSelectionMode.Single): TreeState =
    remember(selectionMode) { TreeState(selectionMode) }
