package com.omniforge.apparat.engine.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class PageEdgesTest {

    private val w = 360
    private val h = 270

    private fun grey(v: Int): Int {
        val c = v.coerceIn(0, 255)
        return (0xFF shl 24) or (c shl 16) or (c shl 8) or c
    }

    private fun quad(vararg v: Float) = v.toList().chunked(2).map { ScanPoint(it[0], it[1]) }

    private fun inside(q: List<ScanPoint>, x: Float, y: Float): Boolean {
        for (i in 0 until 4) {
            val a = q[i]
            val b = q[(i + 1) % 4]
            if ((b.x - a.x) * (y - a.y) - (b.y - a.y) * (x - a.x) < 0) return false
        }
        return true
    }

    /** A flat [background] (or whatever [backgroundAt] says) with a [paper]-coloured sheet at [q]. */
    private fun photo(
        q: List<ScanPoint>,
        paper: Int = 235,
        background: Int = 70,
        width: Int = w,
        height: Int = h,
        noise: Int = 0,
        backgroundAt: ((Int, Int) -> Int)? = null,
        shade: (Float, Float) -> Float = { _, _ -> 1f }
    ): IntArray {
        val random = Random(42)
        return IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            val fx = (x + 0.5f) / width
            val fy = (y + 0.5f) / height
            val base = if (inside(q, fx, fy)) paper else backgroundAt?.invoke(x, y) ?: background
            val grain = if (noise > 0) (random.nextGaussian() * noise).toInt() else 0
            grey((base * shade(fx, fy)).toInt() + grain)
        }
    }

    /** Dark rows of "text" and, optionally, a ruled box, drawn on the sheet at [q]. */
    private fun print(pixels: IntArray, q: List<ScanPoint>, box: Boolean = false, width: Int = w, height: Int = h) {
        val (tl, tr, br, bl) = q
        fun put(u: Float, v: Float, value: Int) {
            val x = (1 - v) * ((1 - u) * tl.x + u * tr.x) + v * ((1 - u) * bl.x + u * br.x)
            val y = (1 - v) * ((1 - u) * tl.y + u * tr.y) + v * ((1 - u) * bl.y + u * br.y)
            val px = (x * width).toInt().coerceIn(0, width - 1)
            val py = (y * height).toInt().coerceIn(0, height - 1)
            pixels[py * width + px] = grey(value)
        }
        val words = Random(7)
        for (row in 0 until 18) {
            val v = 0.12f + row * 0.045f
            var u = 0.1f
            while (u < 0.9f) {
                val word = 0.04f + words.nextFloat() * 0.08f
                var s = u
                while (s < u + word && s < 0.9f) {
                    put(s, v, 40)
                    put(s, v + 0.006f, 40)
                    s += 0.002f
                }
                u += word + 0.025f
            }
        }
        if (box) {
            var t = 0f
            while (t <= 1f) {
                put(0.08f + 0.84f * t, 0.08f, 20)
                put(0.08f + 0.84f * t, 0.92f, 20)
                put(0.08f, 0.08f + 0.84f * t, 20)
                put(0.92f, 0.08f + 0.84f * t, 20)
                t += 0.001f
            }
        }
    }

    private fun assertFinds(expected: List<ScanPoint>, found: List<ScanPoint>?, tolerance: Float = 0.015f) {
        assertNotNull("no page found", found)
        for (i in 0 until 4) {
            assertEquals("corner $i x of $found", expected[i].x, found!![i].x, tolerance)
            assertEquals("corner $i y of $found", expected[i].y, found[i].y, tolerance)
        }
        assertTrue(DocScan.isValidQuad(found!!))
    }

    private val tilted = quad(0.25f, 0.12f, 0.78f, 0.18f, 0.72f, 0.9f, 0.18f, 0.84f)

    @Test
    fun findsATiltedSheetOnADarkDesk() {
        assertFinds(tilted, PageEdges.find(photo(tilted), w, h))
    }

    @Test
    fun theCropStaysOnTheSheet() {
        // Off the sheet by even a little, a scan picks up a dark line of desk along that edge.
        val sheets = listOf(
            tilted,
            quad(0.2f, 0.1f, 0.8f, 0.1f, 0.8f, 0.9f, 0.2f, 0.9f),
            quad(0.35f, 0.15f, 0.65f, 0.15f, 0.85f, 0.88f, 0.15f, 0.88f),
            quad(0.4f, 0.06f, 0.62f, 0.07f, 0.61f, 0.94f, 0.39f, 0.93f)
        )
        for (sheet in sheets) {
            val found = PageEdges.find(photo(sheet), w, h)
            assertNotNull(found)
            for (corner in found!!) assertTrue("$corner is off $sheet", inside(sheet, corner.x, corner.y))
        }
    }

    @Test
    fun aSideOnTheRimIsNotPulledIn() {
        val q = quad(0.3f, 0f, 0.72f, 0f, 0.8f, 1f, 0.36f, 1f)
        val found = PageEdges.find(photo(q), w, h)!!
        assertEquals(0f, found[0].y, 0f)
        assertEquals(1f, found[2].y, 0f)
    }

    @Test
    fun printOnTheSheetDoesNotConfuseIt() {
        val pixels = photo(tilted)
        print(pixels, tilted)
        assertFinds(tilted, PageEdges.find(pixels, w, h))
    }

    @Test
    fun aRuledBoxOnTheSheetIsNotThePage() {
        val pixels = photo(tilted)
        print(pixels, tilted, box = true)
        assertFinds(tilted, PageEdges.find(pixels, w, h))
    }

    @Test
    fun survivesAShadowAndCameraNoise() {
        val pixels = photo(tilted, noise = 6, shade = { fx, _ -> if (fx > 0.5f) 0.6f else 1f })
        print(pixels, tilted)
        assertFinds(tilted, PageEdges.find(pixels, w, h))
    }

    @Test
    fun findsAFaintSheetOnAPaleDesk() {
        assertFinds(tilted, PageEdges.find(photo(tilted, paper = 240, background = 205, noise = 2), w, h))
    }

    @Test
    fun findsADarkSheetOnAPaleDesk() {
        assertFinds(tilted, PageEdges.find(photo(tilted, paper = 60, background = 220), w, h))
    }

    @Test
    fun findsAStronglyRotatedSheet() {
        val a = Math.toRadians(35.0)
        fun corner(dx: Double, dy: Double) = ScanPoint(
            (0.5 + (dx * cos(a) - dy * sin(a)) * h / w).toFloat(),
            (0.5 + dx * sin(a) + dy * cos(a)).toFloat()
        )
        val raw = listOf(corner(-0.3, -0.22), corner(0.3, -0.22), corner(0.3, 0.22), corner(-0.3, 0.22))
        val expected = PageEdges.clockwiseFromTopLeft(raw)
        assertFinds(expected, PageEdges.find(photo(expected), w, h))
    }

    @Test
    fun findsASheetPhotographedAtASteepAngle() {
        val q = quad(0.35f, 0.15f, 0.65f, 0.15f, 0.85f, 0.88f, 0.15f, 0.88f)
        assertFinds(q, PageEdges.find(photo(q), w, h))
    }

    @Test
    fun findsASheetThatNearlyFillsThePhoto() {
        val q = quad(0.04f, 0.05f, 0.96f, 0.04f, 0.97f, 0.95f, 0.03f, 0.96f)
        assertFinds(q, PageEdges.find(photo(q), w, h))
    }

    @Test
    fun findsATallNarrowReceipt() {
        val q = quad(0.4f, 0.06f, 0.62f, 0.07f, 0.61f, 0.94f, 0.39f, 0.93f)
        assertFinds(q, PageEdges.find(photo(q), w, h))
    }

    @Test
    fun findsASheetOnAStripedTable() {
        val pixels = photo(tilted, backgroundAt = { x, y -> if ((x + y / 8) / 18 % 2 == 0) 90 else 120 })
        print(pixels, tilted)
        assertFinds(tilted, PageEdges.find(pixels, w, h))
    }

    @Test
    fun findsASheetInAPortraitPhoto() {
        val q = quad(0.14f, 0.2f, 0.84f, 0.17f, 0.88f, 0.82f, 0.1f, 0.84f)
        assertFinds(q, PageEdges.find(photo(q, width = 270, height = 360), 270, 360))
    }

    @Test
    fun findsASheetRunningOffTheTopAndBottom() {
        val q = quad(0.3f, 0f, 0.72f, 0f, 0.8f, 1f, 0.36f, 1f)
        val pixels = photo(q, noise = 3)
        print(pixels, q)
        assertFinds(q, PageEdges.find(pixels, w, h))
    }

    @Test
    fun findsASheetRunningOffTheBottom() {
        val q = quad(0.22f, 0.15f, 0.8f, 0.12f, 0.84f, 1f, 0.2f, 1f)
        val pixels = photo(q)
        print(pixels, q)
        assertFinds(q, PageEdges.find(pixels, w, h))
    }

    @Test
    fun aWholeSheetIsPreferredToOneUsingTheRim() {
        // Its top and bottom are really there, so they beat the rim.
        val q = quad(0.3f, 0.04f, 0.7f, 0.04f, 0.72f, 0.96f, 0.28f, 0.96f)
        assertFinds(q, PageEdges.find(photo(q), w, h))
    }

    @Test
    fun aDarkDoorIsNotASheetRunningOffThePhoto() {
        val q = quad(0.3f, 0f, 0.7f, 0f, 0.7f, 1f, 0.3f, 1f)
        assertNull(PageEdges.find(photo(q, paper = 60, background = 210), w, h))
    }

    @Test
    fun oneCornerOfARoomIsNotASheet() {
        // Two real edges meeting at a corner, with the rim on the other two sides.
        val q = quad(0.3f, 0.3f, 1f, 0.3f, 1f, 1f, 0.3f, 1f)
        assertNull(PageEdges.find(photo(q), w, h))
    }

    @Test
    fun aBlankPhotoHasNoPage() {
        assertNull(PageEdges.find(IntArray(w * h) { grey(128) }, w, h))
    }

    @Test
    fun noiseHasNoPage() {
        val random = Random(1)
        assertNull(PageEdges.find(IntArray(w * h) { grey(random.nextInt(256)) }, w, h))
    }

    @Test
    fun aSmoothGradientHasNoPage() {
        assertNull(PageEdges.find(IntArray(w * h) { grey((it % w) * 255 / w) }, w, h))
    }

    @Test
    fun soloEdgesHaveNoPage() {
        // A horizon and a pole: real straight edges, but they don't close into a sheet.
        val pixels = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            grey(if (abs(x - 180) < 6) 30 else if (y < 120) 200 else 90)
        }
        assertNull(PageEdges.find(pixels, w, h))
    }

    @Test
    fun aTinyPhotoIsLeftAlone() {
        assertNull(PageEdges.find(IntArray(100) { grey(128) }, 10, 10))
    }

    @Test
    fun cornersComeBackInOrderWhateverGoesIn() {
        val q = quad(0.2f, 0.1f, 0.8f, 0.15f, 0.75f, 0.9f, 0.15f, 0.85f)
        assertEquals(q, PageEdges.clockwiseFromTopLeft(listOf(q[2], q[0], q[3], q[1])))
    }
}
