package io.github.dxkbroom.smoke

import de.infix.testBalloon.framework.core.testSuite
import dev.detekt.api.Config
import dev.detekt.rules.style.UnusedPrivateFunction
import io.github.dxkbroom.tooling.detekt.testballoon.detektFixture
import kotlin.test.assertEquals

val DetektAdapterSmokeTest by testSuite {
    detektFixture().asParameterForEach {
        test("resolves the published adapter with a real type-aware Detekt rule") { detekt ->
            val findings =
                detekt.lint(UnusedPrivateFunction(Config.empty), "private fun unused() = 42")
            assertEquals(1, findings.size)
        }
    }
}
