package com.omniforge.apparat.engine.image

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.exifinterface.media.ExifInterface
import androidx.heifwriter.HeifWriter
import com.omniforge.apparat.core.util.CodecSupport
import com.omniforge.apparat.core.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

enum class ImageOutputFormat(val extension: String, val mimeType: String) {
    JPEG(".jpg", "image/jpeg"),
    PNG(".png", "image/png"),
    WEBP(".webp", "image/webp"),
    /** Written with HeifWriter; only offered where [CodecSupport.canEncodeHeic] is true. */
    HEIC(".heic", "image/heic");

    companion object {
        /** Formats this phone can write, in picker order. HEIC is left out (not greyed out) when unsupported. */
        fun availableFor(canEncodeHeic: Boolean): List<ImageOutputFormat> =
            entries.filter { it != HEIC || canEncodeHeic }

        fun available(): List<ImageOutputFormat> = availableFor(CodecSupport.canEncodeHeic)

        /** Maps a picker label like "jpg" back to its format; unknown labels fall back to JPEG. */
        fun fromExtension(ext: String): ImageOutputFormat =
            entries.firstOrNull { it.extension.removePrefix(".").equals(ext.removePrefix("."), ignoreCase = true) } ?: JPEG
    }
}

data class ExifInfo(
    val cameraMake: String? = null,
    val cameraModel: String? = null,
    val dateTime: String? = null,
    val iso: String? = null,
    val fNumber: String? = null,
    val exposureTime: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null
) {
    fun hasAnyMetadata(): Boolean {
        return !cameraMake.isNullOrBlank() ||
               !cameraModel.isNullOrBlank() ||
               !dateTime.isNullOrBlank() ||
               !iso.isNullOrBlank() ||
               !fNumber.isNullOrBlank() ||
               !exposureTime.isNullOrBlank() ||
               (latitude != null && longitude != null)
    }
}

object ImageEngine {

    /** Added to a result message when [BitmapDecoder.retryOnOutOfMemory] had to retry smaller. */
    const val REDUCED_RESOLUTION_NOTE = "Saved at about 24 MP because the phone ran low on memory."

    /**
     * Shrinks and optimizes image with custom quality, dimension scaling, and optional EXIF stripping.
     */
    suspend fun shrinkImage(
        context: Context,
        inputUri: Uri,
        quality: Int = 80,
        maxDimension: Int = 1920,
        stripExif: Boolean = true,
        targetFormat: ImageOutputFormat = ImageOutputFormat.JPEG
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val originalBitmap = BitmapDecoder.decode(context, inputUri, maxDimension = maxDimension)
            var compositedBitmap: Bitmap? = null
            val outputFile = FileUtils.createTempOutputFile(context, "shrunk", targetFormat.extension)

            try {
                val bitmapToCompress = if (targetFormat == ImageOutputFormat.JPEG && originalBitmap.hasAlpha()) {
                    compositedBitmap = Bitmap.createBitmap(originalBitmap.width, originalBitmap.height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(compositedBitmap)
                    canvas.drawColor(Color.WHITE)
                    canvas.drawBitmap(originalBitmap, 0f, 0f, null)
                    originalBitmap.recycle()
                    compositedBitmap
                } else {
                    originalBitmap
                }

                writeBitmap(bitmapToCompress, outputFile, targetFormat, quality)
            } finally {
                if (!originalBitmap.isRecycled) {
                    originalBitmap.recycle()
                }
                compositedBitmap?.recycle()
            }

            if (!stripExif && targetFormat == ImageOutputFormat.JPEG) {
                copyExifTags(context, inputUri, outputFile)
            }

            outputFile
        }
    }

