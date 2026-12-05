package com.omniforge.apparat.engine.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignatureCleanerTest {

    private fun rgb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun alpha(c: Int): Int = (c ushr 24) and 0xFF
    private fun red(c: Int): Int = (c ushr 16) and 0xFF
    private fun blue(c: Int): Int = c and 0xFF

    @Test
    fun testCleanPixelsRemovesPaperAndCropsInk() {
        val w = 20
        val h = 20
        // Light gray shadowed paper (200, 200, 200)
        val pixels = IntArray(w * h) { rgb(200, 200, 200) }
        // Draw dark ink stroke at (8..12, 10)
        for (x in 8..12) {
            pixels[10 * w + x] = rgb(20, 20, 20)
        }

        val (cleaned, bounds) = SignatureCleaner.cleanPixels(
            pixels = pixels,
            width = w,
            height = h,
            sensitivity = 0.5f,
            inkColor = SignatureInkColor.BLACK,
            transparentBg = true
        )

        // Corner pixel (paper) should be transparent
        assertEquals(0, alpha(cleaned[0]))
        // Ink pixel should be opaque/near-opaque dark
        assertTrue(alpha(cleaned[10 * w + 10]) > 200)
        // Bounds should tightly enclose (8..12, 10) rather than full 0..19
        assertTrue(bounds.left <= 8)
        assertTrue(bounds.right >= 12)
        assertTrue(bounds.top <= 10)
        assertTrue(bounds.bottom >= 10)
    }

    @Test
    fun testCleanPixelsWhiteBackgroundMode() {
        val w = 10
        val h = 10
        val pixels = IntArray(w * h) { rgb(210, 210, 210) }
        pixels[5 * w + 5] = rgb(15, 15, 15)

        val (cleaned, _) = SignatureCleaner.cleanPixels(
            pixels = pixels,
            width = w,
            height = h,
            sensitivity = 0.5f,
            inkColor = SignatureInkColor.BLUE,
            transparentBg = false
        )

        assertEquals(-1, cleaned[0]) // Pure white 0xFFFFFFFF
        val ink = cleaned[5 * w + 5]
        assertEquals(255, alpha(ink))
        assertTrue(blue(ink) > red(ink))
    }
}
