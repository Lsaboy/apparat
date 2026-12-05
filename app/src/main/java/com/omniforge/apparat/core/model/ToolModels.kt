package com.omniforge.apparat.core.model

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.omniforge.apparat.R
import com.omniforge.apparat.core.theme.AccentImage
import com.omniforge.apparat.core.theme.AccentPdf
import com.omniforge.apparat.core.theme.AccentUtility
import com.omniforge.apparat.core.theme.AccentVideo
import java.io.File

/** [shortName] is the one word a quick-action card shows under a tool without a badge. */
enum class ToolCategory(@StringRes val displayName: Int, @StringRes val shortName: Int, val color: Color) {
    PDF(R.string.category_pdf, R.string.category_pdf_short, AccentPdf),
    VIDEO(R.string.category_video, R.string.category_video_short, AccentVideo),
    IMAGE(R.string.category_image, R.string.category_image_short, AccentImage),
    UTILITIES(R.string.category_utilities, R.string.category_utilities_short, AccentUtility)
}

/** Text fields are string resources so the catalogue follows the app's language. */
data class ToolItem(
    val id: String,
    @StringRes val title: Int,
    @StringRes val description: Int,
    val category: ToolCategory,
    val route: String,
    @StringRes val badge: Int? = null,
    /** English search words; they match in every language, since people often type them anyway. */
    val keywords: List<String> = emptyList(),
    /** Fits a quick-action card and a launcher shortcut's short label (~12 chars). */
    @StringRes val shortTitle: Int = title
) {
    /** Whether [token] appears in this tool's title, description or keywords; [text] looks up a string. */
    fun matches(token: String, text: (Int) -> String): Boolean =
        text(title).contains(token, ignoreCase = true) ||
            text(shortTitle).contains(token, ignoreCase = true) ||
            text(description).contains(token, ignoreCase = true) ||
            keywords.any { it.contains(token, ignoreCase = true) }

    /** How many of [tokens] are not in the title, so tools named for a search come before ones that only mention it. */
    fun titleMisses(tokens: List<String>, text: (Int) -> String): Int = tokens.count { token ->
        !text(title).contains(token, ignoreCase = true) && !text(shortTitle).contains(token, ignoreCase = true)
    }
}

sealed interface ProcessState {
    data object Idle : ProcessState
    data class Processing(val progress: Float = 0f, val message: String = "Processing...") : ProcessState
    /** [warning]: a usable file, but not everything asked for (e.g. not under the size limit). */
    data class Success(
        val outputFile: File,
        val message: String = "Operation completed successfully!",
        val warning: Boolean = false
    ) : ProcessState
    data class Error(val error: String) : ProcessState
}

