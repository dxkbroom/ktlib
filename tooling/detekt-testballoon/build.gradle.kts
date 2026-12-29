plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.testballoon)
    `java-library`
    `maven-publish`
}

kotlin {
    jvmToolchain(17)
    sourceSets.named("main") {
        dependencies {
            api(libs.detekt.test.utils)
        }
    }
    sourceSets.named("test") {
        dependencies {
            implementation(kotlin("test"))
            implementation(libs.testballoon.core)
        }
    }
}

java {
    withSourcesJar()
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
        }
    }
    repositories {
        maven {
            name = "smoke"
            url = rootProject.layout.buildDirectory.dir("maven-repo").get().asFile.toURI()
        }
    }
}
