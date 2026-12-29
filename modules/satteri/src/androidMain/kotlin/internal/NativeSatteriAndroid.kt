package io.github.dxkbroom.satteri.internal

/** Android packaged library loader; the JNI declarations are generated from Rust's ABI. */
internal fun loadNativeSatteri() {
    System.loadLibrary("ktlib_satteri")
}
