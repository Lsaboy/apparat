package com.omniforge.apparat.engine.pdf

import java.nio.charset.Charset
import kotlin.math.atan2
import kotlin.math.sqrt

// Layout for page numbers and watermarks. Everything here works in "visible" coordinates: the page
// as a reader shows it (after /Rotate), origin bottom-left, in points. [visibleToUserMatrix] maps
// that onto the page's own coordinate space.

enum class NumberPosition(val label: String, val top: Boolean, val hAlign: Int) {
    TOP_LEFT("Top left", true, -1),
    TOP_CENTER("Top centre", true, 0),
    TOP_RIGHT("Top right", true, 1),
    BOTTOM_LEFT("Bottom left", false, -1),
    BOTTOM_CENTER("Bottom centre", false, 0),
    BOTTOM_RIGHT("Bottom right", false, 1)
}

enum class NumberFormat(val label: String) {
    PLAIN("1"),
    SLASH("1 / 10"),
    PAGE_OF("Page 1 of 10")
}

enum class PageNumberSize(val scale: Float) {
    SMALL(0.8f),
    MEDIUM(1.0f),
    LARGE(1.25f)
}

data class PageNumberOptions(
    val position: NumberPosition = NumberPosition.BOTTOM_CENTER,
    val format: NumberFormat = NumberFormat.PLAIN,
    val startAt: Int = 1,
    /** Leaves the first page (a cover) blank; it still counts, so page 2 shows startAt + 1. */
    val skipFirst: Boolean = false,
    val size: PageNumberSize = PageNumberSize.MEDIUM
)

enum class WatermarkSize(val label: String, val diagonalFraction: Float) {
    SMALL("Small", 0.35f),
    MEDIUM("Medium", 0.55f),
    LARGE("Large", 0.8f)
}

enum class WatermarkOpacity(val label: String, val alpha: Float) {
    LIGHT("Light", 0.15f),
    MEDIUM("Medium", 0.3f),
    STRONG("Strong", 0.5f)
}

data class WatermarkOptions(
    val text: String,
    val size: WatermarkSize = WatermarkSize.MEDIUM,
    val opacity: WatermarkOpacity = WatermarkOpacity.MEDIUM,
    val diagonal: Boolean = true
)

/** The label drawn on page [number] when the last page is numbered [last]. */
fun pageNumberLabel(format: NumberFormat, number: Int, last: Int): String = when (format) {
    NumberFormat.PLAIN -> "$number"
    NumberFormat.SLASH -> "$number / $last"
    NumberFormat.PAGE_OF -> "Page $number of $last"
}

/** Font size for page numbers: about 11 pt on A4 and Letter, scaled by [size] and page dimensions. */
fun pageNumberFontSize(
    visibleWidth: Float,
    visibleHeight: Float,
    size: PageNumberSize = PageNumberSize.MEDIUM
): Float {
    val base = (minOf(visibleWidth, visibleHeight) / 52f).coerceIn(7f, 16f)
    return if (size == PageNumberSize.MEDIUM) base else (base * size.scale).coerceIn(6f, 22f)
}

/** Distance of the page number from the page edges; about 10 mm on A4. */
fun pageNumberMargin(visibleWidth: Float, visibleHeight: Float): Float =
    (minOf(visibleWidth, visibleHeight) / 21f).coerceIn(12f, 48f)

/** Where the text's baseline starts for a page number [textWidth] wide at [fontSize]. */
fun pageNumberOrigin(
    position: NumberPosition,
    visibleWidth: Float,
    visibleHeight: Float,
    textWidth: Float,
    fontSize: Float,
    margin: Float
): Pair<Float, Float> {
    val x = when (position.hAlign) {
        -1 -> margin
        0 -> (visibleWidth - textWidth) / 2f
        else -> visibleWidth - margin - textWidth
    }
    // Cap height of Helvetica is ~0.72 em: keep the glyph tops [margin] from the top edge.
    val y = if (position.top) visibleHeight - margin - fontSize * 0.72f else margin
    return x to y
}

data class WatermarkLayout(
    val fontSize: Float,
    /** Rotation in radians, counter-clockwise. */
    val angle: Float,
    /** Page centre; the text is drawn centred on it. */
    val centerX: Float,
    val centerY: Float
)

/**
 * Sizes the watermark so its width is [size]'s share of the page diagonal (or of the width, when
 * not [diagonal]). [widthPerPoint] is the text's width at a font size of 1.
 */
fun watermarkLayout(
    visibleWidth: Float,
    visibleHeight: Float,
    widthPerPoint: Float,
    size: WatermarkSize,
    diagonal: Boolean
): WatermarkLayout {
    val span = if (diagonal) sqrt(visibleWidth * visibleWidth + visibleHeight * visibleHeight) else visibleWidth
    var fontSize = if (widthPerPoint > 0f) span * size.diagonalFraction / widthPerPoint else 0f
    // A single short word would otherwise fill the page vertically.
    fontSize = fontSize.coerceIn(8f, minOf(visibleWidth, visibleHeight) * 0.4f)
    val angle = if (diagonal) atan2(visibleHeight, visibleWidth) else 0f
    return WatermarkLayout(fontSize, angle, visibleWidth / 2f, visibleHeight / 2f)
}

private val winAnsi: Charset = Charset.forName("windows-1252")

/**
 * Why [text] can't be a watermark, or null when it can. The built-in PDF fonts only cover
 * Western European letters, so Hindi, ₹ and emoji are refused with a clear message.
 */
fun watermarkProblem(text: String): String? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return "Type the watermark text"
    if (trimmed.length > 60) return "Keep it under 60 characters"
    val encoder = winAnsi.newEncoder()
    val bad = trimmed.filter { it.isISOControl() || !encoder.canEncode(it) }.toSet()
    if (bad.isNotEmpty()) {
        return "Only English letters, numbers and common symbols work here. Can't use: ${bad.take(5).joinToString(" ")}"
    }
    return null
}

/**
 * The matrix (a, b, c, d, e, f) that maps visible coordinates onto the page's user space, for a
 * page with [rotation] (0, 90, 180 or 270, clockwise as PDF defines it) and the box at
 * [llx], [lly] sized [width] × [height] in user space.
 */
fun visibleToUserMatrix(rotation: Int, llx: Float, lly: Float, width: Float, height: Float): FloatArray =
    when (((rotation % 360) + 360) % 360) {
        90 -> floatArrayOf(0f, 1f, -1f, 0f, llx + width, lly)
        180 -> floatArrayOf(-1f, 0f, 0f, -1f, llx + width, lly + height)
        270 -> floatArrayOf(0f, -1f, 1f, 0f, llx, lly + height)
        else -> floatArrayOf(1f, 0f, 0f, 1f, llx, lly)
    }

/** True when the visible page is [height] wide, i.e. the page is turned on its side. */
fun isSideways(rotation: Int): Boolean = ((rotation % 360) + 360) % 360 in setOf(90, 270)
