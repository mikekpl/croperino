package com.mikelau.croperino

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CropMathTest {
    private val bounds = Rect(0f, 0f, 1000f, 500f)

    private fun assertClose(expected: Float, actual: Float, eps: Float = 0.01f) =
        assertTrue(abs(expected - actual) <= eps, "expected $expected but was $actual")

    private fun Rect.assertInside(b: Rect) = assertTrue(
        left >= b.left - 0.01f && top >= b.top - 0.01f && right <= b.right + 0.01f && bottom <= b.bottom + 0.01f,
        "$this not inside $b",
    )

    @Test
    fun initialRectFillsImageWhenFree() {
        assertEquals(bounds, CropMath.initialRect(bounds, null))
    }

    @Test
    fun initialRectIsLargestCenteredSquare() {
        val r = CropMath.initialRect(bounds, 1f)
        assertEquals(Rect(250f, 0f, 750f, 500f), r)
    }

    @Test
    fun moveIsClampedToBounds() {
        val r = Rect(100f, 100f, 300f, 300f)
        assertEquals(Rect(0f, 0f, 200f, 200f), CropMath.move(r, Offset(-500f, -500f), bounds))
        assertEquals(Rect(800f, 300f, 1000f, 500f), CropMath.move(r, Offset(5000f, 5000f), bounds))
    }

    @Test
    fun freeResizeRespectsMinSizeAndBounds() {
        val r = Rect(100f, 100f, 300f, 300f)
        val shrunk = CropMath.resize(r, CropHandle.BottomRight, Offset(-1000f, -1000f), null, bounds, minSize = 50f)
        assertEquals(Rect(100f, 100f, 150f, 150f), shrunk)
        val grown = CropMath.resize(r, CropHandle.TopLeft, Offset(-1000f, -1000f), null, bounds, minSize = 50f)
        assertEquals(Rect(0f, 0f, 300f, 300f), grown)
    }

    @Test
    fun lockedCornerResizeKeepsRatioAndAnchor() {
        val r = Rect(100f, 100f, 260f, 190f) // 16:9
        val ratio = 16f / 9f
        val out = CropMath.resize(r, CropHandle.BottomRight, Offset(160f, 0f), ratio, bounds, minSize = 20f)
        assertClose(ratio, out.width / out.height)
        assertEquals(100f, out.left)
        assertEquals(100f, out.top)
        out.assertInside(bounds)
    }

    @Test
    fun lockedCornerResizeStopsAtBounds() {
        val r = Rect(400f, 100f, 600f, 300f)
        val out = CropMath.resize(r, CropHandle.BottomRight, Offset(5000f, 5000f), 1f, bounds, minSize = 20f)
        assertEquals(Rect(400f, 100f, 800f, 500f), out)
    }

    @Test
    fun lockedEdgeResizeGrowsAroundCenter() {
        val r = Rect(400f, 200f, 500f, 300f)
        val out = CropMath.resize(r, CropHandle.Right, Offset(100f, 0f), 1f, bounds, minSize = 20f)
        assertClose(200f, out.width)
        assertClose(200f, out.height)
        assertClose(250f, out.center.y)
        out.assertInside(bounds)
    }

    @Test
    fun lockedResizeNeverInverts() {
        val r = Rect(400f, 200f, 500f, 300f)
        val out = CropMath.resize(r, CropHandle.TopLeft, Offset(900f, 900f), 1f, bounds, minSize = 40f)
        assertClose(40f, out.width)
        assertClose(40f, out.height)
        assertEquals(500f, out.right)
        assertEquals(300f, out.bottom)
    }

    @Test
    fun applyRatioKeepsCenterAndFits() {
        val r = CropMath.applyRatio(bounds, 1f, bounds, 10f)
        assertClose(r.width, r.height)
        r.assertInside(bounds)
        assertClose(500f, r.center.x)
    }

    @Test
    fun hitTestFindsCornersEdgesAndInside() {
        val r = Rect(100f, 100f, 300f, 300f)
        assertEquals(CropHandle.TopLeft, CropMath.hitTest(r, Offset(105f, 95f), 20f))
        assertEquals(CropHandle.BottomRight, CropMath.hitTest(r, Offset(310f, 290f), 20f))
        assertEquals(CropHandle.Top, CropMath.hitTest(r, Offset(200f, 110f), 20f))
        assertEquals(CropHandle.Left, CropMath.hitTest(r, Offset(90f, 200f), 20f))
        assertEquals(CropHandle.Move, CropMath.hitTest(r, Offset(200f, 200f), 20f))
        assertNull(CropMath.hitTest(r, Offset(500f, 500f), 20f))
    }

    @Test
    fun rotationRoundTripsRect() {
        val size = Size(1000f, 500f)
        val r = Rect(100f, 50f, 400f, 250f)
        val cw = CropMath.rotateRectClockwise(r, size)
        // Rotated image is 500 x 1000.
        cw.assertInside(Rect(0f, 0f, 500f, 1000f))
        assertEquals(r, CropMath.rotateRectCounterClockwise(cw, Size(500f, 1000f)))
    }

    @Test
    fun flipIsInvolution() {
        val size = Size(1000f, 500f)
        val r = Rect(100f, 50f, 400f, 250f)
        assertEquals(r, CropMath.flipRectHorizontally(CropMath.flipRectHorizontally(r, size), size))
        assertEquals(Rect(600f, 50f, 900f, 250f), CropMath.flipRectHorizontally(r, size))
    }

    @Test
    fun outputSizeIsLimited() {
        assertEquals(1000 to 500, CropMath.outputSize(Size(1000f, 500f), 0))
        assertEquals(400 to 200, CropMath.outputSize(Size(1000f, 500f), 400))
        assertEquals(300 to 150, CropMath.outputSize(Size(300f, 150f), 400))
    }

    @Test
    fun cropOptionsEffectiveValues() {
        val circle = CropOptions(shape = CropShape.Circle, aspectRatio = AspectRatio.Ratio16x9)
        assertEquals(AspectRatio.Square, circle.effectiveAspectRatio)
        assertTrue(circle.isAspectRatioLocked)
        assertEquals(ImageFormat.Png, circle.effectiveFormat)
        assertEquals(ImageFormat.Jpeg, CropOptions().effectiveFormat)
    }
}
