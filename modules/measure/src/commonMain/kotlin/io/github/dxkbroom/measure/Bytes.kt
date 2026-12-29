package io.github.dxkbroom.measure

private val units = listOf("B", "KiB", "MiB", "GiB", "TiB", "PiB", "EiB")

/**
 * Formats a non-negative byte count using binary units.
 *
 * Values below one KiB are exact. Larger values are rounded half-up to one
 * decimal place; trailing ".0" is omitted. Unit promotion occurs if rounding
 * reaches 1024. Negative values are rejected. Output is locale-independent.
 */
public fun formatBytes(bytes: Long): String {
    require(bytes >= 0) { "Byte count must be non-negative" }
    if (bytes < 1024) return "$bytes B"

    var unit = 1L
    var index = 0
    while (index < units.lastIndex && bytes / unit >= 1024) {
        unit *= 1024
        index++
    }
    var whole = bytes / unit
    val remainder = bytes % unit
    // A tenth rounds up at (2 * n + 1) / 20 of a unit. Compute
    // ceil(unit * factor / 20) without overflowing even for EiB.
    var tenths = 0
    while (tenths < 10) {
        val factor = 2 * tenths + 1
        val threshold = (unit / 20) * factor + ((unit % 20) * factor + 19) / 20
        if (remainder < threshold) break
        tenths++
    }
    if (tenths == 10) {
        whole++
        tenths = 0
    }
    if (whole == 1024L && index < units.lastIndex) {
        index++
        whole = 1
    }
    return if (tenths == 0) "$whole ${units[index]}"
    else "$whole.$tenths ${units[index]}"
}
