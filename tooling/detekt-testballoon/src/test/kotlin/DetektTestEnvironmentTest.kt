package io.github.dxkbroom.tooling.detekt.testballoon

import de.infix.testBalloon.framework.core.testSuite
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

val DetektTestEnvironmentTest by testSuite {
    test("captures the caller classpath and additional Java source roots") {
        val root = Files.createTempDirectory("detekt-testballoon")
        try {
            withDetektEnvironment(listOf(root)) { environment ->
                assertEquals(listOf(root), environment.javaSourceRoots)
                assertTrue(environment.jvmClasspathRoots.isNotEmpty())
            }
        } finally {
            Files.deleteIfExists(root)
        }
    }

    test("creates fresh classpath containers and releases the scope on failure") {
        val first = withDetektEnvironment { it }
        assertFailsWith<IllegalStateException> {
            withDetektEnvironment { error("intentional fixture failure") }
        }
        val next = withDetektEnvironment { it }
        assertNotSame(first, next)
        assertEquals(first.jvmClasspathRoots, next.jvmClasspathRoots)
    }
}
