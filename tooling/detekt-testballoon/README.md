# Detekt + TestBalloon bridge

Detekt 2.0.0-alpha.8's JUnit parameter resolver is a convenience around its
public `createEnvironment` helper. A KotlinEnvironmentContainer contains
source and classpath paths; it is not an open compiler session. Detekt's
`lintWithContext` opens an actual K2 Analysis API engine per invocation
and closes it with `use`, also on failure.

Use the adapter from ordinary TestBalloon bodies:

```kotlin
test("detects a real resolved call") {
    val count = withDetektEnvironment { environment ->
        MyRule(Config.empty).lintWithContext(environment, "fun main() = Unit").size
    }
    assertEquals(0, count)
}
```

The bridge captures the caller's context-classloader classpath on each
invocation, supports additional Java source roots, and serializes synchronous
semantic analysis within its JVM. It does not open or manage a second engine,
replace Detekt's semantic analysis with text matching, invoke JUnit
extensions, or hold a compiler session across suspended test bodies.

## Local Maven smoke publication

From the repository root, run:

```sh
./gradlew :tooling:detekt-testballoon:test
./gradlew :tooling:detekt-testballoon:publishAllPublicationsToSmokeRepository
```

The local artifact is `io.github.dxkbroom:detekt-testballoon:0.1.0-SNAPSHOT`
in the root `build/maven-repo`. A separate Gradle test project can consume
the same helper with `testImplementation` and Detekt's semantic
`detekt-test` API. The adapter exposes Detekt's test-utils types transitively
as an API dependency. No remote publication is configured.
