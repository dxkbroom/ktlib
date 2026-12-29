package io.github.dxkbroom.smoke

import de.infix.testBalloon.framework.core.testSuite
import dev.detekt.api.Config
import dev.detekt.rules.style.UnusedPrivateFunction
import dev.detekt.test.lintWithContext
import io.github.dxkbroom.tooling.detekt.testballoon.withDetektEnvironment
import kotlin.test.assertEquals

val DetektAdapterSmokeTest by testSuite {
    test("resolves the published adapter with a real type-aware Detekt rule") {
        val findings = withDetektEnvironment { environment ->
            UnusedPrivateFunction(Config.empty)
                .lintWithContext(environment, "private fun unused() = 42")
                .size
        }
        assertEquals(1, findings)
    }
}
