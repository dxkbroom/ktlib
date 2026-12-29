package io.github.dxkbroom.tooling.lint

import dev.detekt.api.Config
import dev.detekt.test.junit.KotlinCoreEnvironmentTest
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.KotlinEnvironmentContainer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@KotlinCoreEnvironmentTest
class NoImplicitStdoutTest(private val environment: KotlinEnvironmentContainer) {
    private fun findings(code: String): Int =
        NoImplicitStdout(Config.empty).lintWithContext(environment, code.trimIndent()).size

    @Test
    fun reportsActualStdlibPrintlnAndPrint() {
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

    @Test
    fun reportsAliasedImportRatherThanMatchingItsText() {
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

    @Test
    fun ignoresLocalFunctionWithTheSameName() {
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

    @Test
    fun distinguishesInjectedReceiverMethodsFromStdlib() {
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

    @Test
    fun distinguishesExtensionReceiverAndTopLevelCall() {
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

    @Test
    fun reportsStdlibCallableReference() {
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
