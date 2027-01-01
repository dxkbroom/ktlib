# JNI resolves the generated Kotlin class and its native methods by exported symbol name.
# Limit the retention rule to that boundary; other Kotlin/Compose classes can be optimized.
-keepclasseswithmembers,allowoptimization,includedescriptorclasses class io.github.dxkbroom.lumis.nieve.internal.NativeNieve {
    native <methods>;
}
