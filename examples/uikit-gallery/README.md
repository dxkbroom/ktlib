# UIKit Gallery

A Compose Multiplatform app demonstrating the reusable UIKit design system.
The gallery depends on `:modules:uikit` instead of shipping its own copy of
the components, themes or animation system.

## Try the gallery

From the repository root, with the Mise toolchain installed:

```sh
./gradlew :examples:uikit-gallery:run
./gradlew :examples:uikit-gallery:wasmJsBrowserDevelopmentRun
./gradlew :examples:uikit-gallery:androidApp:assemblePreview
```

The Android build requires SDK 37.1 and creates an optimized, installable preview APK under
`examples/uikit-gallery/androidApp/build/outputs/apk/preview/`. Install with `adb install -r` on Android 9 or newer.
The preview is test-signed and uses a separate application ID ending in `.preview`, so it cannot block a later
permanently signed release. A development build is available via `assembleDebug` and uses `.debug`.
Relevant pull-request checks also upload the preview APK as an artifact.

Use `:examples:uikit-gallery:createDistributable` for a self-contained desktop
application. On Linux, `:examples:uikit-gallery:installLinuxDesktop` installs
the desktop launcher and application for the current user.

The production web distribution is built by
`:examples:uikit-gallery:wasmJsBrowserDistribution`. Serve the output over HTTP
on localhost or HTTPS; the browser clipboard API requires a secure context.

See [iOS launcher](iosApp/README.md) for building on macOS with Xcode.

## Interactive examples

- Copy the actual Kotlin snippet. UIKit acknowledges successful clipboard
  completion and handles rejected operations.
- Toggle the bookmark, keep it selected and resize across the adaptive
  toolbar and overflow.
- Run the simulated asynchronous download or failure in the Actions example.
  The demo deliberately does not save or fetch a file.
- Collapse the desktop sidebar or open the mobile right drawer.
- Change theme family, flavor or color mode to see the native iris reveal.
  Enable or disable the reveal in the Motion controls.

The gallery stores its screen, theme selection, motion preference and bookmark
in Compose saveable state; it does not introduce its own settings database or
routing framework. Theme resource loading has a neutral loading and retry state.
