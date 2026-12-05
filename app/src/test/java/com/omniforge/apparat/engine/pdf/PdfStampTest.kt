package com.omniforge.apparat.engine.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2

class PdfStampTest {

    private val a4W = 595f
    private val a4H = 842f

    @Test
    fun labelsForEachFormat() {
        assertEquals("3", pageNumberLabel(NumberFormat.PLAIN, 3, 10))
        assertEquals("3 / 10", pageNumberLabel(NumberFormat.SLASH, 3, 10))
        assertEquals("Page 3 of 10", pageNumberLabel(NumberFormat.PAGE_OF, 3, 10))
    }

    @Test
    fun fontSizeAndMarginOnA4() {
        assertEquals(11.4f, pageNumberFontSize(a4W, a4H), 0.1f)
        assertEquals(28.3f, pageNumberMargin(a4W, a4H), 0.1f)
        // Tiny and huge pages stay readable and in proportion.
        assertEquals(7f, pageNumberFontSize(100f, 100f), 0f)
        assertEquals(16f, pageNumberFontSize(5000f, 5000f), 0f)
        assertEquals(12f, pageNumberMargin(100f, 100f), 0f)
        assertEquals(48f, pageNumberMargin(5000f, 5000f), 0f)
        val med = pageNumberFontSize(a4W, a4H, PageNumberSize.MEDIUM)
        assertTrue(pageNumberFontSize(a4W, a4H, PageNumberSize.SMALL) < med)
        assertTrue(pageNumberFontSize(a4W, a4H, PageNumberSize.LARGE) > med)
    }

    @Test
    fun originCentredAtTheBottom() {
        val (x, y) = pageNumberOrigin(NumberPosition.BOTTOM_CENTER, a4W, a4H, textWidth = 20f, fontSize = 11f, margin = 28f)
        assertEquals((a4W - 20f) / 2f, x, 0.001f)
        assertEquals(28f, y, 0.001f)
    }

    @Test
    fun originRightAlignedEndsAtTheMargin() {
        val (x, _) = pageNumberOrigin(NumberPosition.BOTTOM_RIGHT, a4W, a4H, textWidth = 40f, fontSize = 11f, margin = 28f)
        assertEquals(a4W - 28f, x + 40f, 0.001f)
        val (left, _) = pageNumberOrigin(NumberPosition.TOP_LEFT, a4W, a4H, textWidth = 40f, fontSize = 11f, margin = 28f)
        assertEquals(28f, left, 0.001f)
    }

    @Test
    fun originAtTheTopKeepsGlyphTopsInside() {
        val (_, y) = pageNumberOrigin(NumberPosition.TOP_CENTER, a4W, a4H, textWidth = 20f, fontSize = 10f, margin = 28f)
        // Baseline plus cap height lands exactly one margin below the top edge.
        assertEquals(a4H - 28f, y + 10f * 0.72f, 0.001f)
    }

    private fun apply(m: FloatArray, x: Float, y: Float): Pair<Float, Float> =
        (m[0] * x + m[2] * y + m[4]) to (m[1] * x + m[3] * y + m[5])

    @Test
    fun matrixForUnrotatedPageIsATranslation() {
        val m = visibleToUserMatrix(0, 10f, 20f, a4W, a4H)
        assertEquals(10f to 20f, apply(m, 0f, 0f))
        assertEquals((10f + a4W) to (20f + a4H), apply(m, a4W, a4H))
    }

    @Test
    fun matrixForRotatedPagesMapsVisibleCornersOntoTheBox() {
        val llx = 10f
        val lly = 20f
        val w = a4W
        val h = a4H
        // Rotate 90 (clockwise): the visible page is h wide and w tall, and its bottom-left is the
        // box's bottom-right corner.
        val m90 = visibleToUserMatrix(90, llx, lly, w, h)
        assertEquals((llx + w) to lly, apply(m90, 0f, 0f))
        assertEquals(llx to (lly + h), apply(m90, h, w))
        val m180 = visibleToUserMatrix(180, llx, lly, w, h)
        assertEquals((llx + w) to (lly + h), apply(m180, 0f, 0f))
        assertEquals(llx to lly, apply(m180, w, h))
        val m270 = visibleToUserMatrix(270, llx, lly, w, h)
        assertEquals(llx to (lly + h), apply(m270, 0f, 0f))
        assertEquals((llx + w) to lly, apply(m270, h, w))
        // Negative and >360 values are normalised like PDF readers do.
        assertEquals(m270.toList(), visibleToUserMatrix(-90, llx, lly, w, h).toList())
        assertEquals(m90.toList(), visibleToUserMatrix(450, llx, lly, w, h).toList())
    }

    @Test
    fun sidewaysOnlyForQuarterTurns() {
        assertTrue(isSideways(90))
        assertTrue(isSideways(270))
        assertTrue(isSideways(-90))
        assertFalse(isSideways(0))
        assertFalse(isSideways(180))
    }

    @Test
    fun diagonalWatermarkFollowsThePageDiagonal() {
        val layout = watermarkLayout(a4W, a4H, widthPerPoint = 8f, size = WatermarkSize.MEDIUM, diagonal = true)
        assertEquals(atan2(a4H, a4W), layout.angle, 0.0001f)
        assertEquals(a4W / 2f, layout.centerX, 0f)
        assertEquals(a4H / 2f, layout.centerY, 0f)
        val diagonal = kotlin.math.sqrt(a4W * a4W + a4H * a4H)
        assertEquals(diagonal * 0.55f / 8f, layout.fontSize, 0.01f)
    }

    @Test
    fun straightWatermarkUsesTheWidthAndNoAngle() {
        val layout = watermarkLayout(a4W, a4H, widthPerPoint = 8f, size = WatermarkSize.LARGE, diagonal = false)
        assertEquals(0f, layout.angle, 0f)
        assertEquals(a4W * 0.8f / 8f, layout.fontSize, 0.01f)
    }

    @Test
    fun shortWordDoesNotFillThePage() {
        // "OK" is about 1.4 em wide: unclamped it would be ~400 pt tall on A4.
        val layout = watermarkLayout(a4W, a4H, widthPerPoint = 1.4f, size = WatermarkSize.LARGE, diagonal = true)
        assertEquals(a4W * 0.4f, layout.fontSize, 0.01f)
    }

    @Test
    fun watermarkTextChecks() {
        assertNull(watermarkProblem("CONFIDENTIAL"))
        assertNull(watermarkProblem("Café copy €5"))
        assertNull(watermarkProblem("  DRAFT  "))
        assertEquals("Type the watermark text", watermarkProblem("   "))
        assertEquals("Keep it under 60 characters", watermarkProblem("x".repeat(61)))
        assertNotNull(watermarkProblem("₹500"))
        assertTrue(watermarkProblem("गोपनीय")!!.startsWith("Only English letters"))
        assertTrue(watermarkProblem("₹500")!!.endsWith("₹"))
        assertNotNull(watermarkProblem("A\tB"))
    }
}
