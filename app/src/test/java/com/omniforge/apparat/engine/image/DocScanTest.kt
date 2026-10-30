package com.omniforge.apparat.engine.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocScanTest {

    private fun quad(vararg v: Float) = v.toList().chunked(2).map { ScanPoint(it[0], it[1]) }

    @Test
    fun fullPageIsValid() {
        assertTrue(DocScan.isValidQuad(DocScan.FULL_PAGE))
        assertEquals(1f, DocScan.area(DocScan.FULL_PAGE), 1e-6f)
    }

    @Test
    fun tiltedPageIsValid() {
        assertTrue(DocScan.isValidQuad(quad(0.2f, 0.1f, 0.9f, 0.2f, 0.8f, 0.9f, 0.1f, 0.8f)))
    }

    @Test
    fun crossedOrFlippedCornersAreRejected() {
        // TR and BR swapped: a bow tie.
        assertFalse(DocScan.isValidQuad(quad(0f, 0f, 1f, 1f, 1f, 0f, 0f, 1f)))
        // Mirrored left to right: anticlockwise.
        assertFalse(DocScan.isValidQuad(quad(1f, 0f, 0f, 0f, 0f, 1f, 1f, 1f)))
        // A dent: BR pushed inside the page.
        assertFalse(DocScan.isValidQuad(quad(0f, 0f, 1f, 0f, 0.3f, 0.3f, 0f, 1f)))
        // Three corners in a line.
        assertFalse(DocScan.isValidQuad(quad(0f, 0f, 0.5f, 0f, 1f, 0f, 0f, 1f)))
    }

    @Test
    fun tinyCropIsRejected() {
        assertFalse(DocScan.isValidQuad(quad(0.5f, 0.5f, 0.55f, 0.5f, 0.55f, 0.55f, 0.5f, 0.55f)))
    }

    @Test
    fun outputSizeTakesTheLongerEdges() {
        // A trapezium: top 600 px, bottom 800 px wide; 1000 px tall.
        val c = quad(0.2f, 0f, 0.8f, 0f, 0.9f, 1f, 0.1f, 1f)
        val (w, h) = DocScan.outputSize(c, 1000, 1000)
        assertEquals(800, w)
        assertEquals(1005, h) // the slanted sides are a little longer than 1000
    }

    @Test
    fun outputSizeIsCapped() {
        val (w, h) = DocScan.outputSize(DocScan.FULL_PAGE, 8000, 6000, maxPixels = 12_000_000L)
        assertTrue(w.toLong() * h <= 12_010_000L)
        assertEquals(4f / 3f, w.toFloat() / h, 0.01f)
    }

    @Test
    fun bradleyThreshold() {
        assertEquals(0, DocScan.bwPixel(100, 200, 15))
        assertEquals(255, DocScan.bwPixel(180, 200, 15))
        // Shaded paper is still paper: it matches its own surroundings.
        assertEquals(255, DocScan.bwPixel(90, 95, 15))
    }

    @Test
    fun flattenWhitensPaperAndKeepsInk() {
        assertEquals(255, DocScan.flattenPixel(120, 120, 1f))
        assertEquals(255, DocScan.flattenPixel(200, 200, 2f))
        assertEquals(128, DocScan.flattenPixel(100, 200, 1f))
        assertEquals(0, DocScan.flattenPixel(100, 200, 2f))
        // An all-black area has no paper to divide by, and stays black.
        assertEquals(0, DocScan.flattenPixel(0, 0, 2f))
    }

    @Test
    fun strengthMapping() {
        assertEquals(5, DocScan.thresholdPercent(0f))
        assertEquals(15, DocScan.thresholdPercent(0.5f))
        assertEquals(25, DocScan.thresholdPercent(2f))
        assertEquals(1f, DocScan.gainFor(-1f), 0f)
        assertEquals(4f, DocScan.gainFor(1f), 0f)
    }

    /** Runs [DocScan.clean] over a grey image given as luminance rows. */
    private fun clean(img: Array<IntArray>, mode: ScanMode, strength: Float = 0.5f): Array<IntArray> {
        val h = img.size
        val w = img[0].size
        val pixels = Array(h) { y -> IntArray(w) { x -> val v = img[y][x]; (0xFF shl 24) or (v shl 16) or (v shl 8) or v } }
        val written = mutableListOf<Int>()
        DocScan.clean(w, h, mode, strength,
            readRow = { y, row -> assertFalse("row $y read after it was written", y in written); pixels[y].copyInto(row) },
            writeRow = { y, row -> written += y; row.copyInto(pixels[y]) })
        assertEquals((0 until h).toList(), written)
        return Array(h) { y -> IntArray(w) { x -> pixels[y][x] and 0xFF } }
    }

    @Test
    fun shadowedPageComesOutWhiteWithBlackText() {
        // Paper fades from 220 on the left to 90 on the right; a 3 px ink stroke 60 levels darker
        // runs down each third.
        val w = 96
        val h = 64
        val img = Array(h) { IntArray(w) { x -> 220 - 130 * x / (w - 1) } }
        val inkColumns = listOf(15, 16, 17, 47, 48, 49, 79, 80, 81)
        for (y in 10 until 54) for (x in inkColumns) img[y][x] -= 60

        val bw = clean(img, ScanMode.BLACK_WHITE)
        for (x in inkColumns) assertEquals("ink at $x", 0, bw[32][x])
        for (x in listOf(5, 30, 64, 90)) assertEquals("paper at $x", 255, bw[32][x])

        val gray = clean(img, ScanMode.GRAY)
        // Lit and shaded paper both come out near white.
        assertTrue(gray[32][5] > 230)
        assertTrue(gray[32][90] > 230)
        for (x in inkColumns) assertTrue("ink at $x is ${gray[32][x]}", gray[32][x] < 120)
    }

    @Test
    fun windowMeanMatchesBruteForce() {
        // With strength 0 in grey mode the output is 255 * v / mean, so the mean can be read back.
        val w = 40
        val h = 33
        val rnd = java.util.Random(7)
        val img = Array(h) { IntArray(w) { 40 + rnd.nextInt(200) } }
        val out = clean(img, ScanMode.GRAY, strength = 0f)
        val r = DocScan.windowRadius(w, h)
        for (y in listOf(0, 1, 16, h - 1)) for (x in listOf(0, 7, 20, w - 1)) {
            var sum = 0L
            var n = 0
            for (yy in maxOf(0, y - r)..minOf(h - 1, y + r)) for (xx in maxOf(0, x - r)..minOf(w - 1, x + r)) {
                sum += img[yy][xx]; n++
            }
            val expected = DocScan.flattenPixel(img[y][x], (sum / n).toInt(), 1f)
            assertEquals("pixel $x,$y", expected, out[y][x])
        }
    }

    @Test
    fun shortImageSmallerThanTheWindow() {
        val img = Array(3) { IntArray(200) { 200 } }
        val out = clean(img, ScanMode.BLACK_WHITE)
        assertTrue(out.all { row -> row.all { it == 255 } })
    }

    @Test
    fun colourScanWhitensTintedPaperAndKeepsBlueInk() {
        // Cream paper (240, 225, 180) with a blue stamp stroke (60, 70, 200) down the middle.
        val w = 64
        val h = 48
        val paper = (0xFF shl 24) or (240 shl 16) or (225 shl 8) or 180
        val ink = (0xFF shl 24) or (60 shl 16) or (70 shl 8) or 200
        val pixels = Array(h) { IntArray(w) { x -> if (x in 30..33) ink else paper } }
        DocScan.clean(w, h, ScanMode.COLOR, 0.5f,
            readRow = { y, row -> pixels[y].copyInto(row) },
            writeRow = { y, row -> row.copyInto(pixels[y]) })
        fun rgb(c: Int) = Triple(c shr 16 and 0xFF, c shr 8 and 0xFF, c and 0xFF)
        val (pr, pg, pb) = rgb(pixels[24][5])
        assertTrue("paper is $pr,$pg,$pb", pr > 245 && pg > 245 && pb > 245)
        val (ir, ig, ib) = rgb(pixels[24][31])
        assertTrue("ink is $ir,$ig,$ib", ib > ir + 80 && ib > ig + 80)
    }
}
