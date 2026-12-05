package com.omniforge.apparat.engine.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.omniforge.apparat.core.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class SignatureInkColor(val label: String) {
    BLACK("Black Ink"),
    BLUE("Blue Ink"),
    ORIGINAL("Original")
}

data class SignatureCropBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left + 1).coerceAtLeast(1)
    val height: Int get() = (bottom - top + 1).coerceAtLeast(1)
}

object SignatureCleaner {

    /**
     * Pure pixel processor for extracting handwritten ink from a paper photo.
     * Returns the cleaned ARGB pixel array (same dimensions) and the tight bounding box of ink.
     */
    fun cleanPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        sensitivity: Float = 0.5f,
        inkColor: SignatureInkColor = SignatureInkColor.BLACK,
        transparentBg: Boolean = true
    ): Pair<IntArray, SignatureCropBounds> {
        require(width > 0 && height > 0 && pixels.size >= width * height) { "Invalid image dimensions." }

        val hist = IntArray(256)
        val lumArray = IntArray(width * height)
        for (i in 0 until width * height) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val lum = ((299 * r + 587 * g + 114 * b) / 1000).coerceIn(0, 255)
            lumArray[i] = lum
            hist[lum]++
        }

        // 80th percentile luminance estimates the paper background brightness
        val targetCount = (width * height * 0.80).toInt()
        var acc = 0
        var paperLum = 220
        for (l in 0..255) {
            acc += hist[l]
            if (acc >= targetCount) {
                paperLum = l
                break
            }
        }

        val sens = sensitivity.coerceIn(0f, 1f)
        val threshold = (paperLum * (0.55f + sens * 0.35f)).roundToInt().coerceIn(30, 245)
        val ramp = 32f

        val out = IntArray(width * height)
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1

        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val idx = rowOffset + x
                val lum = lumArray[idx]
                if (lum >= threshold) {
                    out[idx] = if (transparentBg) 0 else -1 // 0x00000000 or 0xFFFFFFFF
                } else {
                    val strength = ((threshold - lum) / ramp).coerceIn(0f, 1f)
                    val alpha = (strength * 255f).roundToInt().coerceIn(0, 255)

                    val (ir, ig, ib) = when (inkColor) {
                        SignatureInkColor.BLACK -> Triple(12, 12, 14)
                        SignatureInkColor.BLUE -> Triple(16, 48, 130)
                        SignatureInkColor.ORIGINAL -> {
                            val c = pixels[idx]
                            Triple((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)
                        }
                    }

                    out[idx] = if (transparentBg) {
                        (alpha shl 24) or (ir shl 16) or (ig shl 8) or ib
                    } else {
                        val inv = 1f - strength
                        val rr = (ir * strength + 255f * inv).roundToInt().coerceIn(0, 255)
                        val gg = (ig * strength + 255f * inv).roundToInt().coerceIn(0, 255)
                        val bb = (ib * strength + 255f * inv).roundToInt().coerceIn(0, 255)
                        (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
                    }

                    if (strength > 0.15f) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
        }

        val bounds = if (maxX >= minX && maxY >= minY) {
            val pad = max(8, (min(width, height) * 0.02f).roundToInt())
            SignatureCropBounds(
                left = (minX - pad).coerceAtLeast(0),
                top = (minY - pad).coerceAtLeast(0),
                right = (maxX + pad).coerceAtMost(width - 1),
                bottom = (maxY + pad).coerceAtMost(height - 1)
            )
        } else {
            SignatureCropBounds(0, 0, width - 1, height - 1)
        }

        return out to bounds
    }

    suspend fun cleanSignature(
        context: Context,
        uri: Uri,
        sensitivity: Float = 0.5f,
        inkColor: SignatureInkColor = SignatureInkColor.BLACK,
        transparentBg: Boolean = true,
        autoCrop: Boolean = true,
        targetKb: Int? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val decoded = BitmapDecoder.decode(context, uri, maxDimension = 2048)
            val w = decoded.width
            val h = decoded.height
            val pixels = IntArray(w * h)
            decoded.getPixels(pixels, 0, w, 0, 0, w, h)
            decoded.recycle()

            val (cleaned, bounds) = cleanPixels(
                pixels = pixels,
                width = w,
                height = h,
                sensitivity = sensitivity,
                inkColor = inkColor,
                transparentBg = transparentBg
            )

            val fullBmp = Bitmap.createBitmap(cleaned, w, h, Bitmap.Config.ARGB_8888)
            val finalBmp = if (autoCrop) {
                val cropped = Bitmap.createBitmap(fullBmp, bounds.left, bounds.top, bounds.width, bounds.height)
                if (cropped !== fullBmp) fullBmp.recycle()
                cropped
            } else {
                fullBmp
            }

            try {
                if (transparentBg) {
                    val outFile = FileUtils.createTempOutputFile(context, "signature_clean", ".png")
                    FileOutputStream(outFile).use { fos ->
                        check(finalBmp.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                            "Failed to encode signature PNG."
                        }
                    }
                    outFile
                } else if (targetKb != null) {
                    val outFile = FileUtils.createTempOutputFile(context, "signature_${targetKb}kb", ".jpg")
                    val searchConfig = TargetKbSearchEngine.SearchConfig(
                        targetKb = targetKb,
                        initialWidth = finalBmp.width,
                        initialHeight = finalBmp.height
                    )
                    var scaled: Bitmap = finalBmp
                    val result = try {
                        TargetKbSearchEngine.findOptimalParameters(searchConfig) { width, height, quality ->
                            if (scaled.width != width || scaled.height != height) {
                                if (scaled !== finalBmp) scaled.recycle()
                                scaled = Bitmap.createScaledBitmap(finalBmp, width, height, true)
                            }
                            val baos = java.io.ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                            baos.size().toLong()
                        }
                    } finally {
                        if (scaled !== finalBmp) scaled.recycle()
                    }
                    val writeBmp = if (finalBmp.width == result.width && finalBmp.height == result.height) {
                        finalBmp
                    } else {
                        Bitmap.createScaledBitmap(finalBmp, result.width, result.height, true)
                    }
                    try {
                        FileOutputStream(outFile).use { fos ->
                            writeBmp.compress(Bitmap.CompressFormat.JPEG, result.quality, fos)
                        }
                    } finally {
                        if (writeBmp !== finalBmp) writeBmp.recycle()
                    }
                    outFile
                } else {
                    val outFile = FileUtils.createTempOutputFile(context, "signature_clean", ".jpg")
                    FileOutputStream(outFile).use { fos ->
                        check(finalBmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)) {
                            "Failed to encode signature JPEG."
                        }
                    }
                    outFile
                }
            } finally {
                finalBmp.recycle()
            }
        }
    }
}
