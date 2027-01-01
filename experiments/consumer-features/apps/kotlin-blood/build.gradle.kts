plugins {
    alias(libs.plugins.kotlin.multiplatform)
    id("io.github.dxkbroom.ktlib.consumer-features")
}

ktlib {
    lumis {
        languages("kotlin")
        requiresLanguages("blood")
        themes("catppuccin_mocha")
    }
}

kotlin {
    jvmToolchain(17)
    jvm()
    wasmJs {
        browser()
        binaries.executable()
    }
    sourceSets {
        commonMain {
            kotlin.srcDir("../../shared/src/commonMain/kotlin")
            dependencies {
                implementation(project(":kotlin-blood-lumis"))
                implementation(libs.coroutines.core)
            }
        }
        jvmMain { kotlin.srcDir("../../shared/src/jvmMain/kotlin") }
        wasmJsMain {
            kotlin.srcDir("../../shared/src/wasmJsMain/kotlin")
            resources.srcDir("../../shared/src/wasmJsMain/resources")
        }
    }
}
tasks.register<JavaExec>("probeJvm") {
    dependsOn("jvmJar")
    val target = kotlin.targets.getByName("jvm") as org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget
    val compilation = target.compilations.getByName("main")
    classpath(compilation.output.allOutputs, compilation.runtimeDependencyFiles)
    mainClass = "io.github.dxkbroom.spike.MainKt"
}
