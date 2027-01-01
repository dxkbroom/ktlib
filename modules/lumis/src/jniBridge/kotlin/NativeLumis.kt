package io.github.dxkbroom.lumis.internal

internal object NativeLumis {
    init {
        loadNativeLumis()
    }

    @JvmStatic
    external fun request(operation: ByteArray, language: ByteArray, source: ByteArray): ByteArray
}
