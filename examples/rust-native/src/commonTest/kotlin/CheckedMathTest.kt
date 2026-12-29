package io.github.dxkbroom.rustfixture

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertNull

val CheckedMathTest by testSuite {
    test("native checked square") {
        assertEquals(0, checkedSquare(0))
        assertEquals(144, checkedSquare(-12))
        assertEquals(2_147_395_600, checkedSquare(46_340))
    }

    test("native overflow is nullable") {
        assertNull(checkedSquare(46_341))
        assertNull(checkedSquare(Int.MIN_VALUE))
        assertNull(checkedSquare(Int.MAX_VALUE))
    }
}
