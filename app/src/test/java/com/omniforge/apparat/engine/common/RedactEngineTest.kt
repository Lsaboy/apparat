package com.omniforge.apparat.engine.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactEngineTest {

    private fun rgb(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun testNormalizeBoundsClampsAndOrders() {
        val norm = RedactEngine.normalizeBounds(0.9f, 1.2f, -0.1f, 0.3f)
        assertEquals(0f, norm[0], 0.001f)
        assertEquals(0.3f, norm[1], 0.001f)
        assertEquals(0.9f, norm[2], 0.001f)
        assertEquals(1.0f, norm[3], 0.001f)
    }

    @Test
    fun testApplySolidToPixels() {
        val w = 10
        val h = 10
        val pixels = IntArray(w * h) { rgb(255, 255, 255) }
        val black = rgb(0, 0, 0)
        RedactEngine.applySolidToPixels(pixels, w, h, 2, 2, 5, 5, black)

        assertEquals(rgb(255, 255, 255), pixels[0])
        assertEquals(black, pixels[2 * w + 2])
        assertEquals(black, pixels[4 * w + 4])
        assertEquals(rgb(255, 255, 255), pixels[5 * w + 5])
    }

    @Test
    fun testApplyMosaicToPixelsDestroysDistinctValues() {
        val w = 8
        val h = 8
        val pixels = IntArray(w * h) { idx ->
            if (idx % 2 == 0) rgb(0, 0, 0) else rgb(200, 200, 200)
        }
        RedactEngine.applyMosaicToPixels(pixels, w, h, 0, 0, 4, 4, blockSize = 4)

        // All pixels inside the 4x4 block must now share the exact same averaged color
        val first = pixels[0]
        for (y in 0 until 4) {
            for (x in 0 until 4) {
                assertEquals(first, pixels[y * w + x])
            }
        }
        // Outside the block remains untouched
        assertTrue(pixels[4 * w + 4] != pixels[4 * w + 5])
    }
}
