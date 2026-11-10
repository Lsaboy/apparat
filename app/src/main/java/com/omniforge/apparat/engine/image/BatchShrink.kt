package com.omniforge.apparat.engine.image

// Naming and wording for Batch Photo Shrink, kept apart from the screen so they can be unit-tested.

/** Most photos one batch takes; a portal form rarely asks for more than a handful. */
const val BATCH_SHRINK_MAX_PHOTOS = 50

/**
 * Save names for a batch, in order: "<name>_shrunk.jpg", with " (2)", " (3)" … added when two
 * photos share a name (e.g. IMG_0001.jpg from two folders). Blank names fall back to "photo".
 */
fun batchShrinkSaveNames(originalNames: List<String?>): List<String> = batchSaveNames(originalNames, "_shrunk", "jpg")

/** Like [batchShrinkSaveNames], with any [suffix] and [extension] (e.g. "_converted", "png"). */
fun batchSaveNames(originalNames: List<String?>, suffix: String, extension: String): List<String> {
    val used = mutableSetOf<String>()
    return originalNames.map { original ->
        val base = original?.substringBeforeLast('.')?.trim()?.takeIf { it.isNotEmpty() } ?: "photo"
        var candidate = "$base$suffix.$extension"
        var n = 2
        while (!used.add(candidate.lowercase())) {
            candidate = "$base$suffix ($n).$extension"
            n++
        }
        candidate
    }
}

/** One line on how the batch went, e.g. "All 4 photos are under 100 KB." */
fun batchShrinkSummary(fitCount: Int, overCount: Int, failedCount: Int, limitKb: Int): String {
    val total = fitCount + overCount + failedCount
    fun photos(n: Int) = if (n == 1) "1 photo" else "$n photos"
    if (total == 0) return "No photos were shrunk."
    if (fitCount == total) {
        return if (total == 1) "The photo is under $limitKb KB." else "All $total photos are under $limitKb KB."
    }
    val parts = mutableListOf<String>()
    if (fitCount > 0) parts += "${photos(fitCount)} under $limitKb KB"
    if (overCount > 0) parts += "${photos(overCount)} couldn't get that small"
    if (failedCount > 0) parts += "${photos(failedCount)} couldn't be read"
    return parts.joinToString(", ").replaceFirstChar { it.uppercase() } + "."
}
