package com.omniforge.apparat.engine.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTargetTest {

    @Test
    fun laddersGetSmallerAtEveryStep() {
        for (ladder in listOf(PDF_TARGET_RECOMPRESS_LADDER, PDF_TARGET_RASTER_LADDER)) {
            ladder.zipWithNext().forEach { (a, b) ->
                assertTrue(b.dpi < a.dpi)
                assertTrue(b.quality <= a.quality)
            }
        }
        assertEquals(PdfTargetStep(150f, 0.6f), PDF_TARGET_RECOMPRESS_LADDER.first())
        assertEquals(PdfTargetStep(72f, 0.35f), PDF_TARGET_RECOMPRESS_LADDER.last())
    }

    @Test
    fun labelsAndBytes() {
        assertEquals(listOf("500 KB", "1 MB", "2 MB", "5 MB"), PDF_TARGET_PRESETS_KB.map(::pdfTargetLabel))
        assertEquals("1.5 MB", pdfTargetLabel(1500))
        assertEquals("300 KB", pdfTargetLabel(300))
        assertEquals(2_000_000L, pdfTargetBytes(2000))
    }

    @Test
    fun rasterStepsPredictedFarOverTheLimitAreSkipped() {
        // 8 MB at 150 dpi: 110 dpi predicts ~4.3 MB, far over 1 MB.
        assertFalse(pdfRasterStepWorthTrying(8_000_000, 150f, 110f, 1_000_000))
        // 8 MB at 150 dpi: 50 dpi predicts ~0.9 MB, worth a try.
        assertTrue(pdfRasterStepWorthTrying(8_000_000, 150f, 50f, 1_000_000))
        // Close calls are tried: 1.4 MB at 110 predicts ~0.94 MB at 90.
        assertTrue(pdfRasterStepWorthTrying(1_400_000, 110f, 90f, 1_000_000))
    }

    @Test
    fun negligibleSavingsAreNotKept() {
        assertFalse(pdfTargetSavingWorthKeeping(142_848, 142_431))
        assertFalse(pdfTargetSavingWorthKeeping(1_000_000, 1_200_000))
        assertTrue(pdfTargetSavingWorthKeeping(1_000_000, 970_000))
        // Unknown original size: keep it.
        assertTrue(pdfTargetSavingWorthKeeping(0, 970_000))
    }

    @Test
    fun messages() {
        assertEquals(
            "Under 2 MB: 13 MB → 1.5 MB.",
            pdfTargetMessage(13L * 1024 * 1024, 1536L * 1024, 2000, fits = true, rasterized = false, hadPassword = false)
        )
        assertEquals(
            "Under 1 MB: 5 MB → 800 KB. Pages were saved as pictures, so text can't be selected or searched. " +
                "The copy has no password.",
            pdfTargetMessage(5L * 1024 * 1024, 800L * 1024, 1000, fits = true, rasterized = true, hadPassword = true)
        )
        assertEquals(
            "Couldn't get under 500 KB. Smallest possible: 5 MB → 700 KB. Original password kept.",
            pdfTargetMessage(5L * 1024 * 1024, 700L * 1024, 500, fits = false, rasterized = false, hadPassword = true)
        )
    }
}
