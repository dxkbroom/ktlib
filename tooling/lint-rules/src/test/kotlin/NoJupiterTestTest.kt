package io.github.dxkbroom.tooling.lint

import de.infix.testBalloon.framework.core.testSuite
import dev.detekt.api.Config
import io.github.dxkbroom.tooling.detekt.testballoon.DetektFixture
import io.github.dxkbroom.tooling.detekt.testballoon.detektFixture
import kotlin.test.assertEquals

private suspend fun DetektFixture.jupiterFindings(code: String): Int =
    lint(NoJupiterTest(Config.empty), code.trimIndent()).size

val NoJupiterTestTest by testSuite {
    detektFixture().asParameterForEach {
        test("rejects the real Jupiter annotation and fully qualified spelling") { detekt ->
            assertEquals(
                2,
                detekt.jupiterFindings(
                    """
                    import org.junit.jupiter.api.Test

                    @Test fun imported() {}
                    @org.junit.jupiter.api.Test fun qualified() {}
                    """,
                ),
            )
        }

        test("rejects an import alias") { detekt ->
            assertEquals(
                1,
                detekt.jupiterFindings(
                    """
                    import org.junit.jupiter.api.Test as Jupiter

                    @Jupiter fun aliased() {}
                    """,
                ),
            )
        }

        test("rejects an annotation reached through a Kotlin type alias") { detekt ->
            assertEquals(
                1,
                detekt.jupiterFindings(
                    """
                    typealias MyTest = org.junit.jupiter.api.Test

                    @MyTest fun aliased() {}
                    """,
                ),
            )
        }

        test("allows a same-named application annotation") { detekt ->
            assertEquals(
                0,
                detekt.jupiterFindings(
                    """
                    annotation class Test

                    @Test fun local() {}
                    """,
                ),
            )
        }

        test("allows a nested annotation which shadows the imported Jupiter class") { detekt ->
            assertEquals(
                1,
                detekt.jupiterFindings(
                    """
                    import org.junit.jupiter.api.Test

                    class Example {
                        annotation class Test
                        @Test fun local() {}
                        @org.junit.jupiter.api.Test fun external() {}
                    }
                    """,
                ),
            )
        }

        test("allows an unrelated imported annotation aliased to Test") { detekt ->
            assertEquals(
                0,
                detekt.jupiterFindings(
                    """
                    import kotlin.Deprecated as Test

                    @Test("unrelated") fun local() {}
                    """,
                ),
            )
        }
    }
}
