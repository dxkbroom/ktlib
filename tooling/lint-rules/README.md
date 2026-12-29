# Custom semantic lint

`NoImplicitStdout` uses Kotlin Analysis API call resolution through Detekt
2.0.0-alpha.8 (Kotlin 2.5.0), not PSI-name matching. It catches actual
stdlib `kotlin.io.print` and `kotlin.io.println` calls, including alias
imports and function references. Local functions and methods on injected
receivers with the same name are permitted. The rule intentionally does
not forbid arbitrary `PrintStream` receivers or indirect function values.

The rule implements `RequiresAnalysisApi`, so a Detekt task must run with
full type analysis. Unit tests use `lintWithContext` and an official
Kotlin environment, rather than the syntax-only `lint` helper.
