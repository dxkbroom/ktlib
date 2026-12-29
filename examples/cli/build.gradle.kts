plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":modules:text"))
    implementation(project(":modules:measure"))
}

application { mainClass.set("io.github.dxkbroom.examples.cli.MainKt") }
