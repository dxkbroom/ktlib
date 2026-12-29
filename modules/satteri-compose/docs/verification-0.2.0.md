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

## Actual native browser UI

The shared Kotlin/Wasm app built successfully. Chrome for Testing 159 ran the
actual compiled Compose UI, not a static HTML model. The desktop run passed 18
interaction assertions: split editor/preview, custom inline/code/structural
table-cell renderers (original 1024 retained), plugin transform, duplicate
heading outline targets, revealing a folded descendant through actual TOC
navigation, manual folding, safe resolved reference callback with no external
navigation, inert unsafe link, MDAST/HAST tree views, synthetic real keyboard
editing, and state-preserving Storage tab. An initial mobile overflow assertion
had mistaken a clipped Compose AX placeholder for a visible cell; the focused
390×844 phone run passed all seven checks. A real horizontal CDP wheel gesture
(deltaX 900) moved the sixth table cell from a clipped placeholder into the
viewport while the document heading stayed at precisely the same coordinates.

Visual QA identified a disclosure triangle that the browser font lacked. The
final implementation uses native `+`/`-` controls with accessible expanded state.
The rebuilt final distribution passed five focused Chrome checks including
visible plus/minus, nested folded heading visibility, recollapse and actual
custom structural cell. Final four assets loaded HTTP 200, no page runtime
exceptions; only known software WebGL warnings. Browser and device are distinct:
no Android-device UI execution is claimed.

## Android APK and local distribution

Actual isolated ARM64 Cargo cross-build and both same-revision APK builds
passed. The final exact source rebuild after KDoc cleanup and font-safe control
polish passed again, including Spotless check. The release is v2 signed,
ARM64-only, version 0.2.0/code 2, min SDK28/target36, 16KiB aligned, retains all
16 native JNI class/method descriptors and matching ELF exports; no physical
device run. See [exact final size comparison and digest](../../../examples/multiplatform/docs/apk-size.md).

Final Gradle run (201 tasks, 96 executed, 105 up-to-date; 4m27s) completed actual
final Wasm distribution, all ten targeted Detekt syntax/type-aware tasks
(Compose and shared example JVM/Android main/test), Spotless, and eight **local**
Maven artifacts for Satteri and Satteri Compose `0.2.0` root KMP metadata, JVM,
Android and Wasm/JS. No packages were published remotely. The test-only host JNI
artifact is not present in published Gradle metadata. Apple runtime/link and
physical device UI are not verified on this Linux host.

Both independent Maven-only consumers passed against the final local release
coordinates: Satteri core **2/2** (37s), and Satteri Compose **1/1** (1m50s; actual
public composable registry/delegation API compiled, native parser loaded).
Neither uses a repository project dependency. The Compose consumer uses the
published root coordinate, not a manually extracted host library. The prior
upstream parser/arena conformance suites were not repeated solely for a
presentation release; the new tests exercise rendering and owned integration.
