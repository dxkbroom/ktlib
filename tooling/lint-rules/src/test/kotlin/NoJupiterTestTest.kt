package io.github.dxkbroom.tooling.lint

import de.infix.testBalloon.framework.core.testSuite
import dev.detekt.api.Config
import dev.detekt.test.lintWithContext
import io.github.dxkbroom.tooling.detekt.testballoon.withDetektEnvironment
import kotlin.test.assertEquals

private fun jupiterFindings(code: String): Int = withDetektEnvironment { environment ->
    NoJupiterTest(Config.empty).lintWithContext(environment, code.trimIndent()).size
}

val NoJupiterTestTest by testSuite {
    test("rejects the real Jupiter annotation and fully qualified spelling") {
        assertEquals(
            2,
            jupiterFindings(
                """
                import org.junit.jupiter.api.Test

                @Test fun imported() {}
                @org.junit.jupiter.api.Test fun qualified() {}
                """,
            ),
        )
    }

    test("rejects an import alias") {
        assertEquals(
            1,
            jupiterFindings(
                """
                import org.junit.jupiter.api.Test as Jupiter

                @Jupiter fun aliased() {}
                """,
            ),
        )
    }

    test("rejects an annotation reached through a Kotlin type alias") {
        assertEquals(
            1,
            jupiterFindings(
                """
                typealias MyTest = org.junit.jupiter.api.Test

                @MyTest fun aliased() {}
                """,
            ),
        )
    }

    test("allows a same-named application annotation") {
        assertEquals(
            0,
            jupiterFindings(
                """
                annotation class Test

                @Test fun local() {}
                """,
            ),
        )
    }

    test("allows a nested annotation which shadows the imported Jupiter class") {
        assertEquals(
            1,
            jupiterFindings(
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

    test("allows an unrelated imported annotation aliased to Test") {
        assertEquals(
            0,
            jupiterFindings(
                """
                import kotlin.Deprecated as Test

                @Test("unrelated") fun local() {}
                """,
            ),
        )
    }
}
