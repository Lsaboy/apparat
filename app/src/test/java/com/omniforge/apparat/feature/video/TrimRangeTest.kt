package com.omniforge.apparat.feature.video

import org.junit.Assert.assertEquals
import org.junit.Test

class TrimRangeTest {

    @Test
    fun fieldTextDropsTrailingZero() {
        assertEquals("3", trimFieldText(3f))
        assertEquals("12.5", trimFieldText(12.5f))
        assertEquals("0.1", trimFieldText(0.0999995f))
        assertEquals("7.3", trimFieldText(7.26f))
    }

    @Test
    fun sliderFollowsFieldsAndClamps() {
        assertEquals(5f..15f, trimSliderRange("5", "10", 38f))
        // Runs past the end: clamped.
        assertEquals(30f..38f, trimSliderRange("30", "10", 38f))
        // Start past the end: pinned to the end.
        assertEquals(38f..38f, trimSliderRange("50", "10", 38f))
        // Half-typed fields fall back instead of throwing.
        assertEquals(0f..38f, trimSliderRange("", "", 38f))
        assertEquals(4f..38f, trimSliderRange("4", "-", 38f))
        assertEquals(0f..0f, trimSliderRange("5", "10", 0f))
    }

    @Test
    fun sliderWritesBackStartAndDuration() {
        assertEquals("5.2" to "9.8", trimFieldsFor(5.23f..15.01f, 38f))
        assertEquals("0" to "38", trimFieldsFor(0f..38f, 38f))
    }

    @Test
    fun handlesPushedTogetherKeepAMinimumGap() {
        assertEquals("10" to "0.1", trimFieldsFor(10f..10f, 38f))
        // At the very end the start gives way instead.
        assertEquals("37.9" to "0.1", trimFieldsFor(38f..38f, 38f))
    }

    @Test
    fun thumbnailsSitInTheMiddleOfEachSlice() {
        assertEquals(listOf(1_000_000L, 3_000_000L, 5_000_000L), trimThumbnailTimesUs(6f, 3))
        assertEquals(TRIM_THUMBNAIL_COUNT, trimThumbnailTimesUs(38f).size)
        assertEquals(emptyList<Long>(), trimThumbnailTimesUs(0f))
    }

    @Test
    fun clock() {
        assertEquals("0:05.0", trimClock(5f))
        assertEquals("1:02.5", trimClock(62.5f))
        assertEquals("0:00.0", trimClock(-1f))
        assertEquals("0:59.9", trimClock(59.94f))
    }
}
