package com.omniforge.apparat.feature.video

import java.util.Locale
import kotlin.math.roundToInt

// Range math for the Trim screen's slider and preview, kept out of the composables so it can be
// unit-tested. The text fields stay the source of truth; the slider reads from them and writes
// back to them.

/** Frames along the timeline under the slider. */
const val TRIM_THUMBNAIL_COUNT = 10

/** The slider snaps to tenths of a second, the same precision the text fields show. */
fun roundToTenth(sec: Float): Float = (sec * 10f).roundToInt() / 10f

/** "12.5", "3" (no trailing ".0", so the fields read like what people type). */
fun trimFieldText(sec: Float): String {
    val rounded = roundToTenth(sec)
    return if (rounded % 1f == 0f) rounded.toInt().toString() else "%.1f".format(Locale.US, rounded)
}

/**
 * The slider position for what the fields say, clamped to the video so a half-typed or
 * out-of-range value never throws. Falls back to the whole video when the start isn't a number.
 */
fun trimSliderRange(startText: String, durationText: String, totalSec: Float): ClosedFloatingPointRange<Float> {
    if (totalSec <= 0f) return 0f..0f
    val start = (startText.toFloatOrNull() ?: 0f).coerceIn(0f, totalSec)
    val duration = durationText.toFloatOrNull()?.takeIf { it > 0f } ?: (totalSec - start)
    val end = (start + duration).coerceIn(start, totalSec)
    return start..end
}

/** Shortest clip the slider allows; a zero-length trim would fail anyway. */
const val TRIM_MIN_SEC = 0.1f

/**
 * What the fields should say after the slider moves to [range]: (start, duration). Handles pushed
 * together keep [TRIM_MIN_SEC] between them without running past the end of the video.
 */
fun trimFieldsFor(range: ClosedFloatingPointRange<Float>, totalSec: Float): Pair<String, String> {
    var start = roundToTenth(range.start)
    var end = roundToTenth(range.endInclusive)
    if (end - start < TRIM_MIN_SEC) {
        if (start + TRIM_MIN_SEC <= totalSec) end = start + TRIM_MIN_SEC
        else start = (end - TRIM_MIN_SEC).coerceAtLeast(0f)
    }
    return trimFieldText(start) to trimFieldText(end - start)
}

/** Times (µs) for the thumbnail strip: the middle of each of [count] equal slices. */
fun trimThumbnailTimesUs(totalSec: Float, count: Int = TRIM_THUMBNAIL_COUNT): List<Long> {
    if (totalSec <= 0f || count <= 0) return emptyList()
    val slice = totalSec / count
    return List(count) { i -> ((i + 0.5f) * slice * 1_000_000L).toLong() }
}

/** "0:05.0", "1:02.5" for the labels under the preview. */
fun trimClock(sec: Float): String {
    val tenths = (sec.coerceAtLeast(0f) * 10f).roundToInt()
    val minutes = tenths / 600
    val seconds = (tenths % 600) / 10
    return "%d:%02d.%d".format(Locale.US, minutes, seconds, tenths % 10)
}
