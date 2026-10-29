package com.omniforge.apparat.core.util

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes uncaught exceptions to a file in app storage. The app has no internet permission, so
 * this is the only way to see a crash from a real phone: Settings → Share crash log.
 */
object CrashLog {

    const val ENTRY_MARKER = "=== Apparat crash"

    /** Keeps the log small; the oldest crashes are dropped first. */
    const val MAX_CHARS = 64 * 1024

    private const val FILE_NAME = "crash_log.txt"
    private const val TIME_PATTERN = "yyyy-MM-dd HH:mm:ss Z"

    fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    /** Records the crash, then hands it to the previous handler so Android still closes the app. */
    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { record(appContext, thread.name, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun record(context: Context, threadName: String, throwable: Throwable) {
        val version = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.versionName} (${info.longVersionCode})"
        }.getOrDefault("unknown")
        val entry = formatEntry(
            throwable = throwable,
            timeMillis = System.currentTimeMillis(),
            appVersion = version,
            androidVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            device = "${Build.MANUFACTURER} ${Build.MODEL}",
            threadName = threadName
        )
        val log = file(context)
        val existing = if (log.exists()) log.readText() else ""
        log.writeText(appendTrimmed(existing, entry))
    }

    fun formatEntry(
        throwable: Throwable,
        timeMillis: Long,
        appVersion: String,
        androidVersion: String,
        device: String,
        threadName: String
    ): String {
        val time = SimpleDateFormat(TIME_PATTERN, Locale.US).format(Date(timeMillis))
        return buildString {
            appendLine("$ENTRY_MARKER $time ===")
            appendLine("App: $appVersion")
            appendLine("Android: $androidVersion")
            appendLine("Device: $device")
            appendLine("Thread: $threadName")
            appendLine()
            appendLine(throwable.stackTraceToString().trimEnd())
            appendLine()
        }
    }

    /** Adds [entry] at the end and drops whole old entries until the log fits in [maxChars]. */
    fun appendTrimmed(existing: String, entry: String, maxChars: Int = MAX_CHARS): String {
        var log = existing + entry
        while (log.length > maxChars) {
            val next = log.indexOf(ENTRY_MARKER, startIndex = 1)
            // A single entry bigger than the limit: keep its start, which has the exception.
            if (next < 0) return log.take(maxChars)
            log = log.substring(next)
        }
        return log
    }

    fun countEntries(log: String): Int =
        log.lineSequence().count { it.startsWith(ENTRY_MARKER) }

    /** "2026-10-30 12:42:10 +0530" from the newest entry, or null when the log is empty. */
    fun lastEntryTime(log: String): String? =
        log.lineSequence().lastOrNull { it.startsWith(ENTRY_MARKER) }
            ?.removePrefix(ENTRY_MARKER)?.removeSuffix("===")?.trim()

    /** "30 Oct 2026, 12:42" for the Settings card; the raw text if it can't be read. */
    fun friendlyTime(raw: String): String = runCatching {
        val parsed = SimpleDateFormat(TIME_PATTERN, Locale.US).parse(raw)!!
        SimpleDateFormat("d MMM yyyy, HH:mm", Locale.US).format(parsed)
    }.getOrDefault(raw)

    fun read(context: Context): String = file(context).takeIf { it.exists() }?.readText().orEmpty()

    fun clear(context: Context) {
        file(context).delete()
    }

    /** Copies the log to a nicely named file in cache and opens the share sheet. */
    fun share(context: Context) {
        val copy = File(context.cacheDir, "apparat_crash_log.txt")
        file(context).copyTo(copy, overwrite = true)
        FileUtils.shareFile(context, copy, "text/plain")
    }
}
