# Native Compose renderer 0.2.0 verification

This rendering release adds native presentation behavior, not a second Markdown
parser. Tests target the Kotlin/native boundary and presentation models: exact
typed registry dispatch/delegation, actual inline span output, callout metadata
and nested edits, duplicate/explicit heading IDs, fragment resolution and root
identity, playground parser/plugin state and bounded AST inspection.

## Host tests

| Suite | Tests | Failures/errors/skips |
| --- | ---: | ---: |
| Satteri Compose JVM | 12 | 0 |
| Satteri Compose Android host | 12 | 0 |
| Shared example desktop JVM | 7 | 0 |
| Shared example Android host | 7 | 0 |
| **Total** | **38** | **0** |

Real Android host tests initially found a missing transitive native library path:
the generated Android API was executed on the host JVM, whose classpath did not
contain the host Cargo shared library. The test-only consumable host JNI artifact
now resolves the current host output and supplies its directory as a lazy JVM
argument to both consumers. It is separate from ARM64 Android runtime artifacts
and Maven published components. After fixing the Gradle declarable/resolvable
configuration role separation, the actual host retry passed (36 tasks, 9
executed, 27 up-to-date, 1 minute). The earlier desktop suites passed on the
same rendering source. Native nested callout tests passed, including metadata
preservation with both outer and inner callout edits.

No physical Android device or Apple runtime execution is claimed.
