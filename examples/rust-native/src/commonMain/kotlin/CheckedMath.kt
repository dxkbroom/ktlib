package io.github.dxkbroom.rustfixture

/** Returns null rather than overflowing a signed 32-bit integer. */
fun checkedSquare(value: Int): Int? = rawSquare(value).takeUnless { it == -1 }

internal expect fun rawSquare(value: Int): Int