    /**
     * Compresses an image to strictly <= targetKb (JPEG), searching quality first and then downscaling dimensions.
     * Essential for government portals (UPSC, SSC, PAN, Aadhaar) with strict size ceilings.
     *
     * Portals disagree on whether 1 KB is 1000 or 1024 bytes, so the file is kept under
     * targetKb * 1000 bytes, which satisfies both readings.
     */
    suspend fun shrinkToTargetKb(
        context: Context,
        inputUri: Uri,
        targetKb: Int,
        maxDimension: Int = 1920,
        stripExif: Boolean = true
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(targetKb > 0) { "Target size must be greater than 0 KB" }

            // A JPEG that already fits is kept: encoding it again makes it bigger and worse.
            keepFittingJpeg(context, inputUri, targetKb * 1000L, stripExif)?.let { return@runCatching it }

            val originalBitmap = BitmapDecoder.decode(context, inputUri, maxDimension = maxDimension)
            val currentBitmap = if (originalBitmap.hasAlpha()) {
                val composited = Bitmap.createBitmap(originalBitmap.width, originalBitmap.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(composited)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(originalBitmap, 0f, 0f, null)
                originalBitmap.recycle()
                composited
            } else {
                originalBitmap
            }

            val limitBytes = targetKb * 1000L
            // The search counts 1 KB as 1024 bytes; shave it so the result fits under limitBytes.
            val searchKb = (limitBytes / 1024L).toInt().coerceAtLeast(1)
            val searchConfig = TargetKbSearchEngine.SearchConfig(
                targetKb = searchKb,
                initialWidth = currentBitmap.width,
                initialHeight = currentBitmap.height
            )

            var activeScaledBitmap: Bitmap = currentBitmap

            val searchResult = try {
                TargetKbSearchEngine.findOptimalParameters(searchConfig) { width, height, quality ->
                    if (activeScaledBitmap.width != width || activeScaledBitmap.height != height) {
                        if (activeScaledBitmap != currentBitmap) {
                            activeScaledBitmap.recycle()
                        }
                        activeScaledBitmap = Bitmap.createScaledBitmap(currentBitmap, width, height, true)
                    }

                    val byteStream = ByteArrayOutputStream()
                    activeScaledBitmap.compress(Bitmap.CompressFormat.JPEG, quality, byteStream)
                    byteStream.size().toLong()
                }
            } finally {
                // Handled below
            }

            val outputFile = FileUtils.createTempOutputFile(context, "target_${targetKb}kb", ".jpg")
            try {
                val finalBitmap = if (currentBitmap.width == searchResult.width && currentBitmap.height == searchResult.height) {
                    currentBitmap
                } else {
                    Bitmap.createScaledBitmap(currentBitmap, searchResult.width, searchResult.height, true)
                }

                FileOutputStream(outputFile).use { out ->
                    finalBitmap.compress(Bitmap.CompressFormat.JPEG, searchResult.quality, out)
                }

                if (finalBitmap != currentBitmap) {
                    finalBitmap.recycle()
                }
            } finally {
                if (activeScaledBitmap != currentBitmap) {
                    activeScaledBitmap.recycle()
                }
                if (!currentBitmap.isRecycled) {
                    currentBitmap.recycle()
                }
            }

            if (!stripExif) {
                copyExifTags(context, inputUri, outputFile)
                // Keeping camera details must never push the file over the portal's limit.
                if (outputFile.length() > limitBytes) {
                    runCatching {
                        val dstExif = ExifInterface(outputFile.absolutePath)
                        for (tag in EXIF_TAGS_COPIED) dstExif.setAttribute(tag, null)
                        dstExif.saveAttributes()
                    }
                }
            }

            outputFile
        }
    }

    private fun keepFittingJpeg(context: Context, inputUri: Uri, limitBytes: Long, stripExif: Boolean): File? {
        val mime = context.contentResolver.getType(inputUri)?.lowercase()
        val ext = FileUtils.getFileName(context, inputUri).substringAfterLast('.', "").lowercase()
        val isJpeg = mime in listOf("image/jpeg", "image/jpg") || ext in listOf("jpg", "jpeg", "jpe")
        if (!isJpeg || FileUtils.getFileSize(context, inputUri) !in 1..limitBytes) return null

        val outputFile = if (stripExif) {
            stripExifAt(context, inputUri, BitmapDecoder.effectivePixelBudget(context))
        } else {
            FileUtils.createTempOutputFile(context, "target_kept", ".jpg").also { file ->
                context.contentResolver.openInputStream(inputUri)?.use { input ->
                    FileOutputStream(file).use { input.copyTo(it) }
                } ?: throw java.io.IOException("Cannot read input: $inputUri")
            }
        }
        return outputFile.takeIf { it.length() <= limitBytes } ?: run { outputFile.delete(); null }
    }

    data class PortalResult(
        val file: File,
        val bytes: Long,
        /** Filler was added to reach the minimum; the picture is the same. */
        val padded: Boolean,
        /** The crop had fewer pixels than the preset, so it was enlarged. */
        val upscaled: Boolean
    )

