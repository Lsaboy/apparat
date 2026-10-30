package com.omniforge.apparat.engine.image

import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

// The maths behind Scan Document: the crop corners, the size of the straightened page, and the
// shadow removal. Kept free of Android types so it can be unit-tested; ImageEngine does the
// decoding, the perspective warp and the JPEG.

enum class ScanMode { BLACK_WHITE, GRAY, COLOR }

/** A point as a fraction of the photo's width and height, so 0..1 on both axes. */
data class ScanPoint(val x: Float, val y: Float)

object DocScan {

    /** The whole photo: top-left, top-right, bottom-right, bottom-left. */
    val FULL_PAGE = listOf(ScanPoint(0f, 0f), ScanPoint(1f, 0f), ScanPoint(1f, 1f), ScanPoint(0f, 1f))

    /** The straightened page is capped at about 12 MP, which is plenty for an A4 page at 300 dpi. */
    const val MAX_OUTPUT_PIXELS = 12_000_000L

    /** Smallest crop allowed, as a fraction of the photo, so a stray drag can't make a 3-pixel page. */
    const val MIN_AREA = 0.01f

    /** Twice the signed area of the quad [c] (in the photo's own fractions). */
    private fun doubleArea(c: List<ScanPoint>): Float {
        var sum = 0f
        for (i in c.indices) {
            val a = c[i]
            val b = c[(i + 1) % c.size]
            sum += a.x * b.y - b.x * a.y
        }
        return sum
    }

    /** Area of [corners] as a fraction of the photo. */
    fun area(corners: List<ScanPoint>): Float = kotlin.math.abs(doubleArea(corners)) / 2f

