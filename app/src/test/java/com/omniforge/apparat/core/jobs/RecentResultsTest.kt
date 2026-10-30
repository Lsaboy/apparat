package com.omniforge.apparat.core.jobs

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentResultsTest {

    private fun ago(at: Long, now: Long) =
        RecentResults.ago(at, now, "just now", { "$it min ago" }, { "$it h ago" })


    private fun result(path: String, at: Long = 0L, title: String = "Compress PDF") = RecentResult(path, "pdf_shrink", title, at)

    @Test
    fun `newest goes first and the same file is not listed twice`() {
        val list = listOf(result("/a", 1), result("/b", 2))
        val updated = RecentResults.add(list, result("/b", 3))
        assertEquals(listOf("/b", "/a"), updated.map { it.path })
        assertEquals(3L, updated.first().at)
    }

    @Test
    fun `list is capped`() {
        var list = emptyList<RecentResult>()
        repeat(15) { list = RecentResults.add(list, result("/$it", it.toLong())) }
        assertEquals(RecentResults.MAX_ITEMS, list.size)
        assertEquals("/14", list.first().path)
    }

    @Test
    fun `missing and expired files are dropped`() {
        val now = RecentResults.MAX_AGE_MS + 1_000L
        val list = listOf(result("/fresh", now - 1_000L), result("/old", 0L), result("/gone", now))
        val kept = RecentResults.prune(list, now) { it != "/gone" }
        assertEquals(listOf("/fresh"), kept.map { it.path })
    }

    @Test
    fun `entries survive encoding and bad lines are skipped`() {
        val list = listOf(result("/x/out.pdf", 5L, "Compress PDF"), result("/y/clip.mp4", 6L, "Trim\tVideo"))
        val decoded = RecentResults.decode(RecentResults.encode(list) + "\ngarbage\n\t\t")
        assertEquals(listOf("/x/out.pdf", "/y/clip.mp4"), decoded.map { it.path })
        assertEquals("Trim Video", decoded[1].toolTitle)
        assertEquals("pdf_shrink", decoded[1].toolId)
        assertEquals(emptyList<RecentResult>(), RecentResults.decode(""))
    }

    @Test
    fun `age reads in minutes then hours`() {
        assertEquals("just now", ago(0L, 30_000L))
        assertEquals("5 min ago", ago(0L, 5 * 60_000L))
        assertEquals("3 h ago", ago(0L, 3 * 3_600_000L + 120_000L))
    }
}
