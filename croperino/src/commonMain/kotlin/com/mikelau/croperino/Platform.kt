package com.mikelau.croperino

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CoroutineScope

/** Camera permission status. */
public enum class PermissionStatus {
    /** Granted, or not required (Android apps that don't declare `CAMERA` use the camera intent without it). */
    Granted,

    /** Not requested yet. */
    NotDetermined,

    /** Denied, but the system will still show the prompt again. */
    Denied,

    /** Denied and the system won't prompt again (iOS: denied or restricted). Use [CameraPermissionState.openAppSettings]. */
    PermanentlyDenied,
}

/** Camera availability and permission handling, for building your own flows. */
@Stable
public interface CameraPermissionState {
    /** `false` when the device has no camera (e.g. the iOS simulator). */
    public val isCameraAvailable: Boolean

    /** Current status, read live from the system. */
    public val status: PermissionStatus

    /** Shows the system prompt if needed and suspends until the user answers. */
    public suspend fun request(): PermissionStatus

    /** Opens this app's page in the system settings. */
    public fun openAppSettings()
}

/** Remembers a [CameraPermissionState] for the current screen. */
@Composable
public expect fun rememberCameraPermissionState(): CameraPermissionState

/** Launches the camera or the system photo picker. */
@Stable
public fun interface ImagePickerLauncher {
    public fun launch(source: ImageSource)
}

/**
 * Low-level picker without the crop screen. The image is downsampled to [maxDecodeSize]
 * and EXIF / UIImage orientation is applied.
 *
 * The camera permission is **not** requested here; use [rememberCameraPermissionState] first
 * (or [rememberCroperino], which does it for you).
 */
@Composable
public fun rememberImagePicker(maxDecodeSize: Int = 4096, onResult: (PickResult) -> Unit): ImagePickerLauncher =
    rememberPlatformImagePicker(maxDecodeSize, null, onResult)

/** @param scope where decoding runs; defaults to the composition's scope. */
@Composable
internal expect fun rememberPlatformImagePicker(
    maxDecodeSize: Int,
    scope: CoroutineScope?,
    onResult: (PickResult) -> Unit,
): ImagePickerLauncher

/** Encodes [image]; [quality] is only used for JPEG. */
internal expect fun encodeImage(image: ImageBitmap, format: ImageFormat, quality: Int): ByteArray

/** A configuration error that would make camera access crash (iOS Info.plist), or `null`. */
internal expect fun cameraConfigurationError(): CroperinoError?
