# iOS launcher

The SwiftUI application embeds the shared Compose Multiplatform view controller
exported from Kotlin. Open `iosApp.xcodeproj` in Xcode on macOS, select a simulator,
and run the shared scheme `UIKitGallery`. The first build phase runs
`:examples:uikit-gallery:embedAndSignAppleFrameworkForXcode`; Xcode links the
`Shared` static framework from the shared module's build directory.

From the repository root on macOS (matching JDK and Xcode installed):

```sh
xcodebuild -project examples/uikit-gallery/iosApp/iosApp.xcodeproj \
  -scheme UIKitGallery -configuration Debug \
  -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' \
  CODE_SIGNING_ALLOWED=NO build
```

For a physical device, select your own signing team in Xcode. No signing
identity or certificate is committed. Framework linking and simulator launch
require Xcode and cannot be verified on a Linux host.
