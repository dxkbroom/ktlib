package io.github.dxkbroom.rustfixture

import io.github.dxkbroom.rustfixture.internal.NativeMath

internal actual fun rawSquare(value: Int): Int = NativeMath.square(value)
