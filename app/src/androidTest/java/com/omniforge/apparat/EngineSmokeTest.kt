package com.omniforge.apparat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.omniforge.apparat.engine.image.ImageEngine
import com.omniforge.apparat.engine.pdf.PdfAccess
import com.omniforge.apparat.engine.pdf.PdfEngine
import com.omniforge.apparat.engine.pdf.PdfMergeInput
import com.omniforge.apparat.engine.pdf.SignPlacement
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import kotlin.random.Random

/** Runs the PDF and photo engines on real files, on a real device, end to end. */
@RunWith(AndroidJUnit4::class)
class EngineSmokeTest {

    private lateinit var context: Context
    private lateinit var dir: File

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        dir = File(context.cacheDir, "smoke").apply { deleteRecursively(); mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun mergeAndSplit() = runBlocking {
        val merged = PdfEngine.mergePdfs(
            context,
            listOf(PdfMergeInput(pdf("a.pdf", pages = 2)), PdfMergeInput(pdf("b.pdf", pages = 3)))
        ).getOrThrow()
        assertEquals(5, pageCount(merged))

        val parts = PdfEngine.multiSplitPdf(context, Uri.fromFile(merged), listOf(1..2, 3..5)).getOrThrow()
        assertEquals(listOf(2, 3), parts.map(::pageCount))
    }

    @Test
    fun protectThenUnlock() = runBlocking {
        val locked = PdfEngine.addPassword(context, pdf("plain.pdf", pages = 2), "s3cret").getOrThrow()
        val lockedUri = Uri.fromFile(locked)
        assertEquals(PdfAccess.NeedsPassword(wrongPassword = false), PdfEngine.checkAccess(context, lockedUri))
        assertEquals(PdfAccess.NeedsPassword(wrongPassword = true), PdfEngine.checkAccess(context, lockedUri, "nope"))

        val unlocked = PdfEngine.removePassword(context, lockedUri, "s3cret").getOrThrow()
        assertEquals(PdfAccess.Open(pageCount = 2, isEncrypted = false), PdfEngine.checkAccess(context, Uri.fromFile(unlocked)))
    }

    @Test
    fun signAddsAnImageToEveryPage() = runBlocking {
        val signature = File(dir, "signature.png")
        Bitmap.createBitmap(300, 100, Bitmap.Config.ARGB_8888).also { bitmap ->
            Canvas(bitmap).drawLine(10f, 80f, 290f, 20f, Paint().apply { color = Color.BLUE; strokeWidth = 8f })
            FileOutputStream(signature).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        val signed = PdfEngine.signPdf(
            context, pdf("form.pdf", pages = 3), signature,
            SignPlacement(pageIndex = 0, everyPage = true), dateText = "30/10/2026"
        ).getOrThrow()
        PDDocument.load(signed).use { doc ->
            assertEquals(3, doc.numberOfPages)
            doc.pages.forEach { page ->
                assertTrue(page.resources.xObjectNames.any { page.resources.isImageXObject(it) })
            }
        }
    }

    @Test
    fun compressShrinksPhotos() = runBlocking {
        val input = pdf("scan.pdf", pages = 2, withPhoto = true)
        val inputBytes = File(dir, "scan.pdf").length()
        val out = PdfEngine.compressPdf(context, input, imageQuality = 0.3f).getOrThrow()
        assertEquals(2, pageCount(out))
        assertTrue("${out.length()} should be under $inputBytes", out.length() < inputBytes)
    }

    @Test
    fun photoShrinksUnderTarget() = runBlocking {
        val photo = File(dir, "photo.jpg")
        noisyBitmap(2400, 1800).also { bitmap ->
            FileOutputStream(photo).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            bitmap.recycle()
        }
        assertTrue(photo.length() > 200 * 1024)
        val out = ImageEngine.shrinkToTargetKb(context, Uri.fromFile(photo), targetKb = 50).getOrThrow()
        assertTrue("${out.length()} bytes is over 50 KB", out.length() <= 50 * 1024)
    }

    /** A [pages]-page A4 PDF with a line of text on each page, and a big photo when [withPhoto]. */
    private fun pdf(name: String, pages: Int, withPhoto: Boolean = false): Uri {
        val file = File(dir, name)
        PDDocument().use { doc ->
            val photo = if (withPhoto) {
                // Opaque, or JPEGFactory adds a soft mask and compression rightly leaves the image alone.
                val bitmap = noisyBitmap(1600, 1200).apply { setHasAlpha(false) }
                JPEGFactory.createFromImage(doc, bitmap, 0.95f).also { bitmap.recycle() }
            } else null
            repeat(pages) { i ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 14f)
                    cs.newLineAtOffset(72f, 760f)
                    cs.showText("$name page ${i + 1}")
                    cs.endText()
                    photo?.let { cs.drawImage(it, 72f, 300f, 450f, 338f) }
                }
            }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    /** Coloured blocks with noise on top, so JPEG can't squeeze it to nothing. */
    private fun noisyBitmap(w: Int, h: Int): Bitmap {
        val random = Random(42)
        val pixels = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val base = if ((x / 200 + y / 200) % 2 == 0) 0x3060A0 else 0xC08040
            val n = random.nextInt(-40, 40)
            val r = ((base shr 16 and 0xFF) + n).coerceIn(0, 255)
            val g = ((base shr 8 and 0xFF) + n).coerceIn(0, 255)
            val b = ((base and 0xFF) + n).coerceIn(0, 255)
            Color.rgb(r, g, b)
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun pageCount(file: File): Int = PDDocument.load(file).use { it.numberOfPages }
}
