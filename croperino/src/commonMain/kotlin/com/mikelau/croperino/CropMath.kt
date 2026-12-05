package com.mikelau.croperino

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Part of the crop rectangle a pointer grabbed. */
internal enum class CropHandle(val left: Boolean, val top: Boolean, val right: Boolean, val bottom: Boolean) {
    TopLeft(true, true, false, false),
    Top(false, true, false, false),
    TopRight(false, true, true, false),
    Right(false, false, true, false),
    BottomRight(false, false, true, true),
    Bottom(false, false, false, true),
    BottomLeft(true, false, false, true),
    Left(true, false, false, false),
    Move(false, false, false, false);

    val isCorner: Boolean get() = (left || right) && (top || bottom)
}

/**
 * Pure geometry used by the cropper. All rectangles are in image pixel coordinates of the
 * *oriented* image (after rotation / flip), with `bounds = Rect(0, 0, width, height)`.
 */
internal object CropMath {

    /** Largest rect with [ratio] (or the whole image when free) centred in [bounds], scaled by [fill]. */
    fun initialRect(bounds: Rect, ratio: Float?, fill: Float = 1f): Rect {
        var w = bounds.width
        var h = bounds.height
        if (ratio != null) {
            if (w / h > ratio) w = h * ratio else h = w / ratio
        }
        w *= fill
        h *= fill
        val c = bounds.center
        return Rect(c.x - w / 2f, c.y - h / 2f, c.x + w / 2f, c.y + h / 2f)
    }

    /**
     * Fits [rect] to [ratio], keeping its centre and as much of its area as possible,
     * then shifts it back inside [bounds].
     */
    fun applyRatio(rect: Rect, ratio: Float?, bounds: Rect, minSize: Float): Rect {
        if (ratio == null) return clampInside(rect, bounds)
        val area = max(rect.width * rect.height, minSize * minSize)
        var w = kotlin.math.sqrt(area * ratio)
        var h = w / ratio
        val maxFit = initialRect(bounds, ratio)
        if (w > maxFit.width || h > maxFit.height) {
            w = maxFit.width
            h = maxFit.height
        }
        val c = rect.center
        return clampInside(Rect(c.x - w / 2f, c.y - h / 2f, c.x + w / 2f, c.y + h / 2f), bounds)
    }

    /** Translates [rect] by [delta] without leaving [bounds]. */
    fun move(rect: Rect, delta: Offset, bounds: Rect): Rect = clampInside(rect.translate(delta), bounds)

    /** Shifts [rect] (without resizing, unless larger than bounds) so it lies inside [bounds]. */
    fun clampInside(rect: Rect, bounds: Rect): Rect {
        val w = min(rect.width, bounds.width)
        val h = min(rect.height, bounds.height)
        val left = rect.left.coerceIn(bounds.left, bounds.right - w)
        val top = rect.top.coerceIn(bounds.top, bounds.bottom - h)
        return Rect(left, top, left + w, top + h)
    }

    /**
     * Resizes [start] by dragging [handle] by the cumulative [drag] offset.
     * Always returns a rect inside [bounds] that is at least [minSize] on each side
     * (unless the image itself is smaller) and respects [ratio] when non-null.
     */
    fun resize(start: Rect, handle: CropHandle, drag: Offset, ratio: Float?, bounds: Rect, minSize: Float): Rect {
        if (handle == CropHandle.Move) return move(start, drag, bounds)
        val minW = min(minSize, bounds.width)
        val minH = min(minSize, bounds.height)
        return if (ratio == null) resizeFree(start, handle, drag, bounds, minW, minH)
        else resizeLocked(start, handle, drag, ratio, bounds, minW, minH)
    }

    private fun resizeFree(r: Rect, h: CropHandle, d: Offset, b: Rect, minW: Float, minH: Float): Rect {
        var left = r.left
        var top = r.top
        var right = r.right
        var bottom = r.bottom
        if (h.left) left = (left + d.x).coerceIn(b.left, right - minW)
        if (h.right) right = (right + d.x).coerceIn(left + minW, b.right)
        if (h.top) top = (top + d.y).coerceIn(b.top, bottom - minH)
        if (h.bottom) bottom = (bottom + d.y).coerceIn(top + minH, b.bottom)
        return Rect(left, top, right, bottom)
    }

