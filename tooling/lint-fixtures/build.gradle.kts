import dev.detekt.gradle.Detekt
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.detekt)
}

kotlin {
    jvmToolchain(17)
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

val fixtureSource =
    layout.projectDirectory.file(
        "src/main/kotlin/io/github/dxkbroom/tooling/lint/fixture/SemanticFixture.kt",
    )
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
        description = "Checks actual Detekt Gradle findings against semantic fixture markers."
        dependsOn(analyzeFixture)
        inputs.file(fixtureSource)
        inputs.file(fixtureReport)
        doLast {
            val expected =
                fixtureSource.asFile.readLines().mapIndexedNotNull { index, line ->
                    if (line.contains("// lint: report")) index + 1 else null
                }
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
                        val rule = finding.getNamedItem("source").nodeValue
                        check(rule.endsWith("NoImplicitStdout")) { "Unexpected rule: $rule" }
                        finding.getNamedItem("line").nodeValue.toInt()
                    }
                    .sorted()
            check(expected.isNotEmpty() && actual == expected) {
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
