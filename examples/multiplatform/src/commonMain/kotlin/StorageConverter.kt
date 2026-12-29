package io.github.dxkbroom.examples.multiplatform

import io.github.dxkbroom.measure.formatBytes

/** Available input units; conversions deliberately avoid floating-point arithmetic. */
internal enum class StorageUnit(val label: String, val multiplier: Long) {
    Bytes("B", 1L),
    KiB("KiB", 1024L),
    MiB("MiB", 1024L * 1024),
    GiB("GiB", 1024L * 1024 * 1024),
    TiB("TiB", 1024L * 1024 * 1024 * 1024),
}

internal sealed interface StorageConversion {
    data object Empty : StorageConversion

    data class Invalid(val message: String) : StorageConversion

    data class Value(val bytes: Long, val formatted: String) : StorageConversion
}

/** Convert a non-negative whole quantity to bytes, rejecting values beyond Long.MAX_VALUE. */
internal fun convertStorage(input: String, unit: StorageUnit): StorageConversion {
    val text = input.trim()
    if (text.isEmpty()) return StorageConversion.Empty
    if (text.any { it !in '0'..'9' }) {
        return StorageConversion.Invalid("Enter a non-negative whole number.")
    }
    val quantity = text.toLongOrNull()
    if (quantity == null || quantity > Long.MAX_VALUE / unit.multiplier) {
        return StorageConversion.Invalid("This quantity is too large for a 64-bit byte count.")
    }
    val bytes = quantity * unit.multiplier
    return StorageConversion.Value(bytes, formatBytes(bytes))
}
