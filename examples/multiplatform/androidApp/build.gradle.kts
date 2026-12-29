plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Android runs the common Compose UI from a separate application project.
group = "io.github.dxkbroom.examples"

android {
    namespace = "io.github.dxkbroom.examples.multiplatform"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.dxkbroom.examples.multiplatform"
        minSdk = 28
        targetSdk = 36
        versionCode = 3
        versionName = "0.2.1"
        ndk { abiFilters += "arm64-v8a" }
    }
    providers.gradleProperty("playgroundDebugKeystore").orNull?.let { keystore ->
        signingConfigs.getByName("debug") { storeFile = file(keystore) }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("debug")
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
    implementation(project(":examples:multiplatform"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.runtime)
    implementation(libs.activity.compose)
}
