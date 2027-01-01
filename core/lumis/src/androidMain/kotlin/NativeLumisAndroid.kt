package io.github.dxkbroom.lumis.internal

/** Android packaged library loader; the JNI declarations are generated from Rust's ABI. */
internal fun loadNativeLumis() {
    System.loadLibrary("ktlib_lumis")
}
