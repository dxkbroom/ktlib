package io.github.dxkbroom.tooling.detekt.testballoon

import de.infix.testBalloon.framework.core.TestConfig
import de.infix.testBalloon.framework.core.invocation
import de.infix.testBalloon.framework.core.testSuite
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.RequiresAnalysisApi
import dev.detekt.api.Rule
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.jetbrains.kotlin.psi.KtNamedFunction

private class FixtureRule(private val visit: () -> Unit = {}) :
    Rule(Config.empty, "Fixture probe"), RequiresAnalysisApi {
    override fun visitNamedFunction(function: KtNamedFunction) {
        visit()
        report(Finding(Entity.from(function), "fixture saw ${function.name}"))
        super.visitNamedFunction(function)
    }
}

val DetektFixtureTest by
    testSuite(testConfig = TestConfig.invocation(TestConfig.Invocation.Concurrent)) {
        val roots = listOf(Path.of("src/test/kotlin").toAbsolutePath())
        val seen = ConcurrentHashMap.newKeySet<DetektFixture>()

        testSuite("isolated fixture values") {
            detektFixture(roots).asParameterForEach {
                test("captures caller classpath and additional Java roots") { detekt ->
                    assertTrue(seen.add(detekt))
                    assertEquals(roots, detekt.javaSourceRoots)
                    assertTrue(detekt.jvmClasspathRoots.isNotEmpty())
                    val findings = detekt.lint(FixtureRule(), "fun sample() = 42")
                    assertEquals("fixture saw sample", findings.single().message)
                    assertEquals(1, findings.single().line)
                }

                test("preserves source positions in an independent fixture") { detekt ->
                    assertTrue(seen.add(detekt))
                    val findings = detekt.lint(FixtureRule(), "\nfun other() = 42")
                    assertEquals("fixture saw other", findings.single().message)
                    assertEquals(2, findings.single().line)
                }
            }
        }

        testSuite("compiler lifecycle") {
            detektFixture().asParameterForEach {
                test("releases compiler resources after a failing rule") { detekt ->
                    assertTrue(seen.add(detekt))
                    assertFailsWith<IllegalStateException> {
                        detekt.lint(
                            FixtureRule { error("intentional visitor failure") },
                            "fun broken() = 1",
                        )
                    }
                    val recovered = detekt.lint(FixtureRule(), "fun recovered() = 2")
                    assertEquals("fixture saw recovered", recovered.single().message)
                }

                test("concurrent callers complete without overlapping compiler visitors") { detekt
                    ->
                    assertTrue(seen.add(detekt))
                    val active = AtomicInteger(0)
                    val visits = AtomicInteger(0)
                    val ready = AtomicInteger(0)
                    val gate = CompletableDeferred<Unit>()
                    fun rule() = FixtureRule {
                        assertEquals(1, active.incrementAndGet())
                        try {
                            visits.incrementAndGet()
                        } finally {
                            active.decrementAndGet()
                        }
                    }
                    suspend fun inspect(code: String): DetektFinding {
                        if (ready.incrementAndGet() == 2) gate.complete(Unit)
                        gate.await()
                        return detekt.lint(rule(), code).single()
                    }
                    coroutineScope {
                        val first = async(Dispatchers.Default) { inspect("fun first() = 1") }
                        val second = async(Dispatchers.Default) { inspect("fun second() = 2") }
                        assertEquals("fixture saw first", first.await().message)
                        assertEquals("fixture saw second", second.await().message)
                    }
                    assertEquals(2, visits.get())
                    assertEquals(0, active.get())
                }
            }
        }
    }
