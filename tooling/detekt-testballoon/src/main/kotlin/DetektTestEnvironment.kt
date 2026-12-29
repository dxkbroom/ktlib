package io.github.dxkbroom.tooling.detekt.testballoon

import dev.detekt.test.utils.KotlinEnvironmentContainer
import dev.detekt.test.utils.createEnvironment
import java.nio.file.Path

private val analysisLock = Any()

/**
 * TestBalloon-compatible entry into Detekt's real K2 test environment.
 *
 * Detekt's JUnit resolver calls createEnvironment, which captures the current thread context
 * classloader and Java roots in a data container. It owns no resources: lintWithContext creates and
 * closes its KotlinAnalysisApiEngine for each call, including on exceptions. Serialize analysis
 * within this test JVM because IntelliJ/Analysis API setup uses shared platform state. Keep all
 * analysis synchronous inside [block].
 */
fun <T> withDetektEnvironment(
    additionalJavaSourceRootPaths: List<Path> = emptyList(),
    block: (KotlinEnvironmentContainer) -> T,
): T =
    synchronized(analysisLock) {
        block(createEnvironment(additionalJavaSourceRootPaths))
    }
