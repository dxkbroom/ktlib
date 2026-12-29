# Android library

An Android-specific AAR providing a small `Context.appStorageSnapshot()` extension and a
pure `storageReport(label, snapshot)` formatter. The Android boundary calls
`StatFs` for the app's private files directory; it does not request broad storage
permissions. This reports volume capacity, not the size of app files.

The formatter uses the text and multiplatform measure modules internally.

```kotlin
val snapshot = context.appStorageSnapshot()
val report = storageReport("App storage", snapshot)
```

From the repository root:

```sh
./gradlew :modules:android:testDebugUnitTest
./gradlew :modules:android:publishReleasePublicationToSmokeRepository
```

The host-side TestBalloon tests exercise the pure snapshot validation and formatter.
The actual `StatFs` call is exercised by the example application's Refresh button
on a device. The AAR and sources JAR publish to the root file Maven repository;
no credentials or remote publishing are required.
