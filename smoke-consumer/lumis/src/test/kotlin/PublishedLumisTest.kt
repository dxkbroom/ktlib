package io.github.dxkbroom.smoke

import de.infix.testBalloon.framework.core.testSuite
import io.github.dxkbroom.lumis.Lumis
import kotlin.test.assertEquals
import kotlin.test.assertTrue

val PublishedLumisTest by testSuite {
    test("published JNI artifact can highlight without a repository project dependency") {
        val source = "val n = 1"
        val result = Lumis().highlight(source, "kotlin")
        assertEquals(source, result.source)
        assertTrue(result.tokens.any { it.scope?.startsWith("keyword") == true })
    }
}
