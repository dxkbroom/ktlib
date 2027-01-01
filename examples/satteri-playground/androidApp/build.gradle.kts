plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

group = "io.github.dxkbroom.examples"

android {
    namespace = "io.github.dxkbroom.examples.satteri.playground"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    ndkVersion = "29.0.14206865"
    defaultConfig {
        applicationId = "io.github.dxkbroom.examples.satteri.playground"
        minSdk = 28
        targetSdk = 36
        versionCode = 5
        versionName = "0.4.0"
        ndk { abiFilters += "arm64-v8a" }
    }
    providers.gradleProperty("playgroundDebugKeystore").orNull?.let { keystore ->
        signingConfigs.getByName("debug") { storeFile = file(keystore) }
    }
    packaging { jniLibs.useLegacyPackaging = true }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    buildFeatures {
        compose = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":examples:satteri-playground"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.runtime)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel)
}