val ALL_TOOLS = listOf(
    // PDF Tools
    ToolItem(
        id = "pdf_unlock",
        shortTitle = R.string.tool_pdf_unlock_short,
        title = R.string.tool_pdf_unlock,
        description = R.string.tool_pdf_unlock_desc,
        category = ToolCategory.PDF,
        route = "pdf_unlock",
        keywords = listOf("password", "decrypt", "unlock", "security", "restriction", "pin", "credentials", "unprotect")
    ),
    ToolItem(
        id = "pdf_protect",
        shortTitle = R.string.tool_pdf_protect_short,
        title = R.string.tool_pdf_protect,
        description = R.string.tool_pdf_protect_desc,
        category = ToolCategory.PDF,
        route = "pdf_protect",
        keywords = listOf("password", "protect", "encrypt", "lock", "secure", "security", "private", "aes")
    ),
    ToolItem(
        id = "pdf_stamp",
        shortTitle = R.string.tool_pdf_stamp_short,
        title = R.string.tool_pdf_stamp,
        description = R.string.tool_pdf_stamp_desc,
        category = ToolCategory.PDF,
        route = "pdf_stamp",
        keywords = listOf("page numbers", "number", "numbering", "watermark", "stamp", "confidential", "draft", "footer", "header")
    ),
    ToolItem(
        id = "pdf_sign",
        shortTitle = R.string.tool_pdf_sign,
        title = R.string.tool_pdf_sign,
        description = R.string.tool_pdf_sign_desc,
        category = ToolCategory.PDF,
        route = "pdf_sign",
        keywords = listOf("sign", "signature", "esign", "autograph", "initial", "form", "agreement", "contract")
    ),
    ToolItem(
        id = "pdf_shrink",
        shortTitle = R.string.tool_pdf_shrink,
        title = R.string.tool_pdf_shrink,
        description = R.string.tool_pdf_shrink_desc,
        category = ToolCategory.PDF,
        route = "pdf_shrink",
        keywords = listOf("compress", "shrink", "reduce", "size", "downsample", "dpi", "optimize", "kb", "mb", "small")
    ),
    ToolItem(
        id = "pdf_split",
        shortTitle = R.string.tool_pdf_split,
        title = R.string.tool_pdf_split,
        description = R.string.tool_pdf_split_desc,
        category = ToolCategory.PDF,
        route = "pdf_split",
        badge = R.string.badge_multi_split,
        keywords = listOf("split", "separate", "cut", "extract", "range", "interval", "divide", "pages", "break")
    ),
    ToolItem(
        id = "pdf_merge",
        shortTitle = R.string.tool_pdf_merge,
        title = R.string.tool_pdf_merge,
        description = R.string.tool_pdf_merge_desc,
        category = ToolCategory.PDF,
        route = "pdf_merge",
        keywords = listOf("merge", "combine", "join", "append", "bills", "invoices", "kyc", "documents", "attach", "one pdf")
    ),
    ToolItem(
        id = "pdf_organize",
        shortTitle = R.string.tool_pdf_organize_short,
        title = R.string.tool_pdf_organize,
        description = R.string.tool_pdf_organize_desc,
        category = ToolCategory.PDF,
        route = "pdf_organize",
        keywords = listOf("organize", "rearrange", "reorder", "rotate", "delete pages", "remove pages", "move", "sort", "sideways", "upside down")
    ),
    ToolItem(
        id = "pdf_to_images",
        shortTitle = R.string.tool_pdf_to_images,
        title = R.string.tool_pdf_to_images,
        description = R.string.tool_pdf_to_images_desc,
        category = ToolCategory.PDF,
        route = "pdf_to_images",
        keywords = listOf("convert", "export", "render", "extract", "png", "jpg", "jpeg", "pages", "photo", "picture")
    ),

    // Video Tools
    ToolItem(
        id = "video_shrink",
        shortTitle = R.string.tool_video_shrink_short,
        title = R.string.tool_video_shrink,
        description = R.string.tool_video_shrink_desc,
        category = ToolCategory.VIDEO,
        route = "video_shrink",
        keywords = listOf("compress", "shrink", "reduce size", "resize", "scale", "mb", "gb", "whatsapp", "discord", "email", "bitrate", "resolution", "720p", "1080p")
    ),
    ToolItem(
        id = "video_trim",
        shortTitle = R.string.tool_video_trim_short,
        title = R.string.tool_video_trim,
        description = R.string.tool_video_trim_desc,
        category = ToolCategory.VIDEO,
        route = "video_trim",
        badge = R.string.badge_fast,
        keywords = listOf("cut", "trim", "crop", "clip", "snip", "mute", "silence", "remove audio", "shorten", "fast")
    ),
    ToolItem(
        id = "video_caption",
        shortTitle = R.string.tool_video_caption_short,
        title = R.string.tool_video_caption,
        description = R.string.tool_video_caption_desc,
        category = ToolCategory.VIDEO,
        route = "video_caption",
        keywords = listOf("subtitles", "captions", "srt", "vtt", "burn", "hardcode", "transcript", "text", "timing")
    ),
    ToolItem(
        id = "video_to_gif",
        shortTitle = R.string.tool_video_to_gif,
        title = R.string.tool_video_to_gif,
        description = R.string.tool_video_to_gif_desc,
        category = ToolCategory.VIDEO,
        route = "video_to_gif",
        keywords = listOf("gif", "animation", "loop", "meme", "sticker", "convert", "clip")
    ),
    ToolItem(
        id = "video_convert",
        shortTitle = R.string.tool_video_convert_short,
        title = R.string.tool_video_convert,
        description = R.string.tool_video_convert_desc,
        category = ToolCategory.VIDEO,
        route = "video_convert",
        keywords = listOf("convert", "mp4", "mkv", "webm", "mov", "3gp", "transcode", "remux", "format")
    ),
    ToolItem(
        id = "audio_extract",
        shortTitle = R.string.tool_audio_extract_short,
        title = R.string.tool_audio_extract,
        description = R.string.tool_audio_extract_desc,
        category = ToolCategory.VIDEO,
        route = "audio_extract",
        keywords = listOf("extract", "audio", "sound", "music", "m4a", "wav", "mp3", "voice", "strip video", "soundtrack")
    ),

    // Image Tools
    ToolItem(
        id = "images_to_pdf",
        shortTitle = R.string.tool_images_to_pdf,
        title = R.string.tool_images_to_pdf,
        description = R.string.tool_images_to_pdf_desc,
        category = ToolCategory.IMAGE,
        route = "images_to_pdf",
        keywords = listOf("combine", "merge", "join", "photos", "pictures", "images", "scan", "jpg", "png", "convert")
    ),
    ToolItem(
        id = "image_shrink",
        shortTitle = R.string.tool_image_shrink_short,
        title = R.string.tool_image_shrink,
        description = R.string.tool_image_shrink_desc,
        category = ToolCategory.IMAGE,
        route = "image_shrink",
        keywords = listOf("compress", "shrink", "reduce size", "resize", "scale", "kb", "mb", "jpg", "jpeg", "png", "webp", "photo", "picture", "quality", "downscale", "dimen", "portal", "upload", "limit", "target", "under", "50kb", "100kb", "aadhaar", "pan", "passport", "ssc", "upsc", "form")
    ),
    ToolItem(
        id = "image_batch_shrink",
        shortTitle = R.string.tool_image_batch_shrink_short,
        title = R.string.tool_image_batch_shrink,
        description = R.string.tool_image_batch_shrink_desc,
        category = ToolCategory.IMAGE,
        route = "image_batch_shrink",
        keywords = listOf("batch", "bulk", "multiple", "many", "several", "photos", "compress", "shrink", "kb", "portal", "upload", "limit", "size", "documents")
    ),
    ToolItem(
        id = "portal_photo",
        shortTitle = R.string.tool_portal_photo_short,
        title = R.string.tool_portal_photo,
        description = R.string.tool_portal_photo_desc,
        category = ToolCategory.IMAGE,
        route = "portal_photo",
        keywords = listOf("exam", "kyc", "passport", "pan", "ssc", "upsc", "ibps", "bank", "signature", "thumb", "photo", "crop", "portal", "form", "application", "kb", "pixel", "size")
    ),
    ToolItem(
        id = "document_scan",
        shortTitle = R.string.tool_document_scan_short,
        title = R.string.tool_document_scan,
        description = R.string.tool_document_scan_desc,
        category = ToolCategory.IMAGE,
        route = "document_scan",
        badge = R.string.badge_scan,
        keywords = listOf("scan", "scanner", "receipt", "document", "b&w", "black and white", "contrast", "threshold", "invoice", "paper", "clean")
    ),
    ToolItem(
        id = "palette_extractor",
        shortTitle = R.string.tool_palette_extractor_short,
        title = R.string.tool_palette_extractor,
        description = R.string.tool_palette_extractor_desc,
        category = ToolCategory.IMAGE,
        route = "palette_extractor",
        badge = R.string.badge_palette,
        keywords = listOf("palette", "color", "hex", "swatch", "dominant", "picker", "theme", "extract")
    ),
    ToolItem(
        id = "image_convert",
        shortTitle = R.string.tool_image_convert_short,
        title = R.string.tool_image_convert,
        description = R.string.tool_image_convert_desc,
        category = ToolCategory.IMAGE,
        route = "image_convert",
        keywords = listOf("convert", "format", "jpg", "jpeg", "png", "webp", "heic", "heif", "avif", "iphone", "extension", "transcode")
    ),
    ToolItem(
        id = "exif_strip",
        shortTitle = R.string.tool_exif_strip_short,
        title = R.string.tool_exif_strip,
        description = R.string.tool_exif_strip_desc,
        category = ToolCategory.IMAGE,
        route = "exif_strip",
        badge = R.string.badge_privacy,
        keywords = listOf("exif", "metadata", "privacy", "gps", "location", "camera", "strip", "remove", "clean", "sanitize")
    ),
    ToolItem(
        id = "image_stitch",
        shortTitle = R.string.tool_image_stitch_short,
        title = R.string.tool_image_stitch,
        description = R.string.tool_image_stitch_desc,
        category = ToolCategory.IMAGE,
        route = "image_stitch",
        badge = R.string.badge_new,
        keywords = listOf("stitch", "combine", "merge", "collage", "side by side", "vertical", "horizontal", "grid", "screenshots", "long")
    ),
    ToolItem(
        id = "signature_cleaner",
        shortTitle = R.string.tool_signature_cleaner_short,
        title = R.string.tool_signature_cleaner,
        description = R.string.tool_signature_cleaner_desc,
        category = ToolCategory.IMAGE,
        route = "signature_cleaner",
        badge = R.string.badge_new,
        keywords = listOf("signature", "sign", "ink", "transparent", "png", "paper", "clean", "exam", "portal", "kyc", "autograph")
    ),

    // Utility Tools
    ToolItem(
        id = "qr_studio",
        shortTitle = R.string.tool_qr_studio_short,
        title = R.string.tool_qr_studio,
        description = R.string.tool_qr_studio_desc,
        category = ToolCategory.UTILITIES,
        route = "qr_studio",
        keywords = listOf("qr", "barcode", "matrix", "wifi", "url", "link", "generator", "create", "code")
    ),
    ToolItem(
        id = "hash_verifier",
        shortTitle = R.string.tool_hash_verifier_short,
        title = R.string.tool_hash_verifier,
        description = R.string.tool_hash_verifier_desc,
        category = ToolCategory.UTILITIES,
        route = "hash_verifier",
        badge = R.string.badge_sha256,
        keywords = listOf("checksum", "hash", "md5", "sha1", "sha256", "sha512", "integrity", "verify", "digest", "compare")
    ),
    ToolItem(
        id = "json_tool",
        shortTitle = R.string.tool_json_tool_short,
        title = R.string.tool_json_tool,
        description = R.string.tool_json_tool_desc,
        category = ToolCategory.UTILITIES,
        route = "json_tool",
        keywords = listOf("json", "format", "prettify", "minify", "validate", "parse", "syntax", "indent", "beautify")
    ),
    ToolItem(
        id = "base64_studio",
        shortTitle = R.string.tool_base64_studio_short,
        title = R.string.tool_base64_studio,
        description = R.string.tool_base64_studio_desc,
        category = ToolCategory.UTILITIES,
        route = "base64_studio",
        keywords = listOf("base64", "encode", "decode", "b64", "text", "binary", "ascii", "string")
    ),
    ToolItem(
        id = "redact_studio",
        shortTitle = R.string.tool_redact_studio_short,
        title = R.string.tool_redact_studio,
        description = R.string.tool_redact_studio_desc,
        category = ToolCategory.UTILITIES,
        route = "redact_studio",
        badge = R.string.badge_privacy,
        keywords = listOf("redact", "censor", "blur", "mosaic", "blackout", "hide", "id", "passport", "privacy", "pdf", "screenshot")
    ),
    ToolItem(
        id = "zip_studio",
        shortTitle = R.string.tool_zip_studio_short,
        title = R.string.tool_zip_studio,
        description = R.string.tool_zip_studio_desc,
        category = ToolCategory.UTILITIES,
        route = "zip_studio",
        badge = R.string.badge_new,
        keywords = listOf("zip", "unzip", "archive", "compress", "extract", "bundle", "password", "aes", "folder")
    )
)

