package com.omniforge.apparat.engine.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoTargetSizeTest {

    private val mb = 1024L * 1024

    @Test
    fun `planned bitrate keeps the whole file under the target`() {
        val durationMs = 60_000L
        val audio = 128_000
        val plan = VideoTargetSize.plan(16 * mb, durationMs, audio)!!
        val predictedBytes = (plan.videoBitrate + audio) * (durationMs / 1000.0) / 8
        assertTrue("predicted $predictedBytes", predictedBytes <= 16 * mb)
        assertTrue("uses most of the budget", predictedBytes >= 16 * mb * 0.85)
    }

    @Test
    fun `resolution follows the bitrate the target allows`() {
        // A minute in 16 MB is about 1.9 Mbps: 480p. Half a minute doubles it: 720p.
        assertEquals(480, VideoTargetSize.plan(16 * mb, 60_000, 128_000)!!.shortSide)
        assertEquals(720, VideoTargetSize.plan(16 * mb, 30_000, 128_000)!!.shortSide)
    }

    @Test
    fun `long clip in a small target drops to 360p`() {
        val plan = VideoTargetSize.plan(16 * mb, 5 * 60_000, 128_000)!!
        assertEquals(360, plan.shortSide)
        assertTrue(plan.videoBitrate >= VideoTargetSize.MIN_VIDEO_BITRATE)
    }

    @Test
    fun `clip too long for the target returns null`() {
        assertNull(VideoTargetSize.plan(5 * mb, 30 * 60_000, 128_000))
    }

    @Test
    fun `minimum bytes is the edge of what plan accepts`() {
        val durationMs = 20 * 60_000L
        val min = VideoTargetSize.minimumBytes(durationMs, 128_000)
        assertNotNull(VideoTargetSize.plan(min, durationMs, 128_000))
        assertNull(VideoTargetSize.plan(min - 50_000, durationMs, 128_000))
    }

    @Test
    fun `short clip with a big target is capped`() {
        val plan = VideoTargetSize.plan(500 * mb, 5_000, 128_000)!!
        assertEquals(20_000_000, plan.videoBitrate)
        assertEquals(1080, plan.shortSide)
    }

    @Test
    fun `zero duration or size gives no plan`() {
        assertNull(VideoTargetSize.plan(16 * mb, 0, 128_000))
        assertNull(VideoTargetSize.plan(0, 60_000, 128_000))
    }

    @Test
    fun `retry bitrate scales down by the overshoot`() {
        val next = VideoTargetSize.retryBitrate(2_000_000, targetBytes = 10 * mb, actualBytes = 12 * mb)
        assertTrue(next < 2_000_000 * 10 / 12)
        assertTrue(next > 1_400_000)
    }
}
