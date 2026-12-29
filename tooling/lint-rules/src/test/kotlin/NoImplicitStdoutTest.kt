package io.github.dxkbroom.tooling.lint

import de.infix.testBalloon.framework.core.testSuite
import dev.detekt.api.Config
import io.github.dxkbroom.tooling.detekt.testballoon.DetektFixture
import io.github.dxkbroom.tooling.detekt.testballoon.detektFixture
import kotlin.test.assertEquals

private suspend fun DetektFixture.findings(code: String): Int =
    lint(NoImplicitStdout(Config.empty), code.trimIndent()).size

val NoImplicitStdoutTest by testSuite {
    detektFixture().asParameterForEach {
        test("reports actual stdlib println and print") { detekt ->
            assertEquals(
                4,
                detekt.findings(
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

        test("reports aliased import rather than matching its text") { detekt ->
            assertEquals(
                1,
                detekt.findings(
                    """
                    import kotlin.io.println as emit
                    fun sample() {
                        emit("prohibited")
                    }
                    """,
                ),
            )
        }

        test("ignores local function with the same name") { detekt ->
            assertEquals(
                0,
                detekt.findings(
                    """
                    fun sample() {
                        fun println(value: String): String = value
                        println("permitted")
                    }
                    """,
                ),
            )
        }

        test("distinguishes injected receiver methods from stdlib") { detekt ->
            assertEquals(
                1,
                detekt.findings(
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

        test("distinguishes extension receiver and top-level call") { detekt ->
            assertEquals(
                1,
                detekt.findings(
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

        test("reports stdlib callable reference") { detekt ->
            assertEquals(
                1,
                detekt.findings(
                    """
                    val reference: (String) -> Unit = ::println
                    """,
                ),
            )
        }
    }
}
