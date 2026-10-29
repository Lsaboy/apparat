package com.omniforge.apparat.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLogTest {

    private fun entry(message: String, timeMillis: Long = 0L) = CrashLog.formatEntry(
        throwable = IllegalStateException(message),
        timeMillis = timeMillis,
        appVersion = "1.5.0 (10)",
        androidVersion = "14 (API 34)",
        device = "Google Pixel 7",
        threadName = "main"
    )

    @Test
    fun `entry has the details and the stack trace`() {
        val text = entry("boom")
        assertTrue(text.startsWith(CrashLog.ENTRY_MARKER))
        assertTrue(text.contains("App: 1.5.0 (10)"))
        assertTrue(text.contains("Device: Google Pixel 7"))
        assertTrue(text.contains("java.lang.IllegalStateException: boom"))
        assertTrue(text.contains("at com.omniforge.apparat.core.util.CrashLogTest"))
    }

    @Test
    fun `entries are counted and the newest time is found`() {
        val log = entry("one", 1_000L) + entry("two", 2_000_000_000_000L)
        assertEquals(2, CrashLog.countEntries(log))
        val last = CrashLog.lastEntryTime(log)!!
        assertTrue(last, last.startsWith("2033-05-18"))
    }

    @Test
    fun `friendly time drops the seconds and the zone`() {
        // Shown in the phone's own zone, so pin it for the test.
        val saved = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
        try {
            assertEquals("30 Oct 2026, 12:42", CrashLog.friendlyTime("2026-10-30 12:42:10 +0530"))
        } finally {
            java.util.TimeZone.setDefault(saved)
        }
        assertEquals("not a date", CrashLog.friendlyTime("not a date"))
    }

    @Test
    fun `empty log has no entries`() {
        assertEquals(0, CrashLog.countEntries(""))
        assertNull(CrashLog.lastEntryTime(""))
    }

    @Test
    fun `old entries are dropped whole to stay under the limit`() {
        val first = entry("first")
        val second = entry("second")
        val third = entry("third")
        val limit = second.length + third.length + 10
        val log = CrashLog.appendTrimmed(first + second, third, maxChars = limit)
        assertEquals(second + third, log)
    }

    @Test
    fun `one huge entry is cut, keeping its start`() {
        val big = entry("x".repeat(500))
        val log = CrashLog.appendTrimmed("", big, maxChars = 200)
        assertEquals(200, log.length)
        assertTrue(log.startsWith(CrashLog.ENTRY_MARKER))
    }
}
