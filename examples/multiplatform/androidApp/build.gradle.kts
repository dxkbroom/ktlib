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
        versionCode = 2
        versionName = "0.2.0"
        // The embedded Satteri JNI release currently ships Android ARM64 only.
        ndk { abiFilters += "arm64-v8a" }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Experimental, installable release build; not a production signing identity.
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
