package com.omniforge.apparat

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Opens every tool through its apparat:// deep link and checks the screen draws its title. */
@RunWith(Parameterized::class)
class ToolScreensSmokeTest(private val route: String, private val title: String) {

    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun screenOpens() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("apparat://$route"))
            .setClass(context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(intent).use {
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText(title, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun screens(): List<Array<String>> = listOf(
            "settings" to "THEME & APPEARANCE",
            "pdf_unlock" to "Remove PDF Password",
            "pdf_protect" to "Protect PDF",
            "pdf_stamp" to "Page Numbers & Watermark",
            "pdf_sign" to "Sign PDF",
            "pdf_organize" to "Organize PDF Pages",
            "pdf_shrink" to "Compress PDF",
            "pdf_split" to "Split PDF",
            "pdf_merge" to "Merge PDFs",
            "pdf_to_images" to "PDF to Images",
            "images_to_pdf" to "Photos to PDF",
            "video_shrink" to "Video Shrinker",
            "video_trim" to "Trim & Mute",
            "video_caption" to "Burn Subtitles & Captions",
            "video_to_gif" to "Video to GIF",
            "video_convert" to "Convert to MP4",
            "audio_extract" to "Extract Audio from Video",
            "image_shrink" to "Shrink Photo",
            "image_batch_shrink" to "Batch Photo Shrink",
            "portal_photo" to "Portal Photo Maker",
            "document_scan" to "Document Scanner",
            "palette_extractor" to "Palette & Color Extractor",
            "image_convert" to "Convert Image",
            "exif_strip" to "EXIF Metadata Stripper",
            "image_stitch" to "Stitch Images",
            "signature_cleaner" to "Signature Cleaner",
            "qr_studio" to "QR Code Studio",
            "hash_verifier" to "Checksum & Hash Verifier",
            "json_tool" to "JSON Formatter & Validator",
            "base64_studio" to "Base64 Studio",
            "redact_studio" to "Redact & Censor",
            "zip_studio" to "ZIP Studio"
        ).map { (route, title) -> arrayOf(route, title) }
    }
}
