import dev.detekt.gradle.Detekt
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.detekt)
}

kotlin {
    jvmToolchain(17)
    sourceSets.named("main") {
        dependencies {
            compileOnly(libs.junit.jupiter.api)
            compileOnly(libs.testballoon.core)
        }
    }
}

dependencies {
    detektPlugins(project(":tooling:lint-rules"))
}

detekt {
    config.setFrom(layout.projectDirectory.file("detekt.yml"))
    buildUponDefaultConfig = false
    disableDefaultRuleSets = true
    // This fixture deliberately contains violations. Verification below enforces them.
    ignoreFailures = true
}

val fixtureSource = layout.projectDirectory.file("src/main/kotlin/SemanticFixture.kt")
val fixtureExpected = layout.projectDirectory.file("semantic-expected.tsv")
val fixtureReport = layout.buildDirectory.file("reports/detekt/semantic-fixture.xml")

val analyzeFixture =
    tasks.named<Detekt>("detektMain") {
        reports {
            checkstyle {
                required.set(true)
                outputLocation.set(fixtureReport)
            }
        }
    }

val verifySemanticLint =
    tasks.register("verifySemanticLint") {
        group = "verification"
        description =
            "Checks actual Detekt Gradle findings against the explicit semantic fixture expectations."
        dependsOn(analyzeFixture)
        inputs.file(fixtureSource)
        inputs.file(fixtureExpected)
        inputs.file(fixtureReport)
        doLast {
            val expected =
                fixtureExpected.asFile
                    .readLines()
                    .drop(1)
                    .map { line ->
                        val (number, rule) = line.split('\t')
                        number.toInt() to rule
                    }
                    .sortedWith(compareBy({ it.first }, { it.second }))
            val parser = DocumentBuilderFactory.newInstance()
            parser.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            val findings =
                parser
                    .newDocumentBuilder()
                    .parse(fixtureReport.get().asFile)
                    .getElementsByTagName("error")
            val actual =
                (0 until findings.length)
                    .map { index ->
                        val finding = findings.item(index).attributes
                        val rule = finding.getNamedItem("source").nodeValue.substringAfterLast('.')
                        finding.getNamedItem("line").nodeValue.toInt() to rule
                    }
                    .sortedWith(compareBy({ it.first }, { it.second }))
            check(
                expected.map { it.second }.toSet() ==
                    setOf("NoImplicitStdout", "NoJupiterTest", "NoRedundantPublic") &&
                    actual == expected,
            ) {
                "Semantic lint fixture expected findings on $expected, received $actual"
            }
            logger.lifecycle(
                "Semantic Detekt fixture: ${actual.size} expected findings, no false positives.",
            )
        }
    }

tasks.check {
    dependsOn(verifySemanticLint)
}
