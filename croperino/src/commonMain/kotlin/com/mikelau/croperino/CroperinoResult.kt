package com.mikelau.croperino

import androidx.compose.ui.graphics.ImageBitmap

/** The cropped picture, ready to display ([imageBitmap]) or upload / save ([bytes]). */
public class CroppedImage(
    /** Cropped image, ready for `Image(bitmap = ...)`. */
    public val imageBitmap: ImageBitmap,
    /** [imageBitmap] encoded as [format]. */
    public val bytes: ByteArray,
    public val format: ImageFormat,
) {
    public val width: Int get() = imageBitmap.width
    public val height: Int get() = imageBitmap.height

    /** File extension matching [format], without the dot. */
    public val fileExtension: String get() = if (format == ImageFormat.Png) "png" else "jpg"

    /** MIME type matching [format]. */
    public val mimeType: String get() = if (format == ImageFormat.Png) "image/png" else "image/jpeg"
}

/** Outcome of [CroperinoLauncher.launch]. */
public sealed interface CroperinoResult {
    public data class Success(val image: CroppedImage) : CroperinoResult

    /** The user backed out of the chooser, the camera / gallery, or the crop screen. */
    public data object Cancelled : CroperinoResult

    public data class Failure(val error: CroperinoError) : CroperinoResult
}

/** Why a crop session could not complete. */
public sealed class CroperinoError(public val message: String, public val cause: Throwable? = null) {

    /** The camera permission was denied. [permanently] means the system will no longer prompt. */
    public class CameraPermissionDenied(public val permanently: Boolean) :
        CroperinoError(if (permanently) "Camera permission permanently denied" else "Camera permission denied")

    /** The device has no camera (e.g. the iOS simulator) or no app can take a picture. */
    public class CameraUnavailable : CroperinoError("No camera is available on this device")

    /**
     * iOS only: `NSCameraUsageDescription` is missing from the app's Info.plist. iOS would kill the
     * app when accessing the camera, so Croperino refuses instead. Add the key to fix it.
     */
    public class MissingCameraUsageDescription :
        CroperinoError("Add NSCameraUsageDescription to your app's Info.plist to use the camera")

    /** The picked file could not be read or decoded as an image. */
    public class DecodeFailed(cause: Throwable? = null) :
        CroperinoError("The selected image could not be loaded", cause)

    /** Cropping or encoding failed (usually out of memory). */
    public class CropFailed(cause: Throwable? = null) : CroperinoError("The image could not be cropped", cause)

    override fun toString(): String = "${this::class.simpleName}: $message"
}

/** Outcome of [ImagePickerLauncher.launch] (picking only, no cropping). */
public sealed interface PickResult {
    public data class Success(val image: ImageBitmap) : PickResult
    public data object Cancelled : PickResult
    public data class Failure(val error: CroperinoError) : PickResult
}
