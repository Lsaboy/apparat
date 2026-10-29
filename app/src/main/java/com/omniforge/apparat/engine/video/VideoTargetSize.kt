package com.omniforge.apparat.engine.video

import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Works out the video bitrate and output size that make a clip land under a target file size.
 * Audio is copied as-is, so its bitrate comes off the budget first. Pure maths, no Android calls.
 */
object VideoTargetSize {

    /** Below this the picture falls apart; the clip is too long for the target. */
    const val MIN_VIDEO_BITRATE = 150_000

    /** Used when the audio track doesn't report its bitrate. */
    const val DEFAULT_AUDIO_BITRATE = 128_000

    /** No point spending more than this; the source bitrate caps it again later. */
    private const val MAX_VIDEO_BITRATE = 20_000_000

    /** Leaves room for MP4 headers and encoder overshoot. */
    private const val SAFETY = 0.92

    data class Plan(val videoBitrate: Int, val shortSide: Int)

    /** Returns null when even [MIN_VIDEO_BITRATE] would not fit [targetBytes]. */
    fun plan(targetBytes: Long, durationMs: Long, audioBitrate: Int): Plan? {
        if (targetBytes <= 0 || durationMs <= 0) return null
        val seconds = durationMs / 1000.0
        val budgetBits = targetBytes * 8 * SAFETY - audioBitrate.coerceAtLeast(0) * seconds
        val videoBitrate = min(budgetBits / seconds, MAX_VIDEO_BITRATE.toDouble()).roundToInt()
        if (videoBitrate < MIN_VIDEO_BITRATE) return null
        return Plan(videoBitrate, shortSideFor(videoBitrate))
    }

    /** The smallest target, in bytes, that [plan] accepts for this clip. */
    fun minimumBytes(durationMs: Long, audioBitrate: Int): Long {
        val seconds = durationMs / 1000.0
        val bits = (MIN_VIDEO_BITRATE + audioBitrate.coerceAtLeast(0)) * seconds / SAFETY
        return (bits / 8).toLong() + 1
    }

    /** Bitrate for a second attempt after the first one came out at [actualBytes]. */
    fun retryBitrate(previousBitrate: Int, targetBytes: Long, actualBytes: Long): Int {
        val ratio = targetBytes.toDouble() / actualBytes
        return (previousBitrate * ratio * 0.95).roundToInt().coerceAtLeast(MIN_VIDEO_BITRATE)
    }

    /** Pick the resolution the bitrate can carry without turning to mush. */
    fun shortSideFor(videoBitrate: Int): Int = when {
        videoBitrate >= 5_000_000 -> 1080
        videoBitrate >= 2_500_000 -> 720
        videoBitrate >= 1_000_000 -> 480
        else -> 360
    }
}
