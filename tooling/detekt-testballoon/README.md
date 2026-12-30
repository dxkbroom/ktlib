# Detekt + TestBalloon integration

Use a genuine TestBalloon test-level fixture with Detekt's Kotlin Analysis API:

```kotlin
val MyRuleTest by testSuite {
    detektFixture().asParameterForEach {
        test("reports a resolved call") { detekt ->
            val findings = detekt.lint(MyRule(Config.empty), "fun main() = Unit")
            assertEquals(0, findings.size)
        }
    }
}
```

`detektFixture()` extends TestBalloon's `TestSuiteScope` and delegates to its
native `testFixture` factory. Choose `asParameterForEach` (or
`asContextForEach`) so each test receives a lazily created, isolated fixture.
Optional Java source roots are captured along with the test worker's actual
context-classloader classpath.

Detekt alpha.8's JUnit resolver only builds this path container, not an open compiler session. The fixture calls
Detekt's real `lintWithContext` for every invocation, which creates and disposes its own K2 Analysis API engine with
`use`, including on failure. A shared coroutine mutex is acquired only for the synchronous compiler invocation, not the
test body. The adapter returns immutable finding snapshots, rather than retaining PSI or analysis sessions. Tests may
suspend freely between invocations. Pass a fresh Rule instance for each call; finding positions refer to the exact
supplied source. The coroutine dependency matches the version published by TestBalloon 1.2.1 (1.10.2), rather than
independently upgrading core while leaving test on the old ABI.

Set `systemProperty("compile-test-snippets", "true")` on your Gradle Test
task to reject invalid snippets, as Detekt otherwise permits compilation
errors by default.

## Local Maven smoke publication

From the repository root:

```sh
./gradlew :tooling:detekt-testballoon:test
./gradlew :tooling:detekt-testballoon:publishAllPublicationsToSmokeRepository
```

The local artifact is `io.github.dxkbroom:detekt-testballoon:0.1.0-SNAPSHOT`
in the root `build/maven-repo`. It exposes TestBalloon Core and Detekt API
types transitively and implements semantic analysis with `detekt-test`.
No remote publication is configured.

Reference: TestBalloon 1.2.1
[fixture API](https://github.com/infix-de/testBalloon/blob/1.2.1/testBalloon-framework-core/src/commonMain/kotlin/de/infix/testBalloon/framework/core/TestFixture.kt);
Detekt alpha.8
[environment factory](https://github.com/detekt/detekt/blob/v2.0.0-alpha.8/detekt-test-utils/src/main/kotlin/dev/detekt/test/utils/KotlinEnvironmentContainer.kt)
and
[semantic test lifecycle](https://github.com/detekt/detekt/blob/v2.0.0-alpha.8/detekt-test/src/main/kotlin/dev/detekt/test/RuleExtensions.kt).
