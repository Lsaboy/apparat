package com.omniforge.apparat.engine.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageStitcherTest {

    @Test
    fun testVerticalStitchScalingAndSpacing() {
        // Two images: 1000x500 and 2000x1000. Target width = 2000.
        // Scaled heights: 1000 and 1000. Spacing: 20 -> total height = 2020.
        val plan = ImageStitcher.computeStitchPlan(
            sizes = listOf(1000 to 500, 2000 to 1000),
            layout = StitchLayout.VERTICAL,
            spacingPx = 20
        )
        assertEquals(2000, plan.outputWidth)
        assertEquals(2020, plan.outputHeight)
        assertEquals(0, plan.rects[0].top)
        assertEquals(1020, plan.rects[1].top)
        assertEquals(2000, plan.rects[0].width)
        assertEquals(1000, plan.rects[1].height)
    }

    @Test
    fun testHorizontalStitchScalingAndSpacing() {
        // Two images: 500x1000 and 1000x2000. Target height = 2000.
        // Scaled widths: 1000 and 1000. Spacing: 16 -> total width = 2016.
        val plan = ImageStitcher.computeStitchPlan(
            sizes = listOf(500 to 1000, 1000 to 2000),
            layout = StitchLayout.HORIZONTAL,
            spacingPx = 16
        )
        assertEquals(2016, plan.outputWidth)
        assertEquals(2000, plan.outputHeight)
        assertEquals(0, plan.rects[0].left)
        assertEquals(1016, plan.rects[1].left)
    }

    @Test
    fun testGridLayoutOddCountAndBudgetCap() {
        val plan = ImageStitcher.computeStitchPlan(
            sizes = listOf(1000 to 1000, 1000 to 2000, 1000 to 1000),
            layout = StitchLayout.GRID,
            spacingPx = 10,
            maxOutputPixels = 2_000_000L
        )
        assertEquals(3, plan.rects.size)
        assertTrue(plan.outputWidth.toLong() * plan.outputHeight <= 2_000_000L)
        // Row 0 has images 0 and 1; image 0 should be vertically centered in row 0
        assertTrue(plan.rects[0].top > 0)
        assertEquals(0, plan.rects[1].top)
    }
}