    /**
     * Crops [crop] out of the photo, resizes it to exactly the preset's pixel size, flattens it onto
     * white and saves a JPEG inside the preset's KB range. No EXIF is kept.
     */
    suspend fun makePortalPhoto(
        context: Context,
        inputUri: Uri,
        crop: CropFrac,
        preset: PortalPreset
    ): Result<PortalResult> = withContext(Dispatchers.IO) {
        runCatching {
            val source = BitmapDecoder.decode(context, inputUri, maxDimension = 4096)
            val left = (crop.left * source.width).toInt().coerceIn(0, source.width - 1)
            val top = (crop.top * source.height).toInt().coerceIn(0, source.height - 1)
            val cropW = ((crop.right - crop.left) * source.width).toInt().coerceIn(1, source.width - left)
            val cropH = ((crop.bottom - crop.top) * source.height).toInt().coerceIn(1, source.height - top)
            val upscaled = cropW < preset.widthPx || cropH < preset.heightPx

            var working = Bitmap.createBitmap(source, left, top, cropW, cropH)
            if (working != source) source.recycle()
            // Halve first so a big crop isn't shrunk in one blurry, aliased step.
            while (working.width >= preset.widthPx * 2 && working.height >= preset.heightPx * 2) {
                val half = Bitmap.createScaledBitmap(working, working.width / 2, working.height / 2, true)
                working.recycle()
                working = half
            }
            val sized = Bitmap.createBitmap(preset.widthPx, preset.heightPx, Bitmap.Config.ARGB_8888)
            Canvas(sized).apply {
                drawColor(Color.WHITE)
                drawBitmap(
                    working,
                    Rect(0, 0, working.width, working.height),
                    Rect(0, 0, preset.widthPx, preset.heightPx),
                    Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
                )
            }
            working.recycle()

            var padded = false
            val encoded = try {
                val encode = { q: Int ->
                    ByteArrayOutputStream().also { sized.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()
                }
                val pick = pickPortalQuality(preset.minBytes, preset.maxBytes) { q -> encode(q).size.toLong() }
                    ?: throw IllegalStateException(
                        "Can't get a ${preset.widthPx} × ${preset.heightPx} photo under ${preset.maxKb} KB. " +
                            "Try a plainer background or a different photo."
                    )
                val jpeg = encode(pick.quality)
                padded = pick.belowMin
                if (padded) padJpeg(jpeg, portalPadTarget(preset.minBytes!!, preset.maxBytes)) else jpeg
            } finally {
                sized.recycle()
            }

            preset.maxBytes?.let { max ->
                check(encoded.size <= max) { "Couldn't fit the photo under ${preset.maxKb} KB" }
            }
            val outputFile = FileUtils.createTempOutputFile(context, "portal_${portalSlug(preset.name)}", ".jpg")
            FileOutputStream(outputFile).use { it.write(encoded) }
            PortalResult(
                file = outputFile,
                bytes = encoded.size.toLong(),
                padded = padded,
                upscaled = upscaled
            )
        }
    }

    /**
     * Converts image to target format (JPEG, PNG, WEBP, or HEIC where the phone can encode it).
     * With [stripExif] off, the date taken, camera tags and location are kept (not in HEIC).
     */
    suspend fun convertFormat(
        context: Context,
        inputUri: Uri,
        targetFormat: ImageOutputFormat,
        quality: Int = 90,
        stripExif: Boolean = true,
        onReducedResolution: () -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val outputFile = BitmapDecoder.retryOnOutOfMemory(BitmapDecoder.effectivePixelBudget(context), onReducedResolution) { maxPixels ->
                convertAt(context, inputUri, targetFormat, quality, maxPixels)
            }
            // HeifWriter can't take EXIF.
            if (!stripExif && targetFormat != ImageOutputFormat.HEIC) {
                copyExifTags(context, inputUri, outputFile, includeLocation = true)
            }
            outputFile
        }
    }

