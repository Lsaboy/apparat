package com.omniforge.apparat.core.jobs

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import com.omniforge.apparat.core.model.ProcessState
import java.io.File

/**
 * One finished output, newest first in [RecentResults.items]. [toolId] picks the title in the current
 * language; [toolTitle] is the title when it was made, for an id no tool has any more.
 */
data class RecentResult(val path: String, val toolId: String, val toolTitle: String, val at: Long) {
    val file: File get() = File(path)
}

/**
 * The last few outputs, shown on Home so a result isn't lost after leaving its screen. Outputs
 * live in cache/outputs, which is cleaned after a day, so entries expire on the same schedule.
 * Unlike the process-death restore in [ToolJobs], this survives a fresh launch.
 */
object RecentResults {

    const val MAX_ITEMS = 10
    const val MAX_AGE_MS = 24 * 60 * 60 * 1000L

    /** Tools with a single output file. Split and PDF-to-images make several, so they're left out. */
    private val recordedKeys = setOf(
        "pdf_shrink", "pdf_unlock", "pdf_protect", "pdf_stamp", "pdf_sign", "pdf_organize", "pdf_merge", "images_to_pdf", "image_shrink",
        "image_convert", "exif_strip", "document_scan", "audio_extract", "portal_photo",
        "video_shrink", "video_convert", "video_trim", "video_caption", "video_to_gif"
    )
    private const val PREFS = "recent_results"
    private const val KEY_ITEMS = "items"

    private var appContext: Context? = null

    /** Observable from Compose. */
    val items = mutableStateOf<List<RecentResult>>(emptyList())

    fun load(context: Context) {
        appContext = context.applicationContext
        items.value = decode(prefs()?.getString(KEY_ITEMS, null).orEmpty())
        refresh()
    }

    /** Called by [ToolJobs] when a job finishes. */
    internal fun record(key: String, toolTitle: String, state: ProcessState?) {
        if (key !in recordedKeys) return
        val success = state as? ProcessState.Success ?: return
        val entry = RecentResult(success.outputFile.absolutePath, key, toolTitle, System.currentTimeMillis())
        save(add(items.value, entry))
    }

    /** Drops entries whose file was deleted or has expired. */
    fun refresh() {
        val kept = prune(items.value, System.currentTimeMillis()) { File(it).let { f -> f.exists() && f.length() > 0L } }
        if (kept != items.value) save(kept)
    }

    fun clear() = save(emptyList())

    private fun save(list: List<RecentResult>) {
        items.value = list
        prefs()?.edit()?.putString(KEY_ITEMS, encode(list))?.apply()
    }

    private fun prefs() = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Puts [entry] first, removing an older entry for the same file, and keeps at most [max]. */
    fun add(list: List<RecentResult>, entry: RecentResult, max: Int = MAX_ITEMS): List<RecentResult> =
        (listOf(entry) + list.filter { it.path != entry.path }).take(max)

    fun prune(list: List<RecentResult>, now: Long, exists: (String) -> Boolean): List<RecentResult> =
        list.filter { now - it.at < MAX_AGE_MS && exists(it.path) }

    // One entry per line: time, path, tool id, title separated by tabs (none of them contains a tab or newline).
    fun encode(list: List<RecentResult>): String =
        list.joinToString("\n") { "${it.at}\t${it.path}\t${it.toolId}\t${it.toolTitle.replace('\t', ' ').replace('\n', ' ')}" }

    fun decode(text: String): List<RecentResult> = text.lineSequence().mapNotNull { line ->
        val parts = line.split('\t', limit = 4)
        val at = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        if (parts.size < 4 || parts[1].isEmpty()) return@mapNotNull null
        RecentResult(parts[1], parts[2], parts[3], at)
    }.toList()

    /** [justNow], [minutes] or [hours] since [at], in whatever words the caller passes. */
    fun ago(at: Long, now: Long, justNow: String, minutes: (Long) -> String, hours: (Long) -> String): String {
        val m = (now - at).coerceAtLeast(0L) / 60_000L
        return when {
            m < 1 -> justNow
            m < 60 -> minutes(m)
            else -> hours(m / 60)
        }
    }
}
