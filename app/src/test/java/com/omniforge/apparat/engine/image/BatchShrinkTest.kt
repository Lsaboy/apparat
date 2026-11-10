package com.omniforge.apparat.engine.image

import org.junit.Assert.assertEquals
import org.junit.Test

class BatchShrinkTest {

    @Test
    fun namesKeepTheOriginalBaseAndAreAlwaysJpeg() {
        assertEquals(
            listOf("IMG_1_shrunk.jpg", "scan_shrunk.jpg", "photo_shrunk.jpg"),
            batchShrinkSaveNames(listOf("IMG_1.png", "scan.jpeg", null))
        )
    }

    @Test
    fun duplicateNamesGetANumber() {
        assertEquals(
            listOf("IMG_0001_shrunk.jpg", "IMG_0001_shrunk (2).jpg", "img_0001_shrunk (3).jpg"),
            batchShrinkSaveNames(listOf("IMG_0001.jpg", "IMG_0001.jpg", "img_0001.JPG"))
        )
    }

    @Test
    fun blankNamesFallBackToPhoto() {
        assertEquals(listOf("photo_shrunk.jpg", "photo_shrunk (2).jpg"), batchShrinkSaveNames(listOf("", " .jpg")))
    }

    @Test
    fun convertNamesTakeTheNewExtension() {
        assertEquals(
            listOf("IMG_4902_converted.png", "IMG_4902_converted (2).png", "photo_converted.png"),
            batchSaveNames(listOf("IMG_4902.HEIC", "IMG_4902.heic", null), "_converted", "png")
        )
    }

    @Test
    fun summaryWhenEverythingFits() {
        assertEquals("All 4 photos are under 100 KB.", batchShrinkSummary(4, 0, 0, 100))
        assertEquals("The photo is under 50 KB.", batchShrinkSummary(1, 0, 0, 50))
    }

    @Test
    fun summaryNamesWhatWentWrong() {
        assertEquals("3 photos under 20 KB, 1 photo couldn't get that small.", batchShrinkSummary(3, 1, 0, 20))
        assertEquals(
            "1 photo under 20 KB, 2 photos couldn't get that small, 1 photo couldn't be read.",
            batchShrinkSummary(1, 2, 1, 20)
        )
        assertEquals("2 photos couldn't be read.", batchShrinkSummary(0, 0, 2, 20))
    }
}
