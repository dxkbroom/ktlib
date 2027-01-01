package io.github.dxkbroom.examples.code.playground

import de.infix.testBalloon.framework.core.testSuite
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

val RevealTest by testSuite {
    test("desktop reveal preserves a path with spaces and quotes as one argument") {
        val file = File("dir/a b's #1.kt").absoluteFile
        val linux = revealCommand("Linux", file)
        assertEquals("org.freedesktop.FileManager1.ShowItems", linux[linux.lastIndex - 2])
        assertTrue(linux[linux.lastIndex - 1].endsWith("a%20b%27s%20%231.kt']"))
        assertEquals(listOf("open", "-R", file.absolutePath), revealCommand("Mac OS X", file))
        assertEquals(file.absolutePath, revealCommand("Windows 11", file).last())
    }
}
