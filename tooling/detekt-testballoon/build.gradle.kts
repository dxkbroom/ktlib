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
            api(libs.testballoon.core)
            api(libs.detekt.api)
            implementation(libs.detekt.test)
            implementation(libs.testballoon.coroutines.core)
        }
    }
    sourceSets.named("test") {
        dependencies {
            implementation(kotlin("test"))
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

tasks.withType<Test>().configureEach { systemProperty("compile-test-snippets", "true") }
