plugins {
    kotlin("jvm") version "2.5.0"
    `java-gradle-plugin`
}
repositories {
    gradlePluginPortal()
    mavenCentral()
}
gradlePlugin {
    plugins {
        create("consumerFeatures") {
            id = "io.github.dxkbroom.ktlib.consumer-features"
            implementationClass = "io.github.dxkbroom.spike.ConsumerFeaturePlugin"
        }
    }
}

kotlin { jvmToolchain(17) }
