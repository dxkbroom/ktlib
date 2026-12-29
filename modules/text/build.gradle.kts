plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.testballoon)
    `maven-publish`
}

kotlin {
    jvmToolchain(17)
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
