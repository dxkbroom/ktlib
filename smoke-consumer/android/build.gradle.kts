plugins {
    id("com.android.application")
}

android {
    namespace = "io.github.dxkbroom.smoke.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.dxkbroom.smoke.android"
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
    // No project dependencies: verify the published AAR and its transitive graph.
    implementation("io.github.dxkbroom:android:0.1.0-SNAPSHOT")
}
