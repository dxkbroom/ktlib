package io.github.dxkbroom.uikit

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.*

val TreeStateTest by testSuite {
    test("preorder visits only visible nodes and preserves selected descendants") {
        val state = TreeState(TreeSelectionMode.Multiple)
        val visited = mutableListOf<String>()
        fun model() =
            treeModel(listOf("root", "other"), state, { it }, { "same" }) {
                visited += it
                if (it == "root") listOf("child", "second") else emptyList()
            }
        assertEquals(listOf("root", "other"), model().navigable)
        assertEquals(listOf("root", "other"), visited)
        state.reveal("child", listOf("root"))
        val open = model()
        assertEquals("root", open.parent("child"))
        state.select("second")
        state.selectRange("root", open.navigable)
        assertEquals(setOf("root", "child", "second"), state.selectedKeys)
        assertEquals(listOf("root"), state.topmostSelectedKeys(open::parent))
        assertFalse(
            open.acceptsMove(setOf("root"), TreeDropTarget("child", TreeDropPosition.Before)),
        )
        assertTrue(
            open.acceptsMove(setOf("other"), TreeDropTarget("root", TreeDropPosition.Inside)),
        )
        state.collapseAll()
        assertEquals(2, model().items.size)
        assertEquals(3, state.contextSelection("root").size)
        assertEquals(setOf("other"), state.contextSelection("other"))
    }
    test("range anchor survives direction changes and recovers when filtered") {
        val s = TreeState(TreeSelectionMode.Multiple)
        val keys = listOf("a", "b", "c")
        s.select("b")
        s.selectRange("a", keys)
        s.selectRange("c", keys)
        assertEquals(setOf("b", "c"), s.selectedKeys)
        s.selectRange("a", listOf("a", "c"))
        assertEquals(setOf("a"), s.selectedKeys)
        s.select("a", toggle = true)
        assertTrue(s.selectedKeys.isEmpty())
        s.selectAll(keys)
        assertEquals(keys.toSet(), s.selectedKeys)
        s.clearSelection()
        assertNull(s.selectionAnchor)
    }
    test("single and disabled selection keep independent focus") {
        val single = TreeState()
        single.select("one")
        single.focus("two")
        assertEquals(setOf("one"), single.selectedKeys)
        val none = TreeState(TreeSelectionMode.None)
        assertEquals(setOf("two"), none.contextSelection("two"))
        assertTrue(none.selectedKeys.isEmpty())
    }
    test("malformed trees fail before reaching the lazy list") {
        val row = TreeItem("a", "a", "a", 0)
        assertFailsWith<IllegalArgumentException> { TreeModel(listOf(row, row)) {} }
        assertFailsWith<IllegalArgumentException> {
            TreeModel(listOf(row, row.copy(key = "b", depth = 1))) {}
        }
    }
}
