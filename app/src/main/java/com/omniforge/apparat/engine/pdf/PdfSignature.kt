package com.omniforge.apparat.engine.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Layout and image cleanup for Sign PDF. Positions are fractions of the visible page (after /Rotate)
// measured from its top-left corner, the way the preview shows it, so the same numbers work for the
// on-screen page and for every page size in the file. Kept free of Android types (except the store
// at the bottom) so they can be unit-tested.

/** Narrowest and widest the signature can be, as a share of the page width. */
const val SIGN_MIN_WIDTH = 0.1f
const val SIGN_MAX_WIDTH = 0.6f
const val SIGN_DEFAULT_WIDTH = 0.3f

/** Where the signature goes: its centre and width as fractions of the visible page. */
data class SignPlacement(
    val pageIndex: Int,
    val centerX: Float = 0.7f,
    val centerY: Float = 0.85f,
    val widthFraction: Float = SIGN_DEFAULT_WIDTH,
    val everyPage: Boolean = false
)

/** The signature's box as fractions of the visible page, from its top-left corner. */
data class SignBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX: Float get() = (left + right) / 2
    val centerY: Float get() = (top + bottom) / 2
}

/**
 * The box for a signature [sigAspect] wide per unit high on a [pageW] × [pageH] page (any unit):
 * [widthFraction] of the page width, at most half the page high, centred on ([cx], [cy]) and kept
 * inside the page.
 */
fun placeSignature(pageW: Float, pageH: Float, sigAspect: Float, widthFraction: Float, cx: Float, cy: Float): SignBox {
    var w = pageW * widthFraction.coerceIn(SIGN_MIN_WIDTH, SIGN_MAX_WIDTH)
    var h = w / sigAspect
    if (h > pageH / 2) {
        h = pageH / 2
        w = h * sigAspect
    }
    val centreX = (cx * pageW).coerceIn(w / 2, pageW - w / 2)
    val centreY = (cy * pageH).coerceIn(h / 2, pageH - h / 2)
    return SignBox(
        left = (centreX - w / 2) / pageW,
        top = (centreY - h / 2) / pageH,
        right = (centreX + w / 2) / pageW,
        bottom = (centreY + h / 2) / pageH
    )
}

/** A rectangle in PDF visible space: origin bottom-left, in points. */
data class PdfRect(val x: Float, val y: Float, val width: Float, val height: Float)

/** [box] on a [visW] × [visH] point page, flipped to PDF's bottom-left origin. */
fun signBoxToPdf(box: SignBox, visW: Float, visH: Float): PdfRect =
    PdfRect(
        x = box.left * visW,
        y = (1 - box.bottom) * visH,
        width = (box.right - box.left) * visW,
        height = (box.bottom - box.top) * visH
    )

/** Today's date as it's written on Indian paperwork: 30/10/2026. */
fun signDateLabel(date: Date = Date()): String = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(date)

/** Font size for the date: a tenth of the signature's width, kept readable. */
fun signDateFontSize(signatureWidth: Float): Float = (signatureWidth / 10f).coerceIn(7f, 12f)

/**
 * Width of a [signDateLabel] date in Helvetica at [fontSize]: eight digits at 556 and two slashes
 * at 278 thousandths of an em. Lets the preview place the date without loading the PDF font.
 */
fun signDateTextWidth(fontSize: Float): Float = fontSize * (8 * 556 + 2 * 278) / 1000f

/**
 * Where the date's baseline starts, in PDF visible space: centred under the signature, or over it
 * when the signature sits on the bottom edge, and kept inside the page.
 */
fun signDateOrigin(rect: PdfRect, textWidth: Float, fontSize: Float, visW: Float, visH: Float): Pair<Float, Float> {
    val x = (rect.x + (rect.width - textWidth) / 2).coerceIn(0f, max(0f, visW - textWidth))
    val below = rect.y - fontSize * 1.1f
    val y = if (below >= fontSize * 0.3f) below else min(rect.y + rect.height + fontSize * 0.3f, visH - fontSize)
    return x to y
}

/** Ink bounds inside an image, inclusive. */
data class InkBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left + 1
    val height: Int get() = bottom - top + 1
}

