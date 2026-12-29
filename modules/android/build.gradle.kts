plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.testballoon)
    `maven-publish`
}

android {
    namespace = "io.github.dxkbroom.android"
    compileSdk = 36
    defaultConfig {
        minSdk = 28
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

dependencies {
    implementation(project(":modules:text"))
    implementation(project(":modules:measure"))
    testImplementation(libs.testballoon.core)
    testImplementation(libs.junit4)
}

publishing {
    publications {
        register<MavenPublication>("release") {
            artifactId = "android"
        }
    }
    repositories {
        maven {
            name = "smoke"
            url = rootProject.layout.buildDirectory.dir("maven-repo").get().asFile.toURI()
        }
    }
}

// AGP creates the release software component after variant configuration.
afterEvaluate {
    publishing.publications.named<MavenPublication>("release") {
        from(components["release"])
    }
}
