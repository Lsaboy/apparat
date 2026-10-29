package com.omniforge.apparat.engine.image

import android.content.Context
import kotlin.math.max
import kotlin.math.min

// Exam and KYC portal photo specs, plus the pure helpers behind the Portal Photo Maker: the crop
// frame, the JPEG quality search and the filler that brings a too-small file up to a minimum.
// Kept free of Android types (except the store at the bottom) so they can be unit-tested.

/**
 * One portal's requirement: exact pixel size and an optional KB range.
 * [minKb]/[maxKb] are what the notice says; see [maxBytes] and [minBytes] for how they're read.
 */
data class PortalPreset(
    val name: String,
    val widthPx: Int,
    val heightPx: Int,
    val minKb: Int? = null,
    val maxKb: Int? = null,
    val custom: Boolean = false
) {
    val aspect: Float get() = widthPx.toFloat() / heightPx

    /** Portals disagree on 1000 or 1024 bytes a KB, so the ceiling uses the stricter 1000. */
    val maxBytes: Long? get() = maxKb?.let { it * 1000L }

    /** ...and the floor uses the stricter 1024. */
    val minBytes: Long? get() = minKb?.let { it * 1024L }

    /** "200 × 230 px · 20–50 KB" for chips and result messages. */
    val summary: String get() = "$widthPx × $heightPx px" + (kbRangeText()?.let { " · $it" } ?: "")

    fun kbRangeText(): String? = when {
        minKb != null && maxKb != null -> "$minKb–$maxKb KB"
        maxKb != null -> "under $maxKb KB"
        minKb != null -> "over $minKb KB"
        else -> null
    }
}

/**
 * Specs from the official notices as of Oct 2026. They change between notices, so the screen tells
 * people to check the one they're applying under. Aadhaar is missing on purpose: its photo is taken
 * at the enrolment centre.
 */
val BUILT_IN_PORTAL_PRESETS = listOf(
    // 35 × 45 mm at 300 DPI.
    PortalPreset("Passport", 413, 531),
    PortalPreset("PAN photo", 197, 276, maxKb = 20),
    PortalPreset("PAN signature", 354, 157, maxKb = 10),
    PortalPreset("SSC photo", 350, 450, minKb = 20, maxKb = 50),
    PortalPreset("SSC signature", 400, 200, minKb = 10, maxKb = 20),
    PortalPreset("UPSC photo", 550, 550, minKb = 20, maxKb = 200),
    PortalPreset("UPSC signature", 350, 150, minKb = 20, maxKb = 100),
    PortalPreset("IBPS photo", 200, 230, minKb = 20, maxKb = 50),
    PortalPreset("IBPS signature", 140, 60, minKb = 10, maxKb = 20),
    PortalPreset("IBPS thumb", 240, 240, minKb = 20, maxKb = 50),
    PortalPreset("IBPS declaration", 800, 400, minKb = 50, maxKb = 100)
)

const val PORTAL_MIN_SIDE_PX = 50
const val PORTAL_MAX_SIDE_PX = 4000
const val PORTAL_MAX_KB = 5000

/**
 * Why a custom preset can't be saved, or null when it can. Blank KB fields mean "no limit".
 */
fun portalPresetError(widthPx: Int?, heightPx: Int?, minKb: Int?, maxKb: Int?): String? {
    val sides = PORTAL_MIN_SIDE_PX..PORTAL_MAX_SIDE_PX
    if (widthPx == null || widthPx !in sides || heightPx == null || heightPx !in sides) {
        return "Width and height must be $PORTAL_MIN_SIDE_PX–$PORTAL_MAX_SIDE_PX px"
    }
    if (minKb != null && minKb !in 1..PORTAL_MAX_KB || maxKb != null && maxKb !in 1..PORTAL_MAX_KB) {
        return "Sizes must be 1–$PORTAL_MAX_KB KB"
    }
    if (minKb != null && maxKb != null && minKb * 1024L > maxKb * 1000L) {
        return "The minimum must be below the maximum"
    }
    return null
}

/** The JPEG quality picked for a preset, its size, and whether it's still under the minimum. */
data class PortalQuality(val quality: Int, val bytes: Long, val belowMin: Boolean)

/** Quality used when there's no ceiling: high, but not 100, which doubles the size for nothing. */
const val PORTAL_DEFAULT_QUALITY = 95

/**
 * Picks the JPEG quality for a fixed-size photo. [measure] returns the encoded size at a quality.
 *
 * With a ceiling: the highest quality in 5..95 that fits under it, or null when even 5 doesn't.
 * If that lands under the floor, it tries higher (up to 100) for the best quality that fits both;
 * when nothing reaches the floor, [PortalQuality.belowMin] is set and the caller pads the file.
 */
fun pickPortalQuality(minBytes: Long?, maxBytes: Long?, measure: (Int) -> Long): PortalQuality? {
    val fits = if (maxBytes == null) {
        PORTAL_DEFAULT_QUALITY to measure(PORTAL_DEFAULT_QUALITY)
    } else {
        largestQualityUnder(5, PORTAL_DEFAULT_QUALITY, maxBytes, measure) ?: return null
    }
    var (quality, bytes) = fits
    if (minBytes != null && bytes < minBytes && quality < 100) {
        largestQualityUnder(quality + 1, 100, maxBytes ?: Long.MAX_VALUE, measure)?.let { (q, b) ->
            quality = q
            bytes = b
        }
    }
    return PortalQuality(quality, bytes, belowMin = minBytes != null && bytes < minBytes)
}

