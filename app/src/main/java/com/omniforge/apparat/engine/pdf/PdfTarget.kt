package com.omniforge.apparat.engine.pdf

import com.omniforge.apparat.core.util.FileUtils

// Ladders and wording for Compress PDF's "target size" mode, kept apart from the engine so they
// can be unit-tested.

/** One attempt: images (or whole pages) at [dpi], JPEG [quality]. */
data class PdfTargetStep(val dpi: Float, val quality: Float)

/** Image re-compression, gentlest first; the first result under the limit wins. */
val PDF_TARGET_RECOMPRESS_LADDER = listOf(
    PdfTargetStep(150f, 0.6f),
    PdfTargetStep(120f, 0.5f),
    PdfTargetStep(100f, 0.4f),
    PdfTargetStep(72f, 0.35f)
)

/**
 * Last resort: every page rendered to a JPEG. Below 50 dpi small print stops being readable, so
 * the ladder ends there and the screen reports the smallest size it got.
 */
val PDF_TARGET_RASTER_LADDER = listOf(
    PdfTargetStep(150f, 0.6f),
    PdfTargetStep(110f, 0.5f),
    PdfTargetStep(90f, 0.45f),
    PdfTargetStep(72f, 0.4f),
    PdfTargetStep(60f, 0.35f),
    PdfTargetStep(50f, 0.3f)
)

/** Upload limits portals commonly ask for. 1 KB = 1000 bytes, the stricter reading. */
val PDF_TARGET_PRESETS_KB = listOf(500, 1000, 2000, 5000)

fun pdfTargetBytes(limitKb: Int): Long = limitKb * 1000L

/** "500 KB", "1 MB", "1.5 MB". */
fun pdfTargetLabel(limitKb: Int): String = when {
    limitKb < 1000 -> "$limitKb KB"
    limitKb % 1000 == 0 -> "${limitKb / 1000} MB"
    else -> "%.1f MB".format(limitKb / 1000.0).replace(".0 MB", " MB")
}

/**
 * Whether a raster step is worth rendering, given the last attempt came out at [lastBytes] at
 * [lastDpi]. Page JPEGs grow roughly with pixel count (dpi squared); a step predicted to land well
 * over the limit is skipped so a long PDF isn't rendered six times for nothing.
 */
fun pdfRasterStepWorthTrying(lastBytes: Long, lastDpi: Float, dpi: Float, targetBytes: Long): Boolean {
    val ratio = (dpi / lastDpi).toDouble()
    return lastBytes * ratio * ratio <= targetBytes * 1.5
}

/**
 * Whether a result is worth offering: at least 2% smaller than the original. A 139.5 → 139.1 KB
 * copy isn't a result, just a rewritten file.
 */
fun pdfTargetSavingWorthKeeping(originalBytes: Long, resultBytes: Long): Boolean =
    originalBytes <= 0L || resultBytes < originalBytes * 0.98

/** The words [pdfTargetMessage] is built from; the screen passes them in the app's language. */
class PdfTargetWords(
    val under: (label: String, sizes: String) -> String = { label, sizes -> "Under $label: $sizes." },
    val missed: (label: String, sizes: String) -> String = { label, sizes -> "Couldn't get under $label. Smallest possible: $sizes." },
    val rasterized: String = "Pages were saved as pictures, so text can't be selected or searched.",
    val noPassword: String = "The copy has no password.",
    val passwordKept: String = "Original password kept."
)

/** The line shown on the result card. */
fun pdfTargetMessage(
    originalBytes: Long,
    resultBytes: Long,
    limitKb: Int,
    fits: Boolean,
    rasterized: Boolean,
    hadPassword: Boolean,
    words: PdfTargetWords = PdfTargetWords()
): String {
    val sizes = "${FileUtils.formatFileSize(originalBytes)} → ${FileUtils.formatFileSize(resultBytes)}"
    val head = if (fits) words.under(pdfTargetLabel(limitKb), sizes) else words.missed(pdfTargetLabel(limitKb), sizes)
    val notes = buildList {
        if (rasterized) add(words.rasterized)
        if (hadPassword) add(if (rasterized) words.noPassword else words.passwordKept)
    }
    return (listOf(head) + notes).joinToString(" ")
}
