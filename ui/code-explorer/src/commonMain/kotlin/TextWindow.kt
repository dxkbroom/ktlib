package io.github.dxkbroom.code.explorer

/** The displayed UTF-8 slice, with byte coordinates that remain meaningful without a line index. */
data class TextWindow(
    val text: String,
    val start: Long,
    val endExclusive: Long,
    val totalBytes: Long,
) {
    val isWholeFile: Boolean
        get() = start == 0L && endExclusive == totalBytes
}

sealed interface WindowContent {
    data class Text(val window: TextWindow) : WindowContent

    data object NonUtf8 : WindowContent
}

/**
 * Align the visible slice to UTF-8 code points. For a nonterminal page, the next request starts
 * before a trailing incomplete code point. No fabricated absolute line offsets are used.
 */
fun decodeWindow(page: BytePage): WindowContent {
    val bytes = page.bytes
    var start = 0
    if (page.offset != 0L) {
        while (start < minOf(3, bytes.size) && isContinuation(bytes[start])) start++
    }
    var end = bytes.size
    if (page.hasMore && end > start) {
        var lead = end - 1
        while (lead > start && isContinuation(bytes[lead])) lead--
        val first = bytes[lead].toInt() and 0xff
        val width =
            when (first) {
                in 0xc2..0xdf -> 2
                in 0xe0..0xef -> 3
                in 0xf0..0xf4 -> 4
                else -> 1
            }
        if (end - lead < width && (lead + 1 until end).all { isContinuation(bytes[it]) }) end = lead
    }
    if (end <= start && page.hasMore) return WindowContent.NonUtf8
    if ((start until end).any { bytes[it] == 0.toByte() }) return WindowContent.NonUtf8
    val text =
        try {
            bytes.decodeToString(start, end, throwOnInvalidSequence = true)
        } catch (_: Exception) {
            return WindowContent.NonUtf8
        }
    return WindowContent.Text(
        TextWindow(text, page.offset + start, page.offset + end, page.totalBytes),
    )
}

private fun isContinuation(byte: Byte): Boolean = (byte.toInt() and 0xc0) == 0x80
