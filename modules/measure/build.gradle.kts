plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.testballoon)
    `maven-publish`
}

kotlin {
    jvmToolchain(17)
    jvm()
    js {
        nodejs()
    }
    linuxX64()

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.testballoon.core)
        }
    }
}

publishing {
    repositories {
        maven {
            name = "smoke"
            url = rootProject.layout.buildDirectory.dir("maven-repo").get().asFile.toURI()
        }
    }
}

// Use the Node.js version installed by the developer (for example via mise).
// This avoids introducing a project-level distribution repository.
plugins.withType<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin> {
    project.the<org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec>().download = false
}
