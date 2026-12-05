package com.mikelau.croperino

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * State of an [ImageCropper]: the source image, its orientation and the crop rectangle.
 *
 * Use [rememberCropState] when embedding [ImageCropper] yourself; [rememberCroperino] manages one for you.
 */
@Stable
public class CropState(
    /** The source image, as decoded (EXIF orientation already applied). */
    public val image: ImageBitmap,
    options: CropOptions = CropOptions(),
) {
    /** Options this state was created with. */
    public val options: CropOptions = options

    /** Current aspect ratio of the crop area. */
    public var aspectRatio: AspectRatio by mutableStateOf(options.effectiveAspectRatio)
        private set

    /** Clockwise quarter turns applied to [image] (0..3). */
    public var quarterTurns: Int by mutableIntStateOf(0)
        private set

    /** Whether the (rotated) image is mirrored horizontally. */
    public var isFlipped: Boolean by mutableStateOf(false)
        private set

    /** Size of the image after rotation, in pixels. */
    public val orientedSize: Size
        get() = CropMath.orientedSize(Size(image.width.toFloat(), image.height.toFloat()), quarterTurns)

    internal val bounds: Rect get() = Rect(Offset.Zero, orientedSize)

    /** Crop rectangle in pixels of the oriented image. */
    public var cropRect: Rect by mutableStateOf(CropMath.initialRect(bounds, aspectRatio.ratio))
        internal set

    /** Pinch-zoom factor relative to the fitted image (UI only, not part of the output). */
    internal var zoom by mutableFloatStateOf(1f)

    /** Pan of the zoomed image in screen pixels (UI only). */
    internal var pan by mutableStateOf(Offset.Zero)

    /** `true` while the user is dragging; used to emphasise the grid. */
    internal var isInteracting by mutableStateOf(false)

    /** `true` when anything differs from the initial state. */
    public val isModified: Boolean
        get() = quarterTurns != 0 || isFlipped || zoom != 1f ||
            aspectRatio != options.effectiveAspectRatio ||
            cropRect != CropMath.initialRect(bounds, aspectRatio.ratio)

    private val defaultMinSize: Float
        get() = min(orientedSize.width, orientedSize.height) * 0.1f

    /** Changes the aspect ratio, keeping the crop centred. Ignored when the ratio is locked. */
    public fun updateAspectRatio(ratio: AspectRatio) {
        if (options.isAspectRatioLocked || ratio == aspectRatio) return
        aspectRatio = ratio
        cropRect = CropMath.applyRatio(cropRect, ratio.ratio, bounds, defaultMinSize)
    }

    public fun rotateClockwise() {
        val size = orientedSize
        val rotated = CropMath.rotateRectClockwise(cropRect, size)
        quarterTurns = (quarterTurns + 1) % 4
        afterOrientationChange(rotated)
    }

    public fun rotateCounterClockwise() {
        val size = orientedSize
        val rotated = CropMath.rotateRectCounterClockwise(cropRect, size)
        quarterTurns = (quarterTurns + 3) % 4
        afterOrientationChange(rotated)
    }

    public fun flipHorizontally() {
        cropRect = CropMath.flipRectHorizontally(cropRect, orientedSize)
        isFlipped = !isFlipped
    }

    /** Restores the initial orientation, ratio, zoom and crop rectangle. */
    public fun reset() {
        quarterTurns = 0
        isFlipped = false
        aspectRatio = options.effectiveAspectRatio
        zoom = 1f
        pan = Offset.Zero
        cropRect = CropMath.initialRect(bounds, aspectRatio.ratio)
    }

    private fun afterOrientationChange(rotatedRect: Rect) {
        zoom = 1f
        pan = Offset.Zero
        // A rotated w:h rect becomes h:w; refit it when the ratio is fixed and not square.
        cropRect = CropMath.applyRatio(rotatedRect, aspectRatio.ratio, bounds, defaultMinSize)
    }

    /**
     * Renders the current crop (rotation, flip, shape and [CropOptions.maxOutputSize] applied).
     * Runs on [Dispatchers.Default].
     */
    public suspend fun crop(): ImageBitmap {
        val snapshot = CropSnapshot(image, cropRect, quarterTurns, isFlipped, options.shape, options.maxOutputSize)
        return withContext(Dispatchers.Default) { snapshot.render() }
    }
}