    private fun convertAt(context: Context, inputUri: Uri, targetFormat: ImageOutputFormat, quality: Int, maxPixels: Long): File {
        val originalBitmap = BitmapDecoder.decode(context, inputUri, maxPixels = maxPixels)
        var compositedBitmap: Bitmap? = null
        val outputFile = FileUtils.createTempOutputFile(context, "converted", targetFormat.extension)

        try {
            val bitmapToCompress = if (targetFormat == ImageOutputFormat.JPEG && originalBitmap.hasAlpha()) {
                compositedBitmap = Bitmap.createBitmap(originalBitmap.width, originalBitmap.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(compositedBitmap)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(originalBitmap, 0f, 0f, null)
                originalBitmap.recycle()
                compositedBitmap
            } else {
                originalBitmap
            }

            writeBitmap(bitmapToCompress, outputFile, targetFormat, quality)
        } finally {
            if (!originalBitmap.isRecycled) {
                originalBitmap.recycle()
            }
            compositedBitmap?.recycle()
        }

        return outputFile
    }

    /** Encodes [bitmap] into [outputFile] as [format]. Does not recycle [bitmap]. */
    private fun writeBitmap(bitmap: Bitmap, outputFile: File, format: ImageOutputFormat, quality: Int) {
        if (format == ImageOutputFormat.HEIC) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !CodecSupport.canEncodeHeic) {
                throw UnsupportedOperationException("This phone can't save HEIC photos. Pick JPEG, PNG or WEBP instead.")
            }
            writeHeic(bitmap, outputFile, quality)
            return
        }
        FileOutputStream(outputFile).use { out ->
            val compressFormat = when (format) {
                ImageOutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
                ImageOutputFormat.PNG -> Bitmap.CompressFormat.PNG
                ImageOutputFormat.WEBP -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        if (quality >= 100) {
                            Bitmap.CompressFormat.WEBP_LOSSLESS
                        } else {
                            Bitmap.CompressFormat.WEBP_LOSSY
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        Bitmap.CompressFormat.WEBP
                    }
                }
                ImageOutputFormat.HEIC -> error("HEIC is written by writeHeic")
            }
            bitmap.compress(compressFormat, quality.coerceIn(1, 100), out)
        }
    }

    private const val HEIC_ENCODE_TIMEOUT_MS = 60_000L

    /** Single-image HEIC via androidx HeifWriter (HEVC encoder). HeifWriter writes no EXIF. */
    @RequiresApi(Build.VERSION_CODES.P)
    private fun writeHeic(bitmap: Bitmap, outputFile: File, quality: Int) {
        // HeifWriter uploads the bitmap as a GL texture; keep it plain 8-bit ARGB.
        val input = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
        try {
            val writer = HeifWriter.Builder(outputFile.absolutePath, input.width, input.height, HeifWriter.INPUT_MODE_BITMAP)
                .setQuality(quality.coerceIn(1, 100))
                .setMaxImages(1)
                .build()
            try {
                writer.start()
                writer.addBitmap(input)
                writer.stop(HEIC_ENCODE_TIMEOUT_MS)
            } finally {
                writer.close()
            }
        } catch (e: Exception) {
            outputFile.delete()
            throw IllegalStateException("Could not save as HEIC on this phone. Try JPEG instead.", e)
        } finally {
            if (input !== bitmap) input.recycle()
        }
        if (outputFile.length() == 0L) {
            throw IllegalStateException("Could not save as HEIC on this phone. Try JPEG instead.")
        }
    }

    private val TAGS_TO_PRESERVE = setOf(
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.TAG_IMAGE_WIDTH,
        ExifInterface.TAG_IMAGE_LENGTH
    )

    private val ALL_EXIF_TAGS: List<String> by lazy {
        ExifInterface::class.java.fields
            .filter { it.name.startsWith("TAG_") && it.type == String::class.java }
            .mapNotNull { runCatching { it.get(null) as? String }.getOrNull() }
            .filter { it !in TAGS_TO_PRESERVE }
    }

    /**
     * Strips all EXIF metadata (camera, location, timestamps) for privacy.
     * Uses lossless tag clearing for JPEG (preserving orientation), and preserves
     * native format for PNG and WEBP.
     */
    suspend fun stripExif(
        context: Context,
        inputUri: Uri,
        onReducedResolution: () -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            BitmapDecoder.retryOnOutOfMemory(BitmapDecoder.effectivePixelBudget(context), onReducedResolution) { maxPixels ->
                stripExifAt(context, inputUri, maxPixels)
            }
        }
    }

    private fun stripExifAt(context: Context, inputUri: Uri, maxPixels: Long): File {
        val mime = context.contentResolver.getType(inputUri)?.lowercase()
        val ext = FileUtils.getFileName(context, inputUri).substringAfterLast('.', "").lowercase()
        val isJpeg = mime in listOf("image/jpeg", "image/jpg") || ext in listOf("jpg", "jpeg", "jpe")
        val isPng = mime == "image/png" || ext == "png"
        val isWebp = mime == "image/webp" || ext == "webp"
        val isHeic = mime in listOf("image/heic", "image/heif") || ext in listOf("heic", "heif")

        return if (isJpeg) {
            val outputFile = FileUtils.createTempOutputFile(context, "clean_exif", ".jpg")
            try {
                // Step 1: Copy raw bytes directly (zero generation loss, fast)
                context.contentResolver.openInputStream(inputUri)?.use { input ->
                    FileOutputStream(outputFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: throw java.io.IOException("Cannot read input: $inputUri")

                // Step 2: Clear metadata tags while strictly preserving TAG_ORIENTATION
                val exif = ExifInterface(outputFile.absolutePath)
                for (tag in ALL_EXIF_TAGS) {
                    exif.setAttribute(tag, null)
                }
                exif.saveAttributes()

                // Verification check: ensure GPS coordinates were completely removed
                val verifyExif = ExifInterface(outputFile.absolutePath)
                if (verifyExif.latLong != null) {
                    throw java.io.IOException("GPS location tags could not be stripped losslessly")
                }

                outputFile
            } catch (e: Exception) {
                // Step 3: Fallback if JPEG has non-consecutive thumbnail strips or malformed APP1
                outputFile.delete()
                val fallbackFile = FileUtils.createTempOutputFile(context, "clean_exif_fallback", ".jpg")
                val bitmap = BitmapDecoder.decode(context, inputUri, maxPixels = maxPixels)
                FileOutputStream(fallbackFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
                }
                bitmap.recycle()
                fallbackFile
            }
        } else if (isPng) {
            val outputFile = FileUtils.createTempOutputFile(context, "clean_exif", ".png")
            val bitmap = BitmapDecoder.decode(context, inputUri, maxPixels = maxPixels)
            FileOutputStream(outputFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            bitmap.recycle()
            outputFile
        } else if (isWebp) {
            val outputFile = FileUtils.createTempOutputFile(context, "clean_exif", ".webp")
            val bitmap = BitmapDecoder.decode(context, inputUri, maxPixels = maxPixels)
            FileOutputStream(outputFile).use { out ->
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSLESS
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                bitmap.compress(format, 100, out)
            }
            bitmap.recycle()
            outputFile
        } else if (isHeic && CodecSupport.canEncodeHeic) {
            // Re-encode the pixels only; HeifWriter writes no metadata. Orientation is already applied by the decoder.
            val outputFile = FileUtils.createTempOutputFile(context, "clean_exif", ImageOutputFormat.HEIC.extension)
            val bitmap = BitmapDecoder.decode(context, inputUri, maxPixels = maxPixels)
            try {
                writeBitmap(bitmap, outputFile, ImageOutputFormat.HEIC, 95)
            } finally {
                bitmap.recycle()
            }
            outputFile
        } else {
            // Fallback for AVIF, HEIC on phones without a HEIC encoder, or other formats
            val outputFile = FileUtils.createTempOutputFile(context, "clean_exif", ".jpg")
            val bitmap = BitmapDecoder.decode(context, inputUri, maxPixels = maxPixels)
            FileOutputStream(outputFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            bitmap.recycle()
            outputFile
        }
    }

    /**
     * Reads EXIF metadata from image.
     */
    suspend fun getExifData(context: Context, inputUri: Uri): ExifInfo = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(inputUri)?.use { input ->
            val exif = ExifInterface(input)
            val latLong = exif.latLong
            ExifInfo(
                cameraMake = exif.getAttribute(ExifInterface.TAG_MAKE),
                cameraModel = exif.getAttribute(ExifInterface.TAG_MODEL),
                dateTime = exif.getAttribute(ExifInterface.TAG_DATETIME),
                iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY),
                fNumber = exif.getAttribute(ExifInterface.TAG_F_NUMBER),
                exposureTime = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME),
                latitude = latLong?.get(0),
                longitude = latLong?.get(1)
            )
        } ?: ExifInfo()
    }

    private val EXIF_TAGS_COPIED = arrayOf(
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        // TAG_ORIENTATION is deliberately not copied: BitmapDecoder already rotated the pixels.
        ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FLASH
    )

    /** Where the photo was taken; copied only when the user chose to keep it (Image Convert). */
    private val EXIF_LOCATION_TAGS = arrayOf(
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF
    )

    private fun copyExifTags(src: ExifInterface, dst: ExifInterface, includeLocation: Boolean = false) {
        val tags = if (includeLocation) EXIF_TAGS_COPIED + EXIF_LOCATION_TAGS else EXIF_TAGS_COPIED
        for (tag in tags) {
            src.getAttribute(tag)?.let { dst.setAttribute(tag, it) }
        }
    }

    /** Copies [EXIF_TAGS_COPIED] from the photo at [inputUri] (HEIC too) into [outputFile] (JPEG, PNG or WEBP). Best effort. */
    private fun copyExifTags(context: Context, inputUri: Uri, outputFile: File, includeLocation: Boolean = false) {
        runCatching {
            context.contentResolver.openInputStream(inputUri)?.use { originalStream ->
                val srcExif = ExifInterface(originalStream)
                val dstExif = ExifInterface(outputFile.absolutePath)
                copyExifTags(srcExif, dstExif, includeLocation)
                dstExif.saveAttributes()
            }
        }
    }

    /**
     * Scans a page: cuts out the four [corners] (as fractions of the photo, TL, TR, BR, BL),
     * straightens it into a rectangle and cleans it up with [DocScan.clean] in [mode].
     */
    suspend fun scanDocument(
        context: Context,
        inputUri: Uri,
        corners: List<ScanPoint> = DocScan.FULL_PAGE,
        mode: ScanMode = ScanMode.BLACK_WHITE,
        strength: Float = 0.5f,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(DocScan.isValidQuad(corners)) { "The corners don't make a page" }
            // The photo and the straightened page are alive together, so use a smaller budget.
            val original = BitmapDecoder.decode(context, inputUri, maxPixels = 16_000_000L)
            val (w, h) = DocScan.outputSize(corners, original.width, original.height)

            val page = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(page)
            canvas.drawColor(Color.WHITE) // transparent areas would turn black in the JPEG
            val src = FloatArray(8)
            corners.forEachIndexed { i, p ->
                src[2 * i] = p.x * original.width
                src[2 * i + 1] = p.y * original.height
            }
            val dst = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat())
            val matrix = Matrix()
            check(matrix.setPolyToPoly(src, 0, dst, 0, 4)) { "The corners don't make a page" }
            canvas.drawBitmap(original, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            original.recycle()
            onProgress(0.2f)

            DocScan.clean(
                width = w,
                height = h,
                mode = mode,
                strength = strength,
                readRow = { y, row -> page.getPixels(row, 0, w, 0, y, w, 1) },
                writeRow = { y, row -> page.setPixels(row, 0, w, 0, y, w, 1) },
                onProgress = { onProgress(0.2f + 0.7f * it) }
            )
            page.setHasAlpha(false)

            val outputFile = FileUtils.createTempOutputFile(context, "scanned_doc", ".jpg")
            FileOutputStream(outputFile).use { out ->
                page.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            page.recycle()
            outputFile
        }
    }

    /**
     * Extracts top dominant colors as hex strings from an image.
     */
    suspend fun extractColorPalette(
        context: Context,
        inputUri: Uri,
        count: Int = 6
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val original = BitmapDecoder.decode(context, inputUri, maxDimension = 256)

            // Downsample for fast color sampling
            val scaled = Bitmap.createScaledBitmap(original, 64, 64, true)
            if (scaled != original) original.recycle()

            // Buckets group near-identical colours; each is reported as the average of what fell in it.
            class Bucket(var count: Int = 0, var r: Long = 0, var g: Long = 0, var b: Long = 0)
            val buckets = mutableMapOf<Int, Bucket>()
            for (x in 0 until scaled.width step 2) {
                for (y in 0 until scaled.height step 2) {
                    val pixel = scaled.getPixel(x, y)
                    if ((pixel ushr 24) < 128) continue // mostly transparent: not a visible colour
                    val r = pixel shr 16 and 0xFF
                    val g = pixel shr 8 and 0xFF
                    val b = pixel and 0xFF
                    val bucket = buckets.getOrPut((r / 16 shl 8) or (g / 16 shl 4) or (b / 16)) { Bucket() }
                    bucket.count++
                    bucket.r += r
                    bucket.g += g
                    bucket.b += b
                }
            }
            scaled.recycle()

            buckets.values
                .sortedByDescending { it.count }
                .take(count)
                .map { String.format("#%02X%02X%02X", it.r / it.count, it.g / it.count, it.b / it.count) }
        }
    }
}
