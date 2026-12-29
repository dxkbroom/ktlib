package io.github.dxkbroom.measure

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

val BytesTest by testSuite {
    test("formats byte values exactly") {
        assertEquals("0 B", formatBytes(0))
        assertEquals("1 B", formatBytes(1))
        assertEquals("1023 B", formatBytes(1023))
    }
    test("uses binary units and one decimal when needed") {
        assertEquals("1 KiB", formatBytes(1024))
        assertEquals("1.5 KiB", formatBytes(1536))
        assertEquals("2.5 MiB", formatBytes(2_621_440))
        assertEquals("1 GiB", formatBytes(1L shl 30))
        assertEquals("2 TiB", formatBytes(1L shl 41))
        assertEquals("1 PiB", formatBytes(1L shl 50))
    }
    test("rounds half-up without floating-point precision loss") {
        assertEquals("1 KiB", formatBytes(1075))
        assertEquals("1.1 KiB", formatBytes(1076))
        assertEquals("1.3 KiB", formatBytes(1280))
    }
    test("promotes units on precision boundary") {
        assertEquals("1023.9 KiB", formatBytes(1_048_524))
        assertEquals("1 MiB", formatBytes(1_048_525))
        assertEquals("1 MiB", formatBytes(1_048_576))
    }
    test("handles maximum Long without overflow") {
        assertEquals("1 EiB", formatBytes(1L shl 60))
        assertEquals("8 EiB", formatBytes(Long.MAX_VALUE))
    }
    test("rejects negative byte counts") {
        assertFailsWith<IllegalArgumentException> { formatBytes(-1) }
        assertFailsWith<IllegalArgumentException> { formatBytes(Long.MIN_VALUE) }
    }
}
