# Gradle integration fixture

Run `./gradlew :tooling:lint-fixtures:verifySemanticLint`. The Gradle
`detektMain` compilation-aware task loads the custom rule via ServiceLoader
from the real plugin JAR, analyzes the fixture with Kotlin Analysis API,
and emits Checkstyle XML. Verification checks the reported lines against
the two intentional markers and rejects unexpected rule IDs, false
positives, or a missing/empty result. The local shadow and receiver method
must not produce findings.
