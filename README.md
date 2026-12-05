# Croperino

[![Maven Central](https://img.shields.io/maven-central/v/dev.mikelau/croperino.svg?label=Maven%20Central)](https://central.sonatype.com/artifact/dev.mikelau/croperino)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](https://opensource.org/licenses/MIT)

> A simple image cropper for **Compose Multiplatform** (Android + iOS), with camera / gallery pickers and permission handling built in.

## Features

- 📷 **Camera or gallery**: open either one directly, or show a built-in chooser sheet.
- 🔐 **Permissions handled**: Croperino requests the camera permission at runtime and offers an "Open Settings" shortcut when it has been permanently denied. The gallery needs no permission on either platform.
- ✂️ **Modern cropping**: corner and edge handles, drag to move, pinch to zoom and pan, rule-of-thirds grid.
- 📐 **Aspect ratios**: free, 1:1, 4:3, 3:4, 16:9, 9:16 or your own, optionally locked.
- ⭕ **Shapes**: rectangle, circle (avatar) or oval, with a transparent PNG background.
- 🔄 **Rotate and flip**, plus reset.
- 🧠 **Memory-safe**: large photos are downsampled when decoded, and EXIF / `UIImage` orientation is applied.
- 💾 **Ready to use output**: an `ImageBitmap` to display and encoded JPEG/PNG `bytes` to upload or save.
- 🎨 **Customisable** colors and strings (localisation).
- 🧩 **View-based Android apps** can use the `CroperinoContract` Activity Result API.

|Platform|Gallery|Camera|
|--|--|--|
|Android 7.0+ (API 24)|System Photo Picker (Google Play services backport on Android 10 and older)|System camera app via `ACTION_IMAGE_CAPTURE`|
|iOS|`PHPickerViewController`|`UIImagePickerController`|

## Installation

Croperino is on **Maven Central**:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
```

### Kotlin Multiplatform

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("dev.mikelau:croperino:3.0.0")
        }
    }
}
```

### Android only

```kotlin
dependencies {
    implementation("dev.mikelau:croperino-android:3.0.0")
}
```

### Version catalog

```toml
[versions]
croperino = "3.0.0"

[libraries]
croperino = { group = "dev.mikelau", name = "croperino", version.ref = "croperino" }
```

## Permissions & platform setup

| | Android | iOS |
|--|--|--|
| Gallery | Nothing to do. The Photo Picker needs **no** storage or media permission. | Nothing to do. `PHPicker` needs **no** photo library permission. |
| Camera | Nothing to do. Croperino uses the system camera app, which needs no permission. **If your app declares `android.permission.CAMERA`** (for example for a QR scanner), Android requires a runtime grant, and Croperino requests it for you. | Add `NSCameraUsageDescription` to `Info.plist`, then Croperino requests access for you. |

iOS `Info.plist`:

```xml
<key>NSCameraUsageDescription</key>
<string>Take a photo to crop it.</string>
```

If the key is missing, Croperino returns `CroperinoError.MissingCameraUsageDescription` instead of letting iOS terminate the app. The iOS simulator has no camera, so expect `CroperinoError.CameraUnavailable` there (and the chooser hides the camera option).

The library manifest merges in a private `FileProvider` (authority `${applicationId}.croperino.fileprovider`, so it never conflicts with yours), the Photo Picker backport entry, and a `<queries>` entry for the camera intent. You don't need to add `READ_MEDIA_IMAGES`, `READ_EXTERNAL_STORAGE` or `WRITE_EXTERNAL_STORAGE`, and you shouldn't: Google Play restricts the media permissions.

## Usage

### All-in-one (Compose, Android + iOS)

```kotlin
var avatar by remember { mutableStateOf<ImageBitmap?>(null) }

val croperino = rememberCroperino(
    options = CropOptions(shape = CropShape.Circle, maxOutputSize = 1080),
) { result ->
    when (result) {
        is CroperinoResult.Success -> {
            avatar = result.image.imageBitmap   // display
            upload(result.image.bytes)          // JPEG / PNG bytes
        }
        CroperinoResult.Cancelled -> Unit
        is CroperinoResult.Failure -> println(result.error.message)
    }
}

Button(onClick = { croperino.launchChooser() }) { Text("Change photo") }   // camera or gallery sheet
// or croperino.launch(ImageSource.Camera) / croperino.launch(ImageSource.Gallery)
```

`rememberCroperino` shows the chooser, permission dialog and crop screen itself, so call it unconditionally from your screen. The session survives Android configuration changes.

### CropOptions

| Option | Default | Description |
|--|--|--|
| `aspectRatio` | `AspectRatio.Free` | Initial ratio, e.g. `AspectRatio.Square`, `AspectRatio(3, 2)` |
| `aspectRatioPresets` | Free, 1:1, 4:3, 3:4, 16:9, 9:16 | Chips shown in the crop screen |
| `lockAspectRatio` | `false` | Hide the chips and keep `aspectRatio` |
| `shape` | `Rectangle` | `Circle` (forces 1:1) or `Oval` give a transparent PNG |
| `outputFormat` | `null` (auto) | `ImageFormat.Jpeg` / `ImageFormat.Png` |
| `jpegQuality` | `90` | 0–100 |
| `maxOutputSize` | `0` (no limit) | Longest side of the output in px |
| `maxDecodeSize` | `4096` | Longest side the source is downsampled to |
| `showGrid`, `allowRotation`, `allowFlip` | `true` | Toggle UI features |
| `maxZoom` | `6f` | Pinch zoom limit |
| `handlePermissions` | `true` | Let Croperino request the camera permission |

### Styling and localisation

```kotlin
rememberCroperino(
    colors = CroperinoDefaults.colors(accent = Color(0xFFFFB547), background = Color.Black),
    strings = CroperinoStrings(title = "Recortar", done = "Listo", cancel = "Cancelar"),
) { /* ... */ }
```

### Building blocks

Use these when you want your own flow:

```kotlin
// Embed the cropper anywhere
val state = rememberCropState(imageBitmap, CropOptions(aspectRatio = AspectRatio.Ratio16x9))
ImageCropper(state, Modifier.fillMaxSize())
// state.rotateClockwise(), state.flipHorizontally(), state.updateAspectRatio(...), state.reset()
scope.launch { val cropped: ImageBitmap = state.crop() }

// Or the full screen UI
CroperinoCropScreen(state, onCancel = { }, onDone = { })

// Pick without cropping
val picker = rememberImagePicker { result: PickResult -> }
picker.launch(ImageSource.Gallery)

// Camera permission
val camera = rememberCameraPermissionState()
camera.isCameraAvailable; camera.status
scope.launch { camera.request() }
camera.openAppSettings()
```

### View-based Android apps (no Compose in your UI)

```kotlin
private val crop = registerForActivityResult(CroperinoContract()) { uri: Uri? ->
    uri?.let(imageView::setImageURI)   // null = cancelled / failed
}

crop.launch(CroperinoRequest(source = null /* chooser */, options = CropOptions(aspectRatio = AspectRatio.Square)))
```

The returned `content://` URI points to the app's cache. Copy the file if you need to keep it, because files older than a day are pruned.

## Migrating from 2.x

3.0 is a rewrite, and the package stays `com.mikelau.croperino`.

| 2.x | 3.x |
|--|--|
| JitPack `com.github.mikekpl:croperino` | Maven Central `dev.mikelau:croperino` |
| `CroperinoConfig(...)` + `CroperinoFileUtil.setupDirectory()` | Not needed |
| `Croperino.prepareChooser / prepareCamera / prepareGallery` | `rememberCroperino { }.launchChooser() / launch(ImageSource.Camera / Gallery)`, or `CroperinoContract` |
| `onActivityResult` with `REQUEST_TAKE_PHOTO / REQUEST_PICK_FILE / REQUEST_CROP_PHOTO` | One result callback |
| `runCropImage(file, ctx, scalable, aspectX, aspectY, color, bgColor)` | `CropOptions(aspectRatio = AspectRatio(x, y))` + `CroperinoDefaults.colors(...)` |
| Storage permissions, `requestLegacyExternalStorage`, `MANAGE_EXTERNAL_STORAGE` | Remove them all |
| ProGuard rules | Not needed (consumer rules ship with the AAR) |

## Running the samples

The demo UI lives in the multiplatform `:sample-shared` module:

- **Android**: run the `app` configuration. The sample declares `CAMERA` to show the runtime prompt, and also demos `CroperinoContract`.
- **iOS** (macOS + Xcode): install the [Kotlin Multiplatform plugin](https://plugins.jetbrains.com/plugin/14936-kotlin-multiplatform) in Android Studio, sync Gradle, pick the `iosApp` run configuration and an iOS simulator. You can also open `iosApp/iosApp.xcodeproj` in Xcode. To try the camera, run on a real iPhone after setting your team under *Signing & Capabilities*.

The Xcode project is generated from `iosApp/project.yml` with [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`cd iosApp && xcodegen generate`).

Tests: `./gradlew :croperino:testDebugUnitTest :croperino:iosSimulatorArm64Test`

## License

```
The MIT License (MIT)

Copyright (c) 2016-2026 Mike Lau

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in
all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
THE SOFTWARE.
```
