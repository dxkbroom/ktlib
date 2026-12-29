package io.github.dxkbroom.android

import de.infix.testBalloon.framework.core.testSuite

val appStorageTests by testSuite {
    test("computes unavailable capacity without overflow") {
        val snapshot = StorageSnapshot(Long.MAX_VALUE, 1)
        check(snapshot.unavailableBytes == Long.MAX_VALUE - 1)
    }

    test("rejects invalid capacity") {
        check(runCatching { StorageSnapshot(-1, 0) }.exceptionOrNull() is IllegalArgumentException)
        check(
            runCatching { StorageSnapshot(100, 101) }.exceptionOrNull() is IllegalArgumentException,
        )
        check(
            runCatching { StorageSnapshot(100, -1) }.exceptionOrNull() is IllegalArgumentException,
        )
    }

    test("report composes text and measurement modules") {
        check(
            storageReport("App Storage", StorageSnapshot(2048, 1536)) ==
                "app-storage\nTotal: 2 KiB\nAvailable: 1.5 KiB\nUnavailable: 512 B",
        )
    }

    test("empty normalized title falls back to storage") {
        check(storageReport(" ", StorageSnapshot(0, 0)).startsWith("storage\n"))
    }
}
