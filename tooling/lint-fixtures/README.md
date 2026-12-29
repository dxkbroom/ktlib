# Gradle integration fixture

Run `./gradlew :tooling:lint-fixtures:verifySemanticLint`. The Gradle
`detektMain` compilation-aware task loads custom rules via ServiceLoader
from the real plugin JAR, analyzes the fixture with Kotlin Analysis API,
and emits Checkstyle XML. Verification compares the exact line and rule
ID for every marker (`// lint: report RuleName`), rejecting both unexpected
findings and missing findings. The fixture alone has a compile-only Jupiter
API dependency to resolve real Jupiter annotation symbols. Local shadow
declarations, receiver methods and the TestBalloon DSL must not cause
findings.
