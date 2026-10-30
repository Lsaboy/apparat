package com.omniforge.apparat.engine.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

class PdfSignatureTest {

    private val white = 0xFFFFFFFF.toInt()
    private val ink = 0xFF1A3A9C.toInt()

    @Test
    fun placesAtTheRequestedCentre() {
        val box = placeSignature(600f, 800f, 3f, 0.3f, 0.5f, 0.5f)
        assertEquals(0.35f, box.left, 1e-5f)
        assertEquals(0.65f, box.right, 1e-5f)
        // 180 wide / 3 = 60 high on an 800 page.
        assertEquals(60f / 800f, box.bottom - box.top, 1e-5f)
        assertEquals(0.5f, box.centerY, 1e-5f)
    }

    @Test
    fun staysInsideThePage() {
        val box = placeSignature(600f, 800f, 3f, 0.3f, 1.2f, -0.5f)
        assertEquals(1f, box.right, 1e-5f)
        assertEquals(0f, box.top, 1e-5f)
    }

    @Test
    fun widthIsClampedAndHeightCappedAtHalfThePage() {
        assertEquals(SIGN_MAX_WIDTH, placeSignature(100f, 100f, 3f, 5f, 0.5f, 0.5f).let { it.right - it.left }, 1e-5f)
        // A tall signature: 0.6 × 100 wide would be 120 high, so it's cut to 50 high, 25 wide.
        val tall = placeSignature(100f, 100f, 0.5f, 0.6f, 0.5f, 0.5f)
        assertEquals(0.5f, tall.bottom - tall.top, 1e-5f)
        assertEquals(0.25f, tall.right - tall.left, 1e-5f)
    }

    @Test
    fun boxFlipsToPdfSpace() {
        val rect = signBoxToPdf(SignBox(0.1f, 0.2f, 0.4f, 0.3f), 600f, 800f)
        assertEquals(60f, rect.x, 1e-4f)
        assertEquals(560f, rect.y, 1e-4f)
        assertEquals(180f, rect.width, 1e-4f)
        assertEquals(80f, rect.height, 1e-4f)
    }

    @Test
    fun dateTextWidthMatchesHelvetica() {
        assertEquals(50.04f, signDateTextWidth(10f), 1e-4f)
        assertEquals(7f, signDateFontSize(20f), 0f)
        assertEquals(12f, signDateFontSize(500f), 0f)
    }

    @Test
    fun dateGoesUnderTheSignature() {
        val (x, y) = signDateOrigin(PdfRect(100f, 100f, 200f, 50f), 50f, 10f, 600f, 800f)
        assertEquals(175f, x, 1e-4f)
        assertEquals(89f, y, 1e-4f)
    }

    @Test
    fun dateGoesOverTheSignatureOnTheBottomEdge() {
        val (x, y) = signDateOrigin(PdfRect(0f, 2f, 40f, 20f), 50f, 10f, 600f, 800f)
        // Wider than the signature at the left edge: kept on the page.
        assertEquals(0f, x, 1e-4f)
        assertEquals(25f, y, 1e-4f)
    }

    @Test
    fun dateLabel() {
        val date = Calendar.getInstance().apply { set(2026, Calendar.MARCH, 5) }.time
        assertEquals("05/03/2026", signDateLabel(date))
    }

    @Test
    fun inkBoundsWithPadding() {
        val argb = IntArray(10 * 10)
        argb[3 * 10 + 4] = ink
        argb[5 * 10 + 6] = ink
        assertEquals(InkBounds(3, 2, 7, 6), inkBounds(argb, 10, 10, pad = 1))
        assertEquals(InkBounds(0, 0, 9, 9), inkBounds(argb, 10, 10, pad = 20))
        assertNull(inkBounds(IntArray(100), 10, 10))
    }

    @Test
    fun cleansAPhotoOfASignature() {
        val w = 200
        val h = 100
        val argb = IntArray(w * h) { white }
        // A dark stroke from (50, 40) to (149, 59).
        for (y in 40 until 60) for (x in 50 until 150) argb[y * w + x] = ink
        val sig = cleanSignaturePhoto(argb, w, h)
        assertNotNull(sig)
        // Padding is max(2, 200 / 100) = 2 each side.
        assertEquals(104, sig!!.width)
        assertEquals(24, sig.height)
        // Paper is clear, ink is solid and keeps its colour.
        assertEquals(0, sig.argb[0] ushr 24)
        val centre = sig.argb[12 * sig.width + 52]
        assertEquals(255, centre ushr 24)
        assertEquals(ink and 0xFFFFFF, centre and 0xFFFFFF)
    }

    @Test
    fun greyPaperStillCleansToClear() {
        val w = 100
        val h = 100
        val grey = 0xFFB4B4B4.toInt()
        val argb = IntArray(w * h) { grey }
        for (y in 45 until 55) for (x in 20 until 80) argb[y * w + x] = 0xFF202020.toInt()
        val sig = cleanSignaturePhoto(argb, w, h)!!
        // The crop's corner is grey paper, its middle is ink.
        assertEquals(0, sig.argb[0] ushr 24)
        assertEquals(255, sig.argb[(sig.height / 2) * sig.width + sig.width / 2] ushr 24)
    }

    @Test
    fun blankOrDarkPhotosGiveNothing() {
        assertNull(cleanSignaturePhoto(IntArray(100 * 100) { white }, 100, 100))
        assertNull(cleanSignaturePhoto(IntArray(100 * 100) { 0xFF101010.toInt() }, 100, 100))
        // Half the frame inked is a printed page or a shadow, not a signature.
        val half = IntArray(100 * 100) { if (it < 5_000) ink else white }
        assertNull(cleanSignaturePhoto(half, 100, 100))
    }
}
