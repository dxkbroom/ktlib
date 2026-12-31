package io.github.dxkbroom.lumis.nieve.internal

internal object NativeNieve {
    init {
        loadNativeNieve()
    }

    @JvmStatic
    external fun request(operation: ByteArray, language: ByteArray, source: ByteArray): ByteArray
}
