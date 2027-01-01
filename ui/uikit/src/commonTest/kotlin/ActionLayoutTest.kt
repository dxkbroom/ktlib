package io.github.dxkbroom.uikit

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Lucide
import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private fun action(id: String, placement: ActionPlacement = ActionPlacement.Prioritized()): Action =
    Action.Command(id, id, Lucide.Copy, {}, placement)

val ActionLayoutTest by testSuite {
    test("all actions fit without a redundant overflow trigger") {
        val input = listOf(action("a"), action("b", ActionPlacement.Pinned), action("c"))
        assertEquals(ActionLayout(input, emptyList()), arrangeActions(input, 3))
    }

    test("pinned actions precede priorities and declaration order is preserved") {
        val low = action("low", ActionPlacement.Prioritized(1))
        val high = action("high", ActionPlacement.Prioritized(5))
        val pinned = action("pinned", ActionPlacement.Pinned)
        val tied = action("tied", ActionPlacement.Prioritized(5))
        val input = listOf(low, high, pinned, tied)
        assertEquals(
            ActionLayout(listOf(high, pinned), listOf(low, tied)),
            arrangeActions(input, 3),
        )
    }

    test("overflow-only actions reserve the trigger even when all commands otherwise fit") {
        val a = action("a", ActionPlacement.Pinned)
        val b = action("b")
        val extra = action("extra", ActionPlacement.Overflow)
        assertEquals(
            ActionLayout(listOf(a), listOf(b, extra)),
            arrangeActions(listOf(a, b, extra), 2),
        )
    }

    test("narrow and zero capacity never drop actions") {
        val input = listOf(action("a", ActionPlacement.Pinned), action("b", ActionPlacement.Pinned))
        val expected = ActionLayout(emptyList(), input)
        assertEquals(expected, arrangeActions(input, 1))
        assertEquals(expected, arrangeActions(input, 0))
        assertEquals(ActionLayout(emptyList(), emptyList()), arrangeActions(emptyList(), 0))
    }

    test("duplicate IDs and inaccessible empty labels are rejected") {
        assertFailsWith<IllegalArgumentException> {
            arrangeActions(listOf(action("same"), action("same")), 3)
        }
        assertFailsWith<IllegalArgumentException> {
            arrangeActions(listOf(Action.Command("id", "", Lucide.Copy, {})), 1)
        }
    }

    test("icon tooltips prefer the trailing side and stay within the window") {
        val position = IconTooltipPosition(10)
        val window = IntSize(300, 200)
        val tooltip = IntSize(80, 24)
        val anchor = IntRect(120, 40, 160, 80)
        assertEquals(
            IntOffset(170, 48),
            position.calculatePosition(anchor, window, LayoutDirection.Ltr, tooltip),
        )
        assertEquals(
            IntOffset(30, 48),
            position.calculatePosition(anchor, window, LayoutDirection.Rtl, tooltip),
        )
        assertEquals(
            IntOffset(170, 176),
            position.calculatePosition(
                IntRect(260, 180, 300, 200),
                window,
                LayoutDirection.Ltr,
                tooltip,
            ),
        )
        assertEquals(
            IntOffset(0, 90),
            position.calculatePosition(anchor, window, LayoutDirection.Ltr, IntSize(200, 24)),
        )
    }

    test("popup opens below when possible and aligns with the anchor end") {
        val position = ActionMenuPosition(4)
        assertEquals(
            IntOffset(170, 74),
            position.calculatePosition(
                IntRect(250, 22, 310, 70),
                IntSize(400, 400),
                LayoutDirection.Ltr,
                IntSize(140, 180),
            ),
        )
    }

    test("popup opens above near the bottom and clamps horizontal bounds") {
        val position = ActionMenuPosition(4)
        assertEquals(
            IntOffset(0, 76),
            position.calculatePosition(
                IntRect(8, 260, 56, 308),
                IntSize(300, 320),
                LayoutDirection.Ltr,
                IntSize(140, 180),
            ),
        )
        assertEquals(
            IntOffset(160, 74),
            position.calculatePosition(
                IntRect(275, 22, 323, 70),
                IntSize(300, 306),
                LayoutDirection.Rtl,
                IntSize(140, 180),
            ),
        )
    }
}
