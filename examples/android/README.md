# Android example application

A deliberately small native Activity consuming the Android AAR via a project dependency.
It renders an app-private storage volume report on launch and refreshes on demand.
No storage permissions are requested.

```sh
./gradlew :examples:android:assembleDebug
adb install -r examples/android/build/outputs/apk/debug/android-debug.apk
adb shell am start -n io.github.dxkbroom.examples.android/.MainActivity
```

The report uses the Android library's `Context.appStorageSnapshot()` and
`storageReport()`. The library itself composes the reusable text and measurement
modules; the example depends only on the Android library.
