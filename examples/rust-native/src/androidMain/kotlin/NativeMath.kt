package io.github.dxkbroom.rustfixture.internal

internal object NativeMath {
    init {
        System.loadLibrary("checked_math_core")
    }

    @JvmStatic external fun square(value: Int): Int
}
