package io.github.dxkbroom.android

import android.content.Context
import android.os.StatFs
import io.github.dxkbroom.measure.formatBytes
import io.github.dxkbroom.text.slugify

/** Capacity of the volume holding the application-private files directory. */
public data class StorageSnapshot(
    public val totalBytes: Long,
    public val availableBytes: Long,
) {
    init {
        require(totalBytes >= 0) { "Total bytes must be non-negative." }
        require(availableBytes in 0..totalBytes) {
            "Available bytes must be within volume capacity."
        }
    }

    public val unavailableBytes: Long
        get() = totalBytes - availableBytes
}

/**
 * Reads filesystem capacity for this app's private files directory.
 *
 * This does not scan the app's own files or request a storage permission. "Available" is the space
 * accessible to the app as reported by Android's StatFs, not app-owned bytes. The result describes
 * a point in time and can change.
 */
public fun Context.appStorageSnapshot(): StorageSnapshot {
    val stats = StatFs(filesDir.absolutePath)
    return StorageSnapshot(
        totalBytes = stats.totalBytes,
        availableBytes = stats.availableBytes,
    )
}

/** Formats a snapshot using the reusable text and multiplatform measurement libraries. */
public fun storageReport(label: String, snapshot: StorageSnapshot): String = buildString {
    appendLine(slugify(label).ifBlank { "storage" })
    appendLine("Total: ${formatBytes(snapshot.totalBytes)}")
    appendLine("Available: ${formatBytes(snapshot.availableBytes)}")
    append("Unavailable: ${formatBytes(snapshot.unavailableBytes)}")
}
