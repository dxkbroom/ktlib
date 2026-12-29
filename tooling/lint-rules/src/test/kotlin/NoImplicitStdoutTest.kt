package io.github.dxkbroom.tooling.lint

import de.infix.testBalloon.framework.core.testSuite
import dev.detekt.api.Config
import dev.detekt.test.lintWithContext
import io.github.dxkbroom.tooling.detekt.testballoon.withDetektEnvironment
import kotlin.test.assertEquals

private fun findings(code: String): Int = withDetektEnvironment { environment ->
    NoImplicitStdout(Config.empty).lintWithContext(environment, code.trimIndent()).size
}

val NoImplicitStdoutTest by testSuite {
    test("reports actual stdlib println and print") {
        assertEquals(
            4,
            findings(
                """
                fun sample() {
                    println("text")
                    println()
                    kotlin.io.println(27)
                    print("text")
                }
                """,
            ),
        )
    }

    test("reports aliased import rather than matching its text") {
        assertEquals(
            1,
            findings(
                """
                import kotlin.io.println as emit
                fun sample() {
                    emit("prohibited")
                }
                """,
            ),
        )
    }

    test("ignores local function with the same name") {
        assertEquals(
            0,
            findings(
                """
                fun sample() {
                    fun println(value: String): String = value
                    println("permitted")
                }
                """,
            ),
        )
    }

    test("distinguishes injected receiver methods from stdlib") {
        assertEquals(
            1,
            findings(
                """
                class Output {
                    fun println(value: String) = value
                }
                fun sample(output: Output) {
                    output.println("permitted")
                    kotlin.io.println("prohibited")
                }
                """,
            ),
        )
    }

    test("distinguishes extension receiver and top-level call") {
        assertEquals(
            1,
            findings(
                """
                fun String.println(): String = this
                fun sample() {
                    "permitted".println()
                    println("prohibited")
                }
                """,
            ),
        )
    }

    test("reports stdlib callable reference") {
        assertEquals(
            1,
            findings(
                """
                val reference: (String) -> Unit = ::println
                """,
            ),
        )
    }
}
