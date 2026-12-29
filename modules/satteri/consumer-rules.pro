# Rust resolves this exact Java class and static JNI method by symbol name.
-keepclasseswithmembernames,includedescriptorclasses class io.github.dxkbroom.satteri.internal.NativeSatteri {
    native <methods>;
}
