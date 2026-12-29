package io.github.dxkbroom.rustfixture

import io.github.dxkbroom.rustfixture.internal.cinterop.checked_square
import kotlinx.cinterop.ExperimentalForeignApi

@OptIn(ExperimentalForeignApi::class)
internal actual fun rawSquare(value: Int): Int = checked_square(value)