/** Pixels whose alpha is above this count as ink when cropping. */
private const val INK_ALPHA = 40

/**
 * The smallest box holding every inked pixel of [argb] ([w] × [h], packed ARGB), grown by [pad]
 * pixels and kept inside the image; null when there's no ink at all.
 */
fun inkBounds(argb: IntArray, w: Int, h: Int, pad: Int = 0): InkBounds? {
    var left = w
    var top = h
    var right = -1
    var bottom = -1
    for (y in 0 until h) {
        val row = y * w
        for (x in 0 until w) {
            if ((argb[row + x] ushr 24) > INK_ALPHA) {
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
    }
    if (right < 0) return null
    return InkBounds(max(0, left - pad), max(0, top - pad), min(w - 1, right + pad), min(h - 1, bottom + pad))
}

/** A signature image ready to stamp: packed ARGB with the paper made transparent. */
class SignaturePixels(val argb: IntArray, val width: Int, val height: Int)

/**
 * Turns a photo of a signature on paper into ink on a transparent background, cropped to the ink.
 * The paper's brightness is read from the photo itself (most of it is paper), so a grey, shadowy
 * phone photo works as well as a scan. Returns null when no clear signature is found: a blank page,
 * or a photo that's mostly dark.
 */
fun cleanSignaturePhoto(argb: IntArray, w: Int, h: Int): SignaturePixels? {
    if (w <= 0 || h <= 0 || argb.size < w * h) return null
    val lum = IntArray(w * h) { i ->
        val p = argb[i]
        (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
    }
    // The 80th-percentile brightness is the paper, even with a few big strokes in the frame.
    val histogram = IntArray(256)
    lum.forEach { histogram[it]++ }
    var seen = 0
    var paper = 255
    for (level in 0..255) {
        seen += histogram[level]
        if (seen >= lum.size * 0.8) {
            paper = level
            break
        }
    }
    // Paper this dark means the photo isn't of a sheet of paper.
    if (paper < 90) return null
    val clear = paper - 25f
    val solid = paper - 85f
    val out = IntArray(w * h)
    var inked = 0
    for (i in out.indices) {
        val a = ((clear - lum[i]) / (clear - solid)).coerceIn(0f, 1f)
        if (a <= 0f) continue
        val alpha = (a * 255).roundToInt()
        if (alpha > INK_ALPHA) inked++
        out[i] = (alpha shl 24) or (argb[i] and 0xFFFFFF)
    }
    // Under 0.05% is specks; over 40% is shadows or a printed page, not a signature.
    if (inked < max(20, w * h / 2000) || inked > w * h * 0.4) return null
    val bounds = inkBounds(out, w, h, pad = max(2, max(w, h) / 100)) ?: return null
    return crop(out, w, bounds)
}

/** [argb] cut down to [bounds]; [w] is the source width. */
fun crop(argb: IntArray, w: Int, bounds: InkBounds): SignaturePixels {
    val cw = bounds.width
    val ch = bounds.height
    val out = IntArray(cw * ch)
    for (y in 0 until ch) {
        System.arraycopy(argb, (bounds.top + y) * w + bounds.left, out, y * cw, cw)
    }
    return SignaturePixels(out, cw, ch)
}

/** The one signature people keep on this phone, so they draw it once and reuse it. */
class SignatureStore(context: Context) {
    private val dir = File(context.applicationContext.filesDir, "signature")
    val file: File get() = File(dir, "signature.png")

    fun exists(): Boolean = file.exists()

    fun load(): Bitmap? = if (file.exists()) BitmapFactory.decodeFile(file.path) else null

    /** Saves [pixels] as a PNG with its transparency; replaces the old one. */
    fun save(pixels: SignaturePixels) {
        val bitmap = Bitmap.createBitmap(pixels.argb, pixels.width, pixels.height, Bitmap.Config.ARGB_8888)
        dir.mkdirs()
        val temp = File(dir, "signature.tmp")
        try {
            FileOutputStream(temp).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
            }
        } finally {
            temp.delete()
            bitmap.recycle()
        }
    }

    fun delete() {
        file.delete()
    }
}
