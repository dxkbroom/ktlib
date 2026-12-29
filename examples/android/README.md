# Android Compose example

A small Jetpack Compose Material 3 app consuming the Android AAR via a project
dependency. It displays a storage-volume report and refreshes it on demand.
No storage permission is requested, and filesystem IO stays off the UI thread.

```sh
./gradlew :examples:android:assembleDebug
adb install -r examples/android/build/outputs/apk/debug/android-debug.apk
adb shell am start -n io.github.dxkbroom.examples.android/.MainActivity
```

The Compose compiler plugin matches Kotlin 2.5.0 and the Compose BOM is
2026.06.01 (compatible with compile SDK 36). Newer Compose 1.12+ needs SDK 37,
and the December 2026 BOM's UI 1.13.1 additionally needs API 37.1. The example
keeps compile SDK 36 to match the rest of the project.

The Android library itself has no Compose dependency. The example consumes
`Context.appStorageSnapshot()` and `storageReport()` from that library and
remains a normal Android application module.
