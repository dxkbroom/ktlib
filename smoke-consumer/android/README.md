# Published AAR smoke consumer

This is a separate Gradle build, not a subproject of the source monorepo. Its only
library dependency is the Maven coordinate `io.github.dxkbroom:android:0.1.0-SNAPSHOT`.
The text and measure dependencies must resolve transitively from the same file
Maven repository. No source project dependency or composite build is used.

After publishing all three libraries to the file repository from the main build:

```sh
./gradlew -p smoke-consumer :android:assembleDebug
./gradlew -p smoke-consumer :android:dependencies --configuration debugRuntimeClasspath
```

The standalone Android Activity checks the expected report format and shows a
real storage-volume snapshot when launched. Assembling the APK verifies dependency
resolution and compilation; running the Activity requires a device or emulator.
