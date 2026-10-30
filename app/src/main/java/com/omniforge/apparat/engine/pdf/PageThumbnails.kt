package com.omniforge.apparat.engine.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

/**
 * Small pictures of the pages of [file] (a password-free copy from [PdfEngine.previewCopy]) for a
 * grid. Keeps one renderer open, since a long PDF would otherwise be reopened for every page, and
 * keeps recent pictures in memory so scrolling back doesn't draw them again.
 */
class PageThumbnails(file: File) : Closeable {
    private val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = PdfRenderer(pfd)
    // PdfRenderer can only have one page open at a time.
    private val lock = Mutex()
    private var closed = false

    // Sized in KB; about 90 thumbnails. Evicted bitmaps aren't recycled, as the grid may still show one.
    private val cache = object : LruCache<Int, Bitmap>(20 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap) = value.byteCount / 1024
    }

    val pageCount: Int get() = renderer.pageCount

    /** Page [index] drawn [widthPx] wide on white, or null once closed or if the page can't be drawn. */
    suspend fun get(index: Int, widthPx: Int): Bitmap? {
        cache.get(index)?.let { return it }
        return withContext(Dispatchers.IO) {
            lock.withLock {
                if (closed || index !in 0 until renderer.pageCount) return@withLock null
                cache.get(index)?.let { return@withLock it }
                runCatching {
                    renderer.openPage(index).use { page ->
                        val w = widthPx.coerceIn(60, 600)
                        val h = (w.toFloat() * page.height / page.width).toInt().coerceIn(1, w * 4)
                        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bitmap).drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }.getOrNull()?.also { cache.put(index, it) }
            }
        }
    }

    override fun close() {
        // Waits for a page being drawn, so the renderer isn't closed under it.
        runBlocking {
            lock.withLock {
                if (closed) return@withLock
                closed = true
                renderer.close()
                pfd.close()
            }
        }
        cache.evictAll()
    }
}
