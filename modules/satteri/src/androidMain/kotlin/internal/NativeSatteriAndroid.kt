package io.github.dxkbroom.satteri.internal

/** Android resolves the matching ABI's prebuilt JNI library from the app/AAR. */
internal object NativeSatteri {
    init {
        System.loadLibrary("ktlib_satteri")
    }

    @JvmStatic external fun arenaOp(op: Int, handle: Int, input: ByteArray): ByteArray
}
