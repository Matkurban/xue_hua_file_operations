## 1.7.1

* format Kotlin code and update Mockito version

## 1.7.0

* **6-platform stability & bugfix release with modular native architecture refactoring** (100% compatible with existing public Dart APIs, `ErrorCode` wire protocol, and native plugin entry points).
* **Native architecture refactoring (strict one-named-type-per-file):** decompose monolithic plugin, picker, preview, and camera sources into layered platform directories (`models/`, `handlers/`, `camera/`, `gallery/`, `picker/{model,repository,adapter,ui}/`, `dialogs/`, `system/`, `utils/`) across Android (34 `.kt` files), iOS (22 `.swift` files), macOS (8 `.swift` files), Windows (29 `.h`/`.cpp` files), and Linux (25 `.h`/`.cc` files), with synchronized `CMakeLists.txt` and Swift Package Manager (`Package.swift`) manifests.
* **Dart & Web:**
  * Reject `NaN` / `Infinity` in `MediaPickerOptions` (`sheetCornerRadius`, `gridSpacing`) and `capturePhoto` (`maxWidth`, `maxHeight`) with `ErrorCode.invalidArgs`; fix `mediaResizeNeeded` so valid width/height limits are never masked by out-of-range quality values.
  * Validate `fileName` in `saveFile` and `saveToGallery` to reject empty strings, `.` / `..`, and path separators (`/` / `\`).
  * Round positive sub-second and sub-millisecond `captureVideo` `maxDuration` values up to at least 1 second (microsecond-accurate ceiling) and omit `maxDurationSeconds` when `Duration.zero`.
  * Hide temporary Web `<input type="file">` elements, guard `change`/`cancel` settlement, filter blank MIME/extension entries in `_acceptFor`, and initialize `TestWidgetsFlutterBinding` in Chrome web tests to avoid discarded `flutter/lifecycle` channel messages.
* **Android:**
  * Fix `HeroViewHolder` recycling so `CameraPreviewTileView` restarts live Camera2 preview idempotently and thread-safely under `stateLock`; release `CameraDevice`, `Surface`, and `HandlerThread` in `onConfigureFailed`.
  * Replace deprecated `ExifInterface.TAG_ISO_SPEED_RATINGS` with `ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY` and honor EXIF 90°/270° rotation when applying `maxWidth` / `maxHeight` constraints.
  * Harden filename/album sanitization in `GallerySaver`, lowercase extension MIME lookups, and migrate `android/build.gradle.kts` and `example/android/gradle.properties` to AGP 9 built-in Kotlin and the new DSL (`java.directories.add`, `kotlin-test-junit5`) with zero Gradle/Kotlin deprecation warnings.
* **iOS:**
  * Override `viewSafeAreaInsetsDidChange()` and refresh `collectionView.contentInset` on layout updates in `CustomMediaPickerViewController` so `.limited` banners and bottom insets adapt immediately on notched/Dynamic Island devices.
  * Add finite-number guards for sheet corner radius, harden filename sanitization and temp file handling in `saveFile`, and modularize PhotoKit, camera capture, and custom picker components.
* **macOS:**
  * Fix App Sandbox `EPERM` failures in `saveFile` (when copying from `sourcePath`) by staging into `FileManager.url(for: .itemReplacementDirectory, in: .userDomainMask, appropriateFor: url, create: true)` before calling `replaceItemAt`, and link `Photos` explicitly in `Package.swift`.
* **Windows:**
  * Mark `EngineCallback` `final` to eliminate Clang `-Wdelete-non-abstract-non-virtual-dtor` errors, include `<wincodec.h>` in `capture_session.cpp`, and fix potential infinite loops in `UniqueDestPath` when `std::filesystem::exists` returns a non-zero `error_code`.
* **Linux:**
  * Enable `cxx_std_17` on `${PLUGIN_NAME}` and `${TEST_RUNNER}` in `linux/CMakeLists.txt` for `<optional>` compatibility alongside `-Wall -Werror`.

## 1.6.0

* **Customizable native mobile media picker.** Add `MediaPickerMode` (`system` / `custom`), `MediaPickerOptions`, `MediaPickerTheme`, and `MediaPickerStrings`, accepted as an optional `mediaPickerOptions` parameter on `pickFile` and `pickFiles`.
* **Android:** implement a customizable native sheet-style media picker (`MediaStore` + LRU thumbnail cache, API 24–37 media read permissions including Android 14+ `READ_MEDIA_VISUAL_USER_SELECTED` partial-access management and resume permission re-checks, edge-to-edge transparent system bars, fluid slide/expand animations, floating top pill bar with album dropdown and "Open in other app..." fallback, configurable 1x2 live Camera2 preview tile, right-edge fast scroller with floating month-year date bubble, full-screen image/video preview, and native Android Vector Drawable icons).
* **iOS:** implement a customizable native UIKit media picker (`PhotoKit` + `PHCachingImageManager`, iOS 14+ `.limited` library management, iCloud asset export, spring slide-up/down and expand animations, `UICollectionViewCompositionalLayout` with configurable 1x2 `AVCaptureSession` live camera tile, album dropdown, "Open in other app..." fallback to `PHPickerViewController`, right-edge fast scroller with date bubble, full-screen image/video preview, and native SF Symbols icons).
* **Desktop & Web:** automatically fall back to each platform's standard file dialog when `MediaPickerMode.custom` is passed so cross-platform Flutter code needs no platform branching.
* **Example:** redesign and modularize `example/lib/` into standard Flutter directories (`controllers/`, `pages/`, `widgets/`, `theme/`) using `ChangeNotifier` + `ListenableBuilder` (zero `setState`) and add custom picker mode/theme/toggle controls plus Android media permissions in the example manifest.

## 1.5.5

* iOS: raise plugin minimum to **14.0** and drop deprecated `UIDocumentPicker` / MobileCoreServices iOS 13 fallbacks so Xcode builds with zero deprecation warnings.
* iOS: `openFile` reports `not_found` for missing local files (aligned with Android/macOS).
* Example: expand `integration_test` coverage and add `test_driver/integration_test.dart` for `flutter drive`.

## 1.5.4

* Android: stream-overwrite in saveFile dialog hook so writing to a pre-created `/data/local/tmp/...` shell_data_file works under SELinux (File.copyTo(overwrite=true) deletes first and fails).
* Example `android_camera_helper`: match review Done as 「完成」/Done; wait for enabled shutter; preview-center AF tap; one shutter retry for LIMITED/Converged path; also read `mFocusedApp` when API36 leaves `mCurrentFocus=null` so Camera2 UI is detected. Emulator Camera2 VirtualScene back-cam hang documented (use Emulated; issuetracker 209835361).

## 1.5.3

* macOS: add the same automated dialog test hooks as Linux/Windows (`XUE_HUA_TEST_PICK_FILE` / `PICK_FILES` / `PICK_DIR` / `SAVE_FILE` / `OPEN_FILE=skip`, literal `CANCEL`) so `flutter_driver` can cover pick / save / open without native choosers. Multi-file paths are colon-separated (like Linux).
* Example: Debug App Sandbox temporary exceptions for `/tmp` and `/var/folders` so dialog hooks can read driver fixtures; skip the Photos Settings dialog under automation envs so later taps are not blocked; `flutter_driver` dismisses the dialog when it still appears and accepts `permission_denied` for `saveToGallery` when Photos TCC is denied for the launch parent.
* iOS / macOS: short-circuit `requestGalleryPermission` / gallery save when PhotoKit status is already determined — calling `PHPhotoLibrary.requestAuthorization` again could hang on some iOS Simulator / TCC automation setups.
* Docs: document macOS dialog hooks in English and Chinese READMEs; mention macOS colon-separated multi-file paths in the example driver header.

## 1.5.2

* Windows: add the same automated dialog test hooks as Linux (`XUE_HUA_TEST_PICK_FILE` / `PICK_FILES` / `PICK_DIR` / `SAVE_FILE` / `OPEN_FILE=skip`, literal `CANCEL`) so `flutter_driver` can cover pick / save / open without native choosers. Multi-file paths are semicolon-separated on Windows.
* Docs: document Windows dialog hooks in English and Chinese READMEs; mention Windows in the example `flutter_driver` header.

## 1.5.1

* Linux: add automated dialog test hooks for `pickFile` / `pickFiles` / `pickDirectory` / `saveFile` / `openFile` (`XUE_HUA_TEST_PICK_*`, `XUE_HUA_TEST_SAVE_FILE`, `XUE_HUA_TEST_OPEN_FILE=skip`, literal `CANCEL`) so `flutter_driver` can cover non-camera APIs without interacting with GTK choosers.
* Example: give every demo action a `ValueKey`, expand `flutter_driver` coverage (gallery permission, pick / save / open, camera, save-to-gallery), and add cancel / tooManyFiles / unsupported edge-case drivers.

## 1.5.0

* **Camera capture.** Add `capturePhoto` (take a photo) and `captureVideo` (record a video) with `preferredCamera` (`CameraFacing.rear` / `front`), photo `maxWidth` / `maxHeight` / `imageQuality`, video `maxDuration` and `withData`. Both return a `PlatformFile?` (`null` on cancel).
* Add `retrieveLostCapture` + `LostCaptureResult` to recover a capture when Android destroys the host Activity while the camera app is open (other platforms return an empty result).
* Android: camera intents through `FileProvider`, runtime `CAMERA` permission when the host manifest declares it (`ErrorCode.permissionDenied` on refusal, `ErrorCode.unsupported` without a camera app), EXIF-preserving resize / recompress. Add the `androidx.exifinterface` dependency and camera `<queries>`.
* iOS: `UIImagePickerController` camera with permission check, front / rear selection and video duration limit; requires `NSCameraUsageDescription` (and `NSMicrophoneUsageDescription` for video).
* Web: uses the HTML `capture` attribute (mobile browsers) and resizes photos on a canvas; desktop browsers fall back to the file chooser.
* macOS: AVFoundation capture with a native preview sheet, built-in / external camera selection, camera + microphone authorization (`ErrorCode.permissionDenied`), photo resize / quality and video duration limit. Requires the `com.apple.security.device.camera` / `device.audio-input` entitlements and `NSCameraUsageDescription` / `NSMicrophoneUsageDescription`.
* Windows: Media Foundation capture engine with a native preview window, JPEG photos (WIC resize / quality) and H.264/AAC MP4 videos; `E_ACCESSDENIED` maps to `ErrorCode.permissionDenied`, no camera to `ErrorCode.unsupported`. Verified on Windows 11 with a USB webcam; `XUE_HUA_CAMERA_TEST_AUTO=1` auto-presses the shutter for UI tests.
* Linux: GStreamer + GTK preview dialog (JPEG photos, MP4/H.264 or WebM videos). GStreamer is detected through pkg-config at build time; without it the capture methods throw `ErrorCode.unsupported`. `XUE_HUA_CAMERA_TEST_SOURCE` / `XUE_HUA_CAMERA_TEST_AUTO` environment variables allow camera-less testing.
* Add `NOTICE` with the attribution for code adapted from the Flutter `image_picker` packages (BSD-3-Clause).

## 1.4.0

- update `com.android.tools.build:gradle` to `9.1.0` version
- this version build need `compileSdk` = `37`
- update example android project version

## 1.3.3

* Ship Package Skills under `skills/` for AI agents (`dart run skills@ get`).
* Fix English and Chinese README: replace `^lasted` with `^1.3.3`, add a Package skills section, and translate the iOS minimum-version note in the English README.

## 1.3.2 

- update android package version

## 1.3.1

- The Gradle tool version has been downgraded to 8.13.2.

## 1.3.0

* **iOS: fix picking photos/videos.** `FileType.image` / `video` (without custom extension / MIME filters) now opens `PHPickerViewController` (iOS 14+) instead of the Files document picker, which cannot browse the photo library. iOS 13 falls back to the document picker.
* **Android: use the system Photo Picker** (`PickVisualMedia` / `PickMultipleVisualMedia`) for `FileType.image` / `video` instead of the SAF document UI.
* Add `FileType.media` (images + videos) mapped to the photo picker on iOS / Android, `image/*,video/*` on Web, and combined image/video filters on desktop.
* Android: fail in-flight operations with `cancelled` when the Activity detaches so Dart Futures no longer hang; report `size` as 64-bit; merge `allowedMimeTypes` with extension-derived MIME types (matching iOS); move pick/save file I/O off the main thread.
* iOS: move picked-file copying and `withData` reads off the main thread; `openFile` opens local files directly via the document interaction controller (skipping a doomed `UIApplication.open` round trip); balance security-scoped access in delegate callbacks.
* macOS: security-scoped access around picked-file reads and `saveFile` source copies (sandbox); `saveFile` reports `not_found` for missing sources; file reads run off the main thread.
* Windows: fix `IFileDialog::SetFileTypes` dangling-pointer filter (undefined behavior); implement `type` / `allowedMimeTypes` filtering; report `size` as 64-bit (no >2GB overflow); normalize `file:///` identifiers to forward slashes; validate save-file writes; `saveFile` reports `not_found` for missing sources.
* Linux: validate stream states in `saveFile` / `withData` reads and report `not_found` / `io_error` instead of silently succeeding; add `media` filter; hide the "All files" bypass when a specific type filter is requested.
* Update iOS / macOS podspec metadata to match the package version.

## 1.2.1

* Require Flutter 3.44+ (Dart 3.12+) to match Swift Package Manager plugin support with `FlutterFramework`.
* iOS: declare the plugin minimum as 13.0 (Flutter's default) so host apps no longer need to raise `IPHONEOS_DEPLOYMENT_TARGET` to 14.0. `UTType` document pickers and PhotoKit access levels still run on iOS 14+ with iOS 13 fallbacks.

## 1.2.0

* iOS / macOS: always call `PHPhotoLibrary.requestAuthorization` so TCC can record this app (do not skip when `authorizationStatus` is already `.denied`).
* macOS gallery permission always uses PhotoKit `readWrite` (`forAlbum` is ignored). System Settings → Photos only lists read/write clients.
* Copy gallery media into the app temp directory before PhotoKit import (security-scoped read on macOS).
* Add `openAppSettings()` to open the app or Photos privacy settings after `permanentlyDenied` / `restricted`.
* Document that `flutter run -d macos` from Cursor/VS Code can silently deny Photos (TCC responsible process).

## 1.1.1

* Web: `saveToGallery` triggers a browser download instead of throwing `unsupported`.
* Web: `galleryPermissionStatus` / `requestGalleryPermission` return `granted`.

## 1.1.0

* Add `saveToGallery` to save images and videos to the system gallery (Android, iOS, macOS, Windows, Linux).
* Add `galleryPermissionStatus` / `requestGalleryPermission` returning `GalleryPermissionStatus` (`denied`, `granted`, `restricted`, `limited`, `permanentlyDenied`).
* Android: API 24–28 writes the public Pictures/Movies folders and scans with `MediaScannerConnection`; API 29+ uses MediaStore `RELATIVE_PATH` / `IS_PENDING` without storage permissions.
* iOS / macOS: PhotoKit (`PHAccessLevel.addOnly`, or `readWrite` when `albumName` is set). macOS permission requests always use `readWrite`.
* Windows / Linux: write to the user Pictures or Videos folder with unique filenames. Gallery permission APIs return `granted`.
* Web: `saveToGallery` and gallery permission APIs throw `ErrorCode.unsupported`.

## 1.0.2

* Fix Android `FileUriExposedException` when opening files via `openFile` (`exposed beyond app through ClipData.Item.getUri()`).
* Stop falling back to `file://` URIs when `FileProvider.getUriForFile` fails; surface the real error instead.
* Normalize `file://` identifiers to local `File` paths and share them through `FileProvider` `content://` URIs.
* Set `ClipData` on the view chooser Intent and grant read-only URI permission for more reliable cross-app opens.
* Register a dedicated `XueHuaFileOperationsFileProvider` subclass instead of `androidx.core.content.FileProvider`, avoiding manifest collisions with the host app or other plugins that previously caused `Couldn't find meta-data for provider with authority`.

## 1.0.1

* Fix `openFile` failure on Android 11+ (API Level 30/31+) by adding `<queries>` declarations for `ACTION_VIEW` in plugin `AndroidManifest.xml`.
* Optimize Android `openFile` logic to prioritize local `FileProvider` URIs for picked files.
* Improve MIME type inference from file extensions when ContentResolver returns null or generic MIME types.
* Add `Intent.createChooser` and fallback mechanism for opening files across all Android versions.

## 1.0.0

* Initial stable release.
* Singleton API via `XueHuaFileOperations.instance`.
* File operations: `pickFile`, `pickFiles`, `pickDirectory`, `saveFile`, `openFile`.
* Models: `PlatformFile`, `DirectoryResult`, `SaveFileResult`, `FileType`.
* Typed errors: `FileOperationsException` with unified `ErrorCode` values.
* Supported platforms: Android, iOS, macOS, Windows, Linux, and Web.