/** Binary search for the highest quality in [lo]..[hi] whose size is at most [limit]. */
private fun largestQualityUnder(lo: Int, hi: Int, limit: Long, measure: (Int) -> Long): Pair<Int, Long>? {
    var low = lo
    var high = hi
    var best: Pair<Int, Long>? = null
    while (low <= high) {
        val mid = (low + high) / 2
        val size = measure(mid)
        if (size <= limit) {
            best = mid to size
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return best
}

/**
 * What a too-small file gets padded up to: 1 KB over the floor, so a portal that wants "more than
 * 10 KB" takes it too, but never past the ceiling.
 */
fun portalPadTarget(minBytes: Long, maxBytes: Long?): Long = min(minBytes + 1024, maxBytes ?: Long.MAX_VALUE)

private const val JPEG_COM_MAX_PAYLOAD = 65533

/**
 * Brings [jpeg] up to at least [targetSize] bytes by adding comment (COM) segments right after the
 * start marker. Viewers skip them, so the picture is unchanged. A shortfall under 4 bytes still adds
 * one empty segment (4 bytes, the smallest there is). Returns [jpeg] as is when it's big enough.
 */
fun padJpeg(jpeg: ByteArray, targetSize: Long): ByteArray {
    require(jpeg.size >= 2 && jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte()) { "Not a JPEG" }
    var shortfall = targetSize - jpeg.size
    if (shortfall <= 0) return jpeg
    val out = java.io.ByteArrayOutputStream((jpeg.size + shortfall + 8).toInt())
    out.write(jpeg, 0, 2)
    while (shortfall > 0) {
        // Each segment is FF FE, a 2-byte length that counts itself, then the payload.
        val payload = min(JPEG_COM_MAX_PAYLOAD.toLong(), max(0L, shortfall - 4)).toInt()
        val length = payload + 2
        out.write(0xFF)
        out.write(0xFE)
        out.write(length shr 8)
        out.write(length and 0xFF)
        repeat(payload) { out.write(' '.code) }
        shortfall -= payload + 4
    }
    out.write(jpeg, 2, jpeg.size - 2)
    return out.toByteArray()
}

/** A crop as fractions of the image (0..1), so it holds at any decode size. */
data class CropFrac(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * The crop frame for an [imgW] × [imgH] image: the largest box with [aspect] (width / height)
 * that fits, times [scale] (0..1], centred on ([cx], [cy]) as fractions and kept inside the image.
 */
fun fitCrop(imgW: Int, imgH: Int, aspect: Float, scale: Float, cx: Float, cy: Float): CropFrac {
    val maxW = min(imgW.toFloat(), imgH * aspect)
    val w = maxW * scale.coerceIn(0.05f, 1f)
    val h = w / aspect
    val centreX = (cx * imgW).coerceIn(w / 2, imgW - w / 2)
    val centreY = (cy * imgH).coerceIn(h / 2, imgH - h / 2)
    return CropFrac(
        left = (centreX - w / 2) / imgW,
        top = (centreY - h / 2) / imgH,
        right = (centreX + w / 2) / imgW,
        bottom = (centreY + h / 2) / imgH
    )
}

/** "SSC photo" → "ssc_photo" for save names. */
fun portalSlug(name: String): String =
    name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "photo" }

/** Saved presets, one per line: `name|width|height|minKb|maxKb` (blank KB = no limit). */
fun encodeCustomPresets(presets: List<PortalPreset>): String =
    presets.joinToString("\n") { p ->
        val name = p.name.replace("|", "").replace("\n", " ").trim()
        listOf(name, p.widthPx, p.heightPx, p.minKb ?: "", p.maxKb ?: "").joinToString("|")
    }

/** Reads [encodeCustomPresets] back, skipping lines that don't parse or no longer validate. */
fun decodeCustomPresets(text: String?): List<PortalPreset> =
    text.orEmpty().lines().mapNotNull { line ->
        val parts = line.split("|")
        if (parts.size != 5 || parts[0].isBlank()) return@mapNotNull null
        val w = parts[1].toIntOrNull()
        val h = parts[2].toIntOrNull()
        val minKb = parts[3].takeIf { it.isNotEmpty() }?.let { it.toIntOrNull() ?: return@mapNotNull null }
        val maxKb = parts[4].takeIf { it.isNotEmpty() }?.let { it.toIntOrNull() ?: return@mapNotNull null }
        if (portalPresetError(w, h, minKb, maxKb) != null) return@mapNotNull null
        PortalPreset(parts[0], w!!, h!!, minKb, maxKb, custom = true)
    }

/** Custom presets people saved on this phone. */
class PortalPresetStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("portal_presets", Context.MODE_PRIVATE)

    fun load(): List<PortalPreset> = decodeCustomPresets(prefs.getString(KEY, null))

    fun save(presets: List<PortalPreset>) {
        prefs.edit().putString(KEY, encodeCustomPresets(presets)).apply()
    }

    private companion object {
        const val KEY = "custom"
    }
}
