package io.github.dxkbroom.text

import java.text.Normalizer
import java.util.Locale

/**
 * Turns text into an ASCII slug, stripping decomposable accents.
 *
 * Runs of characters outside ASCII letters and digits become a single hyphen. An input with no
 * supported characters produces the empty string. This is a deliberately lossy identifier helper,
 * not full transliteration or URL escaping.
 */
public fun slugify(input: String): String {
    val normalized = Normalizer.normalize(input, Normalizer.Form.NFKD).lowercase(Locale.ROOT)
    return buildString(normalized.length) {
        var separatorPending = false
        for (character in normalized) {
            when {
                character in 'a'..'z' || character in '0'..'9' -> {
                    if (separatorPending && isNotEmpty()) append('-')
                    append(character)
                    separatorPending = false
                }
                isCombiningMark(character) -> Unit
                else -> separatorPending = isNotEmpty()
            }
        }
    }
}

private fun isCombiningMark(character: Char): Boolean =
    when (Character.getType(character)) {
        Character.NON_SPACING_MARK.toInt(),
        Character.COMBINING_SPACING_MARK.toInt(),
        Character.ENCLOSING_MARK.toInt() -> true
        else -> false
    }
