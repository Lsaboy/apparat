package com.omniforge.apparat.engine.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BitmapDecoderTest {

    @Test
    fun keepsSmallImagesUntouched() {
        assertEquals(800 to 600, BitmapDecoder.targetSize(800, 600, 1920, BitmapDecoder.DEFAULT_MAX_PIXELS))
    }

    @Test
    fun maxDimensionIsExactNotPowerOfTwo() {
        // 4000x3000 at 1920 must give exactly 1920 on the long side (old inSampleSize gave 2000).
        assertEquals(1920 to 1440, BitmapDecoder.targetSize(4000, 3000, 1920, BitmapDecoder.DEFAULT_MAX_PIXELS))
        assertEquals(1440 to 1920, BitmapDecoder.targetSize(3000, 4000, 1920, BitmapDecoder.DEFAULT_MAX_PIXELS))
    }

    @Test
    fun pixelBudgetCapsHugePhotos() {
        // 200 MP (16320x12240) must fit in 24 MP.
        val (w, h) = BitmapDecoder.targetSize(16320, 12240, Int.MAX_VALUE, 24_000_000L)
        assertTrue(w.toLong() * h <= 24_010_000L)
        assertEquals(16320.0 / 12240.0, w.toDouble() / h, 0.01)
    }

    @Test
    fun pixelBudgetFollowsFreeMemory() {
        val gb = 1_000_000_000L
        // 8 GB free: the 50 MP ceiling.
        assertEquals(50_000_000L, BitmapDecoder.pixelBudget(BitmapDecoder.DEFAULT_MAX_PIXELS, 8 * gb, lowRam = false))
        // 480 MB free: a third of it is 40 MP.
        assertEquals(40_000_000L, BitmapDecoder.pixelBudget(BitmapDecoder.DEFAULT_MAX_PIXELS, 480_000_000L, lowRam = false))
        // Short of memory: never below 24 MP.
        assertEquals(24_000_000L, BitmapDecoder.pixelBudget(BitmapDecoder.DEFAULT_MAX_PIXELS, 100_000_000L, lowRam = false))
        // Low-RAM phones: 12 MP.
        assertEquals(12_000_000L, BitmapDecoder.pixelBudget(BitmapDecoder.DEFAULT_MAX_PIXELS, 8 * gb, lowRam = true))
        // A caller's smaller limit always wins.
        assertEquals(9_000_000L, BitmapDecoder.pixelBudget(9_000_000L, 8 * gb, lowRam = false))
        assertEquals(9_000_000L, BitmapDecoder.pixelBudget(9_000_000L, 8 * gb, lowRam = true))
    }

    @Test
    fun outOfMemoryRetriesOnceAtTheSafeSize() {
        val tried = mutableListOf<Long>()
        var reduced = false
        val result = BitmapDecoder.retryOnOutOfMemory(50_000_000L, { reduced = true }) { pixels ->
            tried += pixels
            if (pixels > BitmapDecoder.SAFE_MAX_PIXELS) throw OutOfMemoryError()
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(listOf(50_000_000L, 24_000_000L), tried)
        assertTrue(reduced)
    }

    @Test
    fun outOfMemoryAtTheSafeSizeIsReportedInWords() {
        var calls = 0
        val error = runCatching {
            BitmapDecoder.retryOnOutOfMemory(24_000_000L, {}) { calls++; throw OutOfMemoryError() }
        }.exceptionOrNull()
        assertEquals(1, calls)
        assertTrue(error is IllegalStateException)
        assertTrue(error!!.message!!.startsWith("Not enough free memory"))
    }

    @Test
    fun noRetryWhenTheFirstTryWorks() {
        var reduced = false
        assertEquals(7, BitmapDecoder.retryOnOutOfMemory(50_000_000L, { reduced = true }) { 7 })
        org.junit.Assert.assertFalse(reduced)
    }

    @Test
    fun detectsAnimatedWebpHeader() {
        // RIFF (4) + size (4) + WEBP (4) + VP8X (4) + chunk_size (4) + flags (1)
        val header = ByteArray(21)
        System.arraycopy("RIFF".toByteArray(), 0, header, 0, 4)
        System.arraycopy("WEBP".toByteArray(), 0, header, 8, 4)
        System.arraycopy("VP8X".toByteArray(), 0, header, 12, 4)
        header[20] = 0x02.toByte() // Animation bit set
        assertTrue(BitmapDecoder.isAnimatedWebpHeader(header))

        header[20] = 0x12.toByte() // Animation bit + Alpha bit set
        assertTrue(BitmapDecoder.isAnimatedWebpHeader(header))
    }

    @Test
    fun detectsStaticWebpHeader() {
        val header = ByteArray(21)
        System.arraycopy("RIFF".toByteArray(), 0, header, 0, 4)
        System.arraycopy("WEBP".toByteArray(), 0, header, 8, 4)
        System.arraycopy("VP8X".toByteArray(), 0, header, 12, 4)
        header[20] = 0x10.toByte() // Only alpha bit set (static WebP with alpha)
        org.junit.Assert.assertFalse(BitmapDecoder.isAnimatedWebpHeader(header))

        System.arraycopy("VP8 ".toByteArray(), 0, header, 12, 4)
        org.junit.Assert.assertFalse(BitmapDecoder.isAnimatedWebpHeader(header))
    }

    @Test
    fun handlesTruncatedOrCorruptHeader() {
        org.junit.Assert.assertFalse(BitmapDecoder.isAnimatedWebpHeader(ByteArray(10)))
        org.junit.Assert.assertFalse(BitmapDecoder.isAnimatedWebpHeader(ByteArray(0)))
        org.junit.Assert.assertFalse(BitmapDecoder.isAnimatedWebpHeader("RANDOM_BYTES_HEADER_NOT_RIFF".toByteArray()))
    }
}
