plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "io.github.dxkbroom.spike"
    ndkVersion = "29.0.14206865"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.dxkbroom.spike.kotlinblood"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters += "arm64-v8a" }
    }
    sourceSets.named("main") {
        kotlin.directories += listOf("../../shared/src/commonMain/kotlin", "../../shared/src/androidMain/kotlin")
    }
    packaging { jniLibs.useLegacyPackaging = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
}
dependencies {
    implementation(project(":kotlin-blood-lumis"))
    implementation(libs.coroutines.core)
}

java {
    toolchain { languageVersion.set(JavaLanguageVersion.of(17)) }
}
