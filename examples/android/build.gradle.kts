plugins {
    alias(libs.plugins.android.application)
}

// The app and AAR intentionally share the leaf project name "android".
// Keep their Gradle module identities distinct for dependency resolution.
group = "io.github.dxkbroom.examples"

android {
    namespace = "io.github.dxkbroom.examples.android"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.dxkbroom.examples.android"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":modules:android"))
}
