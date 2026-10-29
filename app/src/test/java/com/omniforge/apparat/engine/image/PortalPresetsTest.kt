package com.omniforge.apparat.engine.image

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PortalPresetsTest {

    // Size grows 100 bytes a quality step, like a real encoder only tidier.
    private val linear: (Int) -> Long = { q -> q * 100L }

    @Test
    fun builtInPresetsAreValid() {
        BUILT_IN_PORTAL_PRESETS.forEach { p ->
            assertNull(p.name, portalPresetError(p.widthPx, p.heightPx, p.minKb, p.maxKb))
        }
    }

    @Test
    fun kbLimitsUseTheStricterReading() {
        val p = PortalPreset("IBPS photo", 200, 230, minKb = 20, maxKb = 50)
        assertEquals(50_000L, p.maxBytes)
        assertEquals(20_480L, p.minBytes)
        assertEquals("200 × 230 px · 20–50 KB", p.summary)
        assertEquals("413 × 531 px", PortalPreset("Passport", 413, 531).summary)
        assertEquals("under 20 KB", PortalPreset("PAN", 197, 276, maxKb = 20).kbRangeText())
    }

    @Test
    fun noCeilingUsesTheDefaultQuality() {
        assertEquals(PortalQuality(95, 9500, belowMin = false), pickPortalQuality(null, null, linear))
    }

    @Test
    fun picksTheHighestQualityUnderTheCeiling() {
        assertEquals(PortalQuality(50, 5000, belowMin = false), pickPortalQuality(null, 5050, linear))
        // The first search stops at 95 even when 100 would fit.
        assertEquals(95, pickPortalQuality(null, 20_000, linear)!!.quality)
    }

    @Test
    fun ceilingOutOfReachGivesNull() {
        assertNull(pickPortalQuality(null, 400, linear))
    }

    @Test
    fun underTheFloorTriesHigherQuality() {
        // 95 → 9500 is under the 9800 floor; 99 is the highest that's still under the 9900 ceiling.
        assertEquals(PortalQuality(99, 9900, belowMin = false), pickPortalQuality(9800, 9900, linear))
    }

    @Test
    fun floorOutOfReachIsFlaggedForPadding() {
        assertEquals(PortalQuality(100, 10_000, belowMin = true), pickPortalQuality(20_000, 50_000, linear))
    }

    @Test
    fun padReachesTheTargetAndKeepsTheImage() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())
        val padded = padJpeg(jpeg, 100)
        assertEquals(100, padded.size)
        assertEquals(0xFF.toByte(), padded[2])
        assertEquals(0xFE.toByte(), padded[3])
        // Length counts itself: 100 - 7 bytes short, minus the 4-byte marker + length = 89 payload.
        assertEquals(91, (padded[4].toInt() and 0xFF shl 8) or (padded[5].toInt() and 0xFF))
        assertArrayEquals(jpeg.copyOfRange(2, jpeg.size), padded.copyOfRange(padded.size - 5, padded.size))
    }

    @Test
    fun padTargetClearsTheFloorButNotTheCeiling() {
        assertEquals(11_264L, portalPadTarget(10_240, 20_000))
        assertEquals(10_500L, portalPadTarget(10_240, 10_500))
        assertEquals(11_264L, portalPadTarget(10_240, null))
    }

    @Test
    fun padSmallShortfallStillAddsAWholeSegment() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
        assertEquals(8, padJpeg(jpeg, 6).size)
        assertSame(jpeg, padJpeg(jpeg, 4))
    }

    @Test
    fun padLargeShortfallSplitsIntoSegments() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
        val padded = padJpeg(jpeg, 200_000)
        assertTrue(padded.size >= 200_000)
        assertTrue(padded.size < 200_008)
    }

    @Test
    fun cropIsTheLargestBoxAtFullScale() {
        // A 4:3 landscape photo cropped to a square: full height, centred.
        val c = fitCrop(400, 300, 1f, 1f, 0.5f, 0.5f)
        assertEquals(CropFrac(0.125f, 0f, 0.875f, 1f), c)
    }

    @Test
    fun cropStaysInsideTheImage() {
        val c = fitCrop(400, 300, 1f, 0.5f, 0f, 1f)
        assertEquals(0f, c.left, 1e-6f)
        assertEquals(1f, c.bottom, 1e-6f)
        assertEquals(0.375f, c.right, 1e-6f)
        assertEquals(0.5f, c.top, 1e-6f)
    }

    @Test
    fun customPresetValidation() {
        assertNull(portalPresetError(200, 230, 20, 50))
        assertNull(portalPresetError(200, 230, null, null))
        assertNotNull(portalPresetError(null, 230, null, null))
        assertNotNull(portalPresetError(20, 230, null, null))
        assertNotNull(portalPresetError(200, 230, 0, null))
        // 50 × 1024 is over 50 × 1000.
        assertNotNull(portalPresetError(200, 230, 50, 50))
        assertNull(portalPresetError(200, 230, 48, 50))
    }

    @Test
    fun customPresetsRoundTrip() {
        val presets = listOf(
            PortalPreset("My | exam", 300, 400, 10, 40, custom = true),
            PortalPreset("No limit", 600, 600, custom = true)
        )
        val decoded = decodeCustomPresets(encodeCustomPresets(presets))
        assertEquals(listOf(presets[0].copy(name = "My  exam"), presets[1]), decoded)
    }

    @Test
    fun badSavedLinesAreSkipped() {
        val text = "ok|200|200||\nbroken|x|200||\n|200|200||\ntoo|few\nbig|9000|200||"
        assertEquals(listOf(PortalPreset("ok", 200, 200, custom = true)), decodeCustomPresets(text))
        assertEquals(emptyList<PortalPreset>(), decodeCustomPresets(null))
    }

    @Test
    fun slug() {
        assertEquals("ssc_photo", portalSlug("SSC photo"))
        assertEquals("photo", portalSlug("!!"))
    }
}
