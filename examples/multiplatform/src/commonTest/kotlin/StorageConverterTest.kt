package io.github.dxkbroom.examples.multiplatform

import de.infix.testBalloon.framework.core.testSuite
import kotlin.test.assertEquals
import kotlin.test.assertIs

val StorageConverterTest by testSuite {
    test("converts binary units and uses the shared Measure formatter") {
        assertEquals(
            StorageConversion.Value(1536, "1.5 KiB"),
            convertStorage("1536", StorageUnit.Bytes),
        )
        assertEquals(
            StorageConversion.Value(1610612736, "1.5 GiB"),
            convertStorage("1536", StorageUnit.MiB),
        )
    }

    test("preserves zero and permits surrounding whitespace") {
        assertEquals(StorageConversion.Value(0, "0 B"), convertStorage(" 0 ", StorageUnit.GiB))
        assertEquals(StorageConversion.Value(1024, "1 KiB"), convertStorage(" 1 ", StorageUnit.KiB))
    }

    test("distinguishes empty input from incorrect quantities") {
        assertEquals(StorageConversion.Empty, convertStorage("  ", StorageUnit.Bytes))
        for (value in listOf("-1", "1.25", "1e3", "1,000")) {
            assertIs<StorageConversion.Invalid>(convertStorage(value, StorageUnit.KiB))
        }
    }

    test("rejects overflow before multiplying") {
        assertIs<StorageConversion.Invalid>(
            convertStorage(Long.MAX_VALUE.toString(), StorageUnit.KiB),
        )
        assertIs<StorageConversion.Invalid>(
            convertStorage("9223372036854775808", StorageUnit.Bytes),
        )
        val largest =
            assertIs<StorageConversion.Value>(
                convertStorage(Long.MAX_VALUE.toString(), StorageUnit.Bytes),
            )
        assertEquals(Long.MAX_VALUE, largest.bytes)
    }
}