/** Remembers a [CropState] for [image]; a new image or options create a fresh state. */
@Composable
public fun rememberCropState(image: ImageBitmap, options: CropOptions = CropOptions()): CropState =
    remember(image, options) { CropState(image, options) }

/** Immutable copy of everything needed to render, safe to use off the main thread. */
private class CropSnapshot(
    val image: ImageBitmap,
    val rect: Rect,
    val quarterTurns: Int,
    val flipped: Boolean,
    val shape: CropShape,
    val maxOutputSize: Int,
) {
    fun render(): ImageBitmap {
        val (outW, outH) = CropMath.outputSize(rect.size, maxOutputSize)
        val output = ImageBitmap(outW, outH, ImageBitmapConfig.Argb8888, hasAlpha = shape != CropShape.Rectangle)
        val canvas = Canvas(output)
        canvas.save()
        canvas.scale(outW / rect.width, outH / rect.height)
        canvas.translate(-rect.left, -rect.top)
        canvas.applyOrientation(image.width.toFloat(), image.height.toFloat(), quarterTurns, flipped)
        canvas.drawImage(image, Offset.Zero, Paint().apply { filterQuality = FilterQuality.High })
        canvas.restore()

        if (shape != CropShape.Rectangle) {
            // Clear everything outside the ellipse with an anti-aliased even-odd path.
            val outside = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, outW.toFloat(), outH.toFloat()))
                addOval(Rect(0f, 0f, outW.toFloat(), outH.toFloat()))
            }
            canvas.drawPath(outside, Paint().apply {
                color = Color.Black
                blendMode = BlendMode.Clear
                isAntiAlias = true
            })
        }
        return output
    }
}

/**
 * Maps the original image's coordinate space to the oriented one: rotate [quarterTurns] × 90°
 * clockwise, then mirror horizontally when [flipped]. Transforms apply to subsequent draws.
 */
internal fun Canvas.applyOrientation(width: Float, height: Float, quarterTurns: Int, flipped: Boolean) {
    if (flipped) {
        val orientedWidth = if (quarterTurns % 2 == 0) width else height
        translate(orientedWidth, 0f)
        scale(-1f, 1f)
    }
    when (quarterTurns % 4) {
        1 -> { translate(height, 0f); rotate(90f) }
        2 -> { translate(width, height); rotate(180f) }
        3 -> { translate(0f, width); rotate(270f) }
    }
}

/** Screen mapping of the oriented image: `screen = image * scale + offset`. */
internal data class ViewTransform(val scale: Float, val offset: Offset, val fitScale: Float) {
    fun toScreen(rect: Rect): Rect = Rect(
        rect.left * scale + offset.x, rect.top * scale + offset.y,
        rect.right * scale + offset.x, rect.bottom * scale + offset.y,
    )
}

/** Fits the oriented image into [viewport] (minus [padding]) and applies zoom / pan, clamped. */
internal fun CropState.viewTransform(viewport: Size, padding: Float, zoom: Float = this.zoom, pan: Offset = this.pan): ViewTransform {
    val img = orientedSize
    val availW = max(1f, viewport.width - 2 * padding)
    val availH = max(1f, viewport.height - 2 * padding)
    val fit = min(availW / img.width, availH / img.height)
    val scale = fit * zoom
    fun axis(view: Float, content: Float, panValue: Float): Float {
        val centered = (view - content) / 2f
        return if (content <= view - 2 * padding) centered
        else (centered + panValue).coerceIn(view - padding - content, padding)
    }
    val offset = Offset(
        axis(viewport.width, img.width * scale, pan.x),
        axis(viewport.height, img.height * scale, pan.y),
    )
    return ViewTransform(scale, offset, fit)
}