    private fun resizeLocked(
        r: Rect, h: CropHandle, d: Offset, ratio: Float, b: Rect, minW: Float, minH: Float,
    ): Rect {
        // Smallest width that satisfies both minimums while keeping the ratio.
        val minWidth = max(minW, minH * ratio)
        return if (h.isCorner) {
            // Anchor the opposite corner; the dragged corner follows the pointer.
            val anchorX = if (h.left) r.right else r.left
            val anchorY = if (h.top) r.bottom else r.top
            val cornerX = (if (h.left) r.left else r.right) + d.x
            val cornerY = (if (h.top) r.top else r.bottom) + d.y
            val signX = if (h.left) -1f else 1f
            val signY = if (h.top) -1f else 1f
            // Distance from anchor in the handle's outward direction (may be negative when crossed).
            val wantW = max((cornerX - anchorX) * signX, 0f)
            val wantH = max((cornerY - anchorY) * signY, 0f)
            val maxW = if (h.left) anchorX - b.left else b.right - anchorX
            val maxH = if (h.top) anchorY - b.top else b.bottom - anchorY
            val limit = min(maxW, maxH * ratio)
            val w = max(wantW, wantH * ratio).coerceIn(min(minWidth, limit), limit)
            val hh = w / ratio
            val left = if (h.left) anchorX - w else anchorX
            val top = if (h.top) anchorY - hh else anchorY
            Rect(left, top, left + w, top + hh)
        } else if (h.left || h.right) {
            // Horizontal edge: grow around the vertical centre line.
            val anchorX = if (h.left) r.right else r.left
            val edgeX = (if (h.left) r.left else r.right) + d.x
            val wantW = max(if (h.left) anchorX - edgeX else edgeX - anchorX, 0f)
            val cy = r.center.y
            val maxW = min(if (h.left) anchorX - b.left else b.right - anchorX, 2f * min(cy - b.top, b.bottom - cy) * ratio)
            val w = wantW.coerceIn(min(minWidth, maxW), maxW)
            val hh = w / ratio
            val left = if (h.left) anchorX - w else anchorX
            Rect(left, cy - hh / 2f, left + w, cy + hh / 2f)
        } else {
            // Vertical edge: grow around the horizontal centre line.
            val anchorY = if (h.top) r.bottom else r.top
            val edgeY = (if (h.top) r.top else r.bottom) + d.y
            val wantH = max(if (h.top) anchorY - edgeY else edgeY - anchorY, 0f)
            val cx = r.center.x
            val maxH = min(if (h.top) anchorY - b.top else b.bottom - anchorY, 2f * min(cx - b.left, b.right - cx) / ratio)
            val hh = wantH.coerceIn(min(minWidth / ratio, maxH), maxH)
            val w = hh * ratio
            val top = if (h.top) anchorY - hh else anchorY
            Rect(cx - w / 2f, top, cx + w / 2f, top + hh)
        }
    }

    /**
     * Finds the handle of [rect] (already in screen space) under [point].
     * Corners win over edges; returns [CropHandle.Move] inside, `null` outside.
     */
    fun hitTest(rect: Rect, point: Offset, touchRadius: Float): CropHandle? {
        val nearL = abs(point.x - rect.left) <= touchRadius
        val nearR = abs(point.x - rect.right) <= touchRadius
        val nearT = abs(point.y - rect.top) <= touchRadius
        val nearB = abs(point.y - rect.bottom) <= touchRadius
        // For tiny rects, prefer the closer side so both handles stay reachable.
        val preferL = nearL && (!nearR || abs(point.x - rect.left) < abs(point.x - rect.right))
        val preferT = nearT && (!nearB || abs(point.y - rect.top) < abs(point.y - rect.bottom))
        val inX = point.x in (rect.left - touchRadius)..(rect.right + touchRadius)
        val inY = point.y in (rect.top - touchRadius)..(rect.bottom + touchRadius)
        if (!inX || !inY) return null
        val horizontal = when {
            preferL -> -1
            nearR -> 1
            else -> 0
        }
        val vertical = when {
            preferT -> -1
            nearB -> 1
            else -> 0
        }
        return when {
            horizontal == -1 && vertical == -1 -> CropHandle.TopLeft
            horizontal == 1 && vertical == -1 -> CropHandle.TopRight
            horizontal == 1 && vertical == 1 -> CropHandle.BottomRight
            horizontal == -1 && vertical == 1 -> CropHandle.BottomLeft
            vertical == -1 -> CropHandle.Top
            vertical == 1 -> CropHandle.Bottom
            horizontal == -1 -> CropHandle.Left
            horizontal == 1 -> CropHandle.Right
            rect.contains(point) -> CropHandle.Move
            else -> null
        }
    }

    // ---- Orientation (quarter turns clockwise, then optional horizontal flip) ----

    fun orientedSize(size: Size, quarterTurns: Int): Size =
        if (quarterTurns % 2 == 0) size else Size(size.height, size.width)

    /** Maps [rect] when the oriented image of [size] is rotated 90° clockwise. */
    fun rotateRectClockwise(rect: Rect, size: Size): Rect =
        Rect(size.height - rect.bottom, rect.left, size.height - rect.top, rect.right)

    /** Maps [rect] when the oriented image of [size] is rotated 90° counter-clockwise. */
    fun rotateRectCounterClockwise(rect: Rect, size: Size): Rect =
        Rect(rect.top, size.width - rect.right, rect.bottom, size.width - rect.left)

    /** Maps [rect] when the oriented image of [size] is mirrored horizontally. */
    fun flipRectHorizontally(rect: Rect, size: Size): Rect =
        Rect(size.width - rect.right, rect.top, size.width - rect.left, rect.bottom)

    /** Output size for a crop of [cropSize] limited to [maxOutputSize] on its longest side (0 = no limit). */
    fun outputSize(cropSize: Size, maxOutputSize: Int): Pair<Int, Int> {
        var w = cropSize.width
        var h = cropSize.height
        if (maxOutputSize > 0) {
            val longest = max(w, h)
            if (longest > maxOutputSize) {
                val s = maxOutputSize / longest
                w *= s
                h *= s
            }
        }
        return max(1, kotlin.math.round(w).toInt()) to max(1, kotlin.math.round(h).toInt())
    }
}
