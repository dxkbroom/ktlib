package io.github.dxkbroom.tooling.detekt.testballoon

import de.infix.testBalloon.framework.core.TestFixture
import de.infix.testBalloon.framework.core.TestSuiteScope
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import dev.detekt.test.lint
import dev.detekt.test.lintWithContext
import dev.detekt.test.utils.KotlinEnvironmentContainer
import dev.detekt.test.utils.createEnvironment
import java.nio.file.Path
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val analysisMutex = Mutex()

/** A lazy TestBalloon fixture; use asParameterForEach or asContextForEach for test isolation. */
fun TestSuiteScope.detektFixture(
    additionalJavaSourceRoots: List<Path> = emptyList(),
): TestFixture<DetektFixture> {
    val roots = additionalJavaSourceRoots.toList()
    return testFixture { DetektFixture(createEnvironment(roots)) }
}

/** Classpath and Java roots scoped to the fixture; no live compiler session is retained. */
class DetektFixture internal constructor(private val environment: KotlinEnvironmentContainer) {
    val javaSourceRoots: List<Path>
        get() = environment.javaSourceRoots.toList()

    val jvmClasspathRoots: List<Path>
        get() = environment.jvmClasspathRoots.toList()

    /**
     * Run Detekt's actual K2 analysis, wait for the shared compiler slot, then compile, visit and
     * dispose synchronously. The mutex never encloses a suspending test body. Return only durable
     * values, not PSI or analysis symbols whose engine has already closed. Use a fresh rule
     * instance for each invocation. Source positions refer to the exact supplied code.
     */
    suspend fun <R> lint(
        rule: R,
        code: String,
        vararg dependencyContents: String,
        allowCompilationErrors: Boolean = false,
    ): List<DetektFinding> where R : Rule, R : RequiresAnalysisApi = analysisMutex.withLock {
        rule
            .lintWithContext(
                environment,
                code,
                *dependencyContents,
                allowCompilationErrors = allowCompilationErrors,
            )
            .map(::snapshot)
    }

    /** Run a syntax-only rule using Detekt's parser and return durable source locations. */
    suspend fun lintSyntax(rule: Rule, code: String): List<DetektFinding> = analysisMutex.withLock {
        rule.lint(code).map(::snapshot)
    }

    private fun snapshot(finding: Finding): DetektFinding {
        val location = finding.entity.location
        return DetektFinding(
            message = finding.message,
            signature = finding.entity.signature,
            line = location.source.line,
            column = location.source.column,
            endLine = location.endSource.line,
            endColumn = location.endSource.column,
        )
    }
}

/** Immutable snapshot from a completed compiler invocation. */
data class DetektFinding(
    val message: String,
    val signature: String,
    val line: Int,
    val column: Int,
    val endLine: Int,
    val endColumn: Int,
)
