# Custom semantic lint

`NoImplicitStdout` uses Kotlin Analysis API call resolution through Detekt
2.0.0-alpha.8 (Kotlin 2.5.0), not PSI-name matching. It catches actual
stdlib `kotlin.io.print` and `kotlin.io.println` calls, including alias
imports and function references. Local functions and methods on injected
receivers with the same name are permitted. The rule intentionally does
not forbid arbitrary `PrintStream` receivers or indirect function values.

`NoJupiterTest` resolves the annotation class ID, including import aliases,
fully-qualified uses and Kotlin type aliases. It rejects only
`org.junit.jupiter.api.Test`; local/shadowing annotations and other classes
with the same name are permitted. JUnit Platform remains a runtime used by
TestBalloon, which is not a violation. The Jupiter API appears only as a
fixture classpath dependency to resolve actual banned symbols.

These semantic rules implement `RequiresAnalysisApi`, so run `semanticLint` for actual
compilation-aware main and test analysis. `syntaxLint` is a separate plain
source check and cannot enforce semantic-only rules. Rule tests use ordinary
TestBalloon test bodies with a native `detektFixture().asParameterForEach`
fixture from the reusable `:tooling:detekt-testballoon` adapter and strict snippet compilation (`compile-test-snippets=true`). The
adapter invokes Detekt's actual `createEnvironment` and `lintWithContext`
helpers; it does not run JUnit extensions or simulate a compiler.



`NoOrdinaryComments` is a syntax-only PSI rule. It rejects ordinary line and
block comment tokens, including inline and nested comments, and permits Kotlin
KDoc. URLs, string literals, raw strings and character literals containing
comment delimiters are not comments. It has no special marker/region exceptions.
Useful public declaration documentation belongs in KDoc, while implementation
narration should be removed or expressed by clear names and structure.

The semantic fixture records expected rule IDs and source line numbers in
`tooling/lint-fixtures/semantic-expected.tsv` instead of embedding tooling
markers in Kotlin source. Rule behavior is exercised through the existing
TestBalloon Detekt fixture's syntax-only parser entry point.

## Gradle integration test

Run `./gradlew :tooling:lint-fixtures:verifySemanticLint` to load the plugin JAR through ServiceLoader and compare Checkstyle findings against the expected rule IDs and lines. Both missing and unexpected findings fail the check.


`NoRedundantPublic` detects explicit default public modifiers, including objects, type aliases, constructors and constructor properties. For overrides it checks K2-resolved inherited visibility: an explicit public modifier widening a protected or internal declaration is significant. Explicit API mode is exempt.
