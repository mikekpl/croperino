package com.mikelau.croperino

import androidx.compose.runtime.Immutable

/** Where the image to crop comes from. */
public enum class ImageSource {
    /** The device camera (Android: system camera app, iOS: `UIImagePickerController`). */
    Camera,

    /** The system photo picker (Android: Photo Picker, iOS: `PHPickerViewController`). No permission needed. */
    Gallery,
}

/** Shape of the crop area. Pixels outside [Circle] / [Oval] are transparent in the output. */
public enum class CropShape {
    Rectangle,

    /** Circle crop. Forces a 1:1 aspect ratio. */
    Circle,

    /** Ellipse that fills the crop rectangle. Works with any aspect ratio. */
    Oval,
}

/** Encoding used for [CroppedImage.bytes]. */
public enum class ImageFormat {
    Jpeg,

    /** Lossless and keeps transparency (used automatically for [CropShape.Circle] / [CropShape.Oval]). */
    Png,
}

/**
 * Aspect ratio of the crop area, expressed as `x:y` (e.g. `16:9`).
 * Use [Free] to let the user resize width and height independently.
 */
@Immutable
public data class AspectRatio(
    val x: Int,
    val y: Int,
    val label: String = if (x <= 0 || y <= 0) "Free" else "$x:$y",
) {
    /** `true` for [Free]. */
    val isFree: Boolean get() = x <= 0 || y <= 0

    /** `x / y`, or `null` for [Free]. */
    val ratio: Float? get() = if (isFree) null else x.toFloat() / y.toFloat()

    public companion object {
        public val Free: AspectRatio = AspectRatio(0, 0)
        public val Square: AspectRatio = AspectRatio(1, 1)
        public val Ratio4x3: AspectRatio = AspectRatio(4, 3)
        public val Ratio3x4: AspectRatio = AspectRatio(3, 4)
        public val Ratio16x9: AspectRatio = AspectRatio(16, 9)
        public val Ratio9x16: AspectRatio = AspectRatio(9, 16)

        /** Presets shown in the crop screen by default. */
        public val Defaults: List<AspectRatio> =
            listOf(Free, Square, Ratio4x3, Ratio3x4, Ratio16x9, Ratio9x16)
    }
}

/**
 * Configuration for a crop session.
 *
 * @param aspectRatio initial aspect ratio of the crop area.
 * @param aspectRatioPresets ratios the user can switch between. Pass an empty list (or set
 *   [lockAspectRatio]) to hide the selector.
 * @param lockAspectRatio when `true` the user cannot change [aspectRatio].
 * @param shape crop shape. [CropShape.Circle] implies a locked 1:1 ratio.
 * @param outputFormat encoding of [CroppedImage.bytes]. `null` picks PNG for round shapes and JPEG otherwise.
 * @param jpegQuality JPEG quality, 0–100.
 * @param maxOutputSize longest side of the output in pixels. `0` keeps the full cropped resolution.
 * @param maxDecodeSize longest side the picked image is downsampled to before cropping. Keeps memory
 *   bounded for 50+ MP photos; 4096 keeps detail on all current phone cameras.
 * @param showGrid draw a rule-of-thirds grid inside the crop area.
 * @param allowRotation show the rotate buttons.
 * @param allowFlip show the flip button.
 * @param maxZoom maximum pinch-zoom factor relative to the fitted image.
 * @param handlePermissions when `true`, Croperino requests the camera permission itself and shows
 *   a "open settings" dialog when it has been permanently denied.
 */
@Immutable
public data class CropOptions(
    val aspectRatio: AspectRatio = AspectRatio.Free,
    val aspectRatioPresets: List<AspectRatio> = AspectRatio.Defaults,
    val lockAspectRatio: Boolean = false,
    val shape: CropShape = CropShape.Rectangle,
    val outputFormat: ImageFormat? = null,
    val jpegQuality: Int = 90,
    val maxOutputSize: Int = 0,
    val maxDecodeSize: Int = 4096,
    val showGrid: Boolean = true,
    val allowRotation: Boolean = true,
    val allowFlip: Boolean = true,
    val maxZoom: Float = 6f,
    val handlePermissions: Boolean = true,
) {
    init {
        require(jpegQuality in 0..100) { "jpegQuality must be in 0..100, was $jpegQuality" }
        require(maxOutputSize >= 0) { "maxOutputSize must be >= 0" }
        require(maxDecodeSize >= 256) { "maxDecodeSize must be >= 256" }
        require(maxZoom >= 1f) { "maxZoom must be >= 1" }
    }

    internal val effectiveAspectRatio: AspectRatio
        get() = if (shape == CropShape.Circle) AspectRatio.Square else aspectRatio

    internal val isAspectRatioLocked: Boolean
        get() = lockAspectRatio || shape == CropShape.Circle

    internal val effectiveFormat: ImageFormat
        get() = outputFormat ?: if (shape == CropShape.Rectangle) ImageFormat.Jpeg else ImageFormat.Png
}
