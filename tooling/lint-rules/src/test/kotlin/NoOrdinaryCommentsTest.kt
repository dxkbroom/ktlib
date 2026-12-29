package io.github.dxkbroom.tooling.lint

import de.infix.testBalloon.framework.core.testSuite
import dev.detekt.api.Config
import io.github.dxkbroom.tooling.detekt.testballoon.DetektFixture
import io.github.dxkbroom.tooling.detekt.testballoon.detektFixture
import kotlin.test.assertEquals

private suspend fun DetektFixture.commentLocations(code: String): List<Pair<Int, Int>> =
    lintSyntax(NoOrdinaryComments(Config.empty), code.trimIndent()).map { it.line to it.column }

val NoOrdinaryCommentsTest by testSuite {
    detektFixture().asParameterForEach {
        test("reports standalone, trailing and inline block comments at their own positions") {
            detekt ->
            assertEquals(
                listOf(1 to 1, 2 to 17, 3 to 9),
                detekt.commentLocations(
                    """
                    // note
                    val answer = 42 // trailing
                    val x = /* inline */ 1
                    """,
                ),
            )
        }

        test("counts a multiline nested block comment only once") { detekt ->
            assertEquals(
                listOf(1 to 1, 5 to 1),
                detekt.commentLocations(
                    """
                    /* outer
                     * /* nested */
                     * still outer
                     */
                    // independent
                    val x = 1
                    """,
                ),
            )
        }

        test("allows declaration KDoc and flags ordinary comments next to it") { detekt ->
            assertEquals(
                listOf(4 to 1),
                detekt.commentLocations(
                    """
                    /** A URL: https://example.com/path. */
                    class Example
                    /** More documentation. */
                    // narration
                    fun sample() = 1
                    """,
                ),
            )
        }

        test("allows comment-like text in strings, raw strings, URLs and characters") { detekt ->
            val quotes = "\"\"\""
            assertEquals(
                emptyList(),
                detekt.commentLocations(
                    """
                    val url = "https://example.com/a"
                    val text = "literal // and /* block */ and /** doc */"
                    val raw = ${quotes}// not a comment
                    /* also not a comment */${quotes}
                    val escaped = "quote: \" //"
                    val slash = '/'
                    """,
                ),
            )
        }

        test("reports real comments inside a string template expression") { detekt ->
            assertEquals(
                listOf(1 to 18),
                detekt.commentLocations("""val text = "${'$'}{ 1 /* actual */ }""""),
            )
        }

        test("does not exempt marker-like or suppression-style comments") { detekt ->
            assertEquals(
                listOf(1 to 1, 2 to 1),
                detekt.commentLocations(
                    """
                    //region Internal helpers
                    //noinspection unused
                    val x = 1
                    """,
                ),
            )
        }
    }
}
