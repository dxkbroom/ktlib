package io.github.dxkbroom.lumis.nieve.internal

/** Android packaged library loader; the JNI declarations are generated from Rust's ABI. */
internal fun loadNativeNieve() {
    System.loadLibrary("ktlib_lumis_nieve")
}