    /**
     * True when [corners] (TL, TR, BR, BL) make a convex four-sided shape that turns the same way as
     * the photo, so the page isn't flipped or twisted, and isn't too small to be a page.
     */
    fun isValidQuad(corners: List<ScanPoint>): Boolean {
        if (corners.size != 4) return false
        for (i in 0 until 4) {
            val a = corners[i]
            val b = corners[(i + 1) % 4]
            val c = corners[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            // Clockwise on screen (y grows downwards) means every turn is positive.
            if (cross <= 0f) return false
        }
        return area(corners) >= MIN_AREA
    }

    /**
     * Pixel size of the straightened page cut from a [photoWidth] x [photoHeight] photo: the longer
     * of each pair of opposite edges, shrunk to fit [maxPixels].
     */
    fun outputSize(
        corners: List<ScanPoint>,
        photoWidth: Int,
        photoHeight: Int,
        maxPixels: Long = MAX_OUTPUT_PIXELS
    ): Pair<Int, Int> {
        fun edge(a: ScanPoint, b: ScanPoint) =
            hypot(((a.x - b.x) * photoWidth).toDouble(), ((a.y - b.y) * photoHeight).toDouble())
        val (tl, tr, br, bl) = corners
        var w = maxOf(edge(tl, tr), edge(bl, br))
        var h = maxOf(edge(tl, bl), edge(tr, br))
        if (w * h > maxPixels) {
            val s = sqrt(maxPixels / (w * h))
            w *= s
            h *= s
        }
        return w.roundToInt().coerceAtLeast(1) to h.roundToInt().coerceAtLeast(1)
    }

    /** Brightness 0..255 of an ARGB colour, weighted the way the eye sees it. */
    fun luminance(argb: Int): Int =
        ((argb shr 16 and 0xFF) * 77 + (argb shr 8 and 0xFF) * 150 + (argb and 0xFF) * 29) shr 8

    /**
     * Bradley's adaptive threshold: a pixel is ink when it's more than [percent]% darker than the
     * paper around it, so a shadow across the page doesn't turn the whole shaded part black.
     */
    fun bwPixel(value: Int, localMean: Int, percent: Int): Int =
        if (value * 100 < localMean * (100 - percent)) 0 else 255

    /**
     * Divides out the paper's own brightness, so shaded paper comes out as white as lit paper, then
     * darkens the ink by [gain] (1 = just flatten).
     */
    fun flattenPixel(value: Int, localMean: Int, gain: Float): Int {
        val ratio = value.toFloat() / localMean.coerceAtLeast(1)
        return (255f * (1f - (1f - ratio) * gain)).roundToInt().coerceIn(0, 255)
    }

    /** Ink threshold for black and white, from a 0..1 strength. */
    fun thresholdPercent(strength: Float): Int = (5 + 20 * strength.coerceIn(0f, 1f)).roundToInt()

    /** Ink darkening for grey and colour, from a 0..1 strength. */
    fun gainFor(strength: Float): Float = 1f + 3f * strength.coerceIn(0f, 1f)

    /** Half the side of the square the paper's brightness is measured over: 1/16 of the longer side. */
    fun windowRadius(width: Int, height: Int): Int = (maxOf(width, height) / 16).coerceAtLeast(2)

    /**
     * Cleans up a [width] x [height] page row by row. [readRow] fills an IntArray of ARGB pixels for
     * a row and [writeRow] takes the cleaned row back; each row is read before it's written, and
     * rows are written in order, so both can work on the same bitmap.
     *
     * The paper's brightness around each pixel is the mean over a square window. It's kept as running
     * column sums plus a sliding sum along the row, the same numbers an integral image gives, but it
     * only needs the rows in the window instead of a 64-bit sum for every pixel.
     */
    fun clean(
        width: Int,
        height: Int,
        mode: ScanMode,
        strength: Float,
        readRow: (y: Int, row: IntArray) -> Unit,
        writeRow: (y: Int, row: IntArray) -> Unit,
        onProgress: (Float) -> Unit = {}
    ) {
        val r = windowRadius(width, height)
        // Colour keeps a mean per channel, so tinted paper comes out white instead of its tint
        // being darkened along with the ink. The others only need brightness.
        val channels = if (mode == ScanMode.COLOR) 3 else 1
        val n = width * channels
        val ringSize = 2 * r + 2
        val ring = Array(minOf(ringSize, height)) { ByteArray(n) }
        val colSum = IntArray(n)
        val prefix = LongArray(n + channels)
        val row = IntArray(width)
        val percent = thresholdPercent(strength)
        val gain = gainFor(strength)

        fun sample(c: Int, ch: Int): Int = if (channels == 1) luminance(c) else c shr (16 - 8 * ch) and 0xFF

        fun load(y: Int) {
            readRow(y, row)
            val buf = ring[y % ring.size]
            for (x in 0 until width) for (ch in 0 until channels) {
                val v = sample(row[x], ch)
                val i = x * channels + ch
                buf[i] = v.toByte()
                colSum[i] += v
            }
        }

        // Rows 0..r are in the window for the first output row.
        for (y in 0..minOf(r, height - 1)) load(y)
        var top = 0
        var bottom = minOf(r, height - 1)

        for (y in 0 until height) {
            val wantTop = maxOf(0, y - r)
            val wantBottom = minOf(height - 1, y + r)
            while (bottom < wantBottom) load(++bottom)
            while (top < wantTop) {
                val old = ring[top % ring.size]
                for (i in 0 until n) colSum[i] -= old[i].toInt() and 0xFF
                top++
            }
            // prefix[(x + 1) * channels + ch] is the sum of columns 0..x of channel ch.
            for (i in 0 until n) prefix[i + channels] = prefix[i] + colSum[i]
            val rows = bottom - top + 1

            readRow(y, row)
            for (x in 0 until width) {
                val x0 = maxOf(0, x - r)
                val x1 = minOf(width - 1, x + r)
                val count = (x1 - x0 + 1).toLong() * rows
                fun mean(ch: Int) =
                    ((prefix[(x1 + 1) * channels + ch] - prefix[x0 * channels + ch]) / count).toInt()
                val c = row[x]
                row[x] = when (mode) {
                    ScanMode.BLACK_WHITE -> grey(bwPixel(luminance(c), mean(0), percent))
                    ScanMode.GRAY -> grey(flattenPixel(luminance(c), mean(0), gain))
                    ScanMode.COLOR -> (0xFF shl 24) or
                        (flattenPixel(c shr 16 and 0xFF, mean(0), gain) shl 16) or
                        (flattenPixel(c shr 8 and 0xFF, mean(1), gain) shl 8) or
                        flattenPixel(c and 0xFF, mean(2), gain)
                }
            }
            writeRow(y, row)
            if (y % 64 == 0) onProgress(y.toFloat() / height)
        }
    }

    private fun grey(v: Int): Int = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
}
