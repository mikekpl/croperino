package com.mikelau.croperino

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

/**
 * Interactive crop area.
 *
 * - Drag a corner or edge handle to resize (respecting the aspect ratio).
 * - Drag inside the crop area to move it.
 * - Pinch with two fingers to zoom and pan the image; drag outside the crop area to pan.
 *
 * @param contentPadding space kept around the fitted image so handles stay grabbable.
 */
@Composable
public fun ImageCropper(
    state: CropState,
    modifier: Modifier = Modifier,
    colors: CroperinoColors = CroperinoDefaults.colors(),
    showGrid: Boolean = state.options.showGrid,
    contentPadding: Dp = 24.dp,
    contentDescription: String? = null,
) {
    val gridAlpha by animateFloatAsState(if (state.isInteracting) 1f else 0.6f)
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)
            .pointerInput(state) {
                val padding = contentPadding.toPx()
                val touchRadius = 24.dp.toPx()
                val minCropScreen = 56.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val viewport = Size(size.width.toFloat(), size.height.toFloat())
                    val startTransform = state.viewTransform(viewport, padding)
                    val handle = CropMath.hitTest(startTransform.toScreen(state.cropRect), down.position, touchRadius)
                    val startRect = state.cropRect
                    var resizing = handle != null
                    var drag = Offset.Zero
                    state.isInteracting = true
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2) {
                            // Second finger: switch to zoom / pan for the rest of the gesture.
                            resizing = false
                            val t = state.viewTransform(viewport, padding)
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            val newZoom = (state.zoom * zoomChange).coerceIn(1f, state.options.maxZoom)
                            val newScale = t.fitScale * newZoom
                            val newOffset = centroid - (centroid - t.offset) * (newScale / t.scale) + panChange
                            state.zoom = newZoom
                            state.pan = newOffset - centeredOffset(viewport, state.orientedSize, newScale)
                            normalizePan(state, viewport, padding)
                        } else {
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                            val delta = change.positionChange()
                            if (resizing && handle != null) {
                                drag += delta
                                val t = state.viewTransform(viewport, padding)
                                state.cropRect = CropMath.resize(
                                    start = startRect,
                                    handle = handle,
                                    drag = drag / t.scale,
                                    ratio = state.aspectRatio.ratio,
                                    bounds = state.bounds,
                                    minSize = minCropScreen / t.scale,
                                )
                            } else if (!resizing && delta != Offset.Zero) {
                                state.pan += delta
                                normalizePan(state, viewport, padding)
                            }
                        }
                        event.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
                    } while (event.changes.any { it.pressed })
                    state.isInteracting = false
                }
            },
    ) {
        val padding = contentPadding.toPx()
        val t = state.viewTransform(size, padding)
        drawImage(state, t)

        val crop = t.toScreen(state.cropRect)
        val round = state.options.shape != CropShape.Rectangle
        val cropPath = Path().apply { if (round) addOval(crop) else addRect(crop) }

        // Scrim outside the crop area.
        val outside = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addPath(cropPath)
        }
        drawPath(outside, colors.overlay)

        if (showGrid) {
            clipPath(cropPath, ClipOp.Intersect) { drawGrid(crop, colors.grid.copy(alpha = colors.grid.alpha * gridAlpha)) }
        }
        val stroke = 1.dp.toPx()
        if (round) {
            drawOval(colors.cropBorder, crop.topLeft, crop.size, style = Stroke(stroke))
            drawRect(colors.cropBorder.copy(alpha = colors.cropBorder.alpha * 0.35f), crop.topLeft, crop.size, style = Stroke(stroke))
        } else {
            drawRect(colors.cropBorder, crop.topLeft, crop.size, style = Stroke(stroke))
        }
        drawHandles(crop, colors)
    }
}

private fun DrawScope.drawImage(state: CropState, t: ViewTransform) {
    val image = state.image
    drawIntoCanvas { canvas ->
        canvas.save()
        canvas.translate(t.offset.x, t.offset.y)
        canvas.scale(t.scale, t.scale)
        canvas.applyOrientation(image.width.toFloat(), image.height.toFloat(), state.quarterTurns, state.isFlipped)
        canvas.drawImage(image, Offset.Zero, Paint().apply { filterQuality = FilterQuality.Medium })
        canvas.restore()
    }
}

private fun DrawScope.drawGrid(rect: Rect, color: androidx.compose.ui.graphics.Color) {
    val w = 1.dp.toPx() * 0.75f
    for (i in 1..2) {
        val x = rect.left + rect.width * i / 3f
        val y = rect.top + rect.height * i / 3f
        drawLine(color, Offset(x, rect.top), Offset(x, rect.bottom), w)
        drawLine(color, Offset(rect.left, y), Offset(rect.right, y), w)
    }
}

private fun DrawScope.drawHandles(rect: Rect, colors: CroperinoColors) {
    val thickness = 3.dp.toPx()
    val length = min(20.dp.toPx(), min(rect.width, rect.height) / 3f)
    val radius = CornerRadius(thickness / 2f)
    val half = thickness / 2f
    // L-shaped corners drawn just outside the border.
    val l = rect.left - half
    val r = rect.right + half
    val tp = rect.top - half
    val b = rect.bottom + half
    fun bar(x: Float, y: Float, w: Float, h: Float) =
        drawRoundRect(colors.handle, Offset(x, y), Size(w, h), radius)
    bar(l - half, tp - half, length, thickness); bar(l - half, tp - half, thickness, length)
    bar(r + half - length, tp - half, length, thickness); bar(r - half, tp - half, thickness, length)
    bar(l - half, b - half, length, thickness); bar(l - half, b + half - length, thickness, length)
    bar(r + half - length, b - half, length, thickness); bar(r - half, b + half - length, thickness, length)
    // Edge midpoints, only when there is room for them.
    if (rect.width > length * 3) {
        bar(rect.center.x - length / 2f, tp - half, length, thickness)
        bar(rect.center.x - length / 2f, b - half, length, thickness)
    }
    if (rect.height > length * 3) {
        bar(l - half, rect.center.y - length / 2f, thickness, length)
        bar(r - half, rect.center.y - length / 2f, thickness, length)
    }
}

private fun centeredOffset(viewport: Size, image: Size, scale: Float): Offset =
    Offset((viewport.width - image.width * scale) / 2f, (viewport.height - image.height * scale) / 2f)

/** Stores the clamped pan so further drags don't accumulate beyond the image edges. */
private fun normalizePan(state: CropState, viewport: Size, padding: Float) {
    val t = state.viewTransform(viewport, padding)
    state.pan = t.offset - centeredOffset(viewport, state.orientedSize, t.scale)
}
