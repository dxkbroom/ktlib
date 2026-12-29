package io.github.dxkbroom.rustfixture.consumer

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.rustfixture.checkedSquare
import kotlin.test.assertEquals
import kotlin.test.assertNull

val RustNativeConsumerTest by testSuite {
    test("published Rust artifact loads through Gradle variant metadata") {
        assertEquals(169, checkedSquare(-13))
        assertNull(checkedSquare(Int.MAX_VALUE))
    }
}
