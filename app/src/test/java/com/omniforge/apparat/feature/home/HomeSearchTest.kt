package com.omniforge.apparat.feature.home

import com.omniforge.apparat.R
import com.omniforge.apparat.core.model.ALL_TOOLS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class HomeSearchTest {

    /** The English strings, keyed by resource id, read straight from values/strings.xml. */
    private val english: Map<Int, String> by lazy {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/strings.xml"))
        val nodes = doc.getElementsByTagName("string")
        val byName = (0 until nodes.length).associate { i ->
            val node = nodes.item(i)
            node.attributes.getNamedItem("name").nodeValue to node.textContent
        }
        R.string::class.java.fields.mapNotNull { field ->
            byName[field.name]?.let { field.getInt(null) to it }
        }.toMap()
    }

    private fun searchTools(query: String): List<com.omniforge.apparat.core.model.ToolItem> {
        val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return ALL_TOOLS.filter { tool ->
            tokens.isEmpty() || tokens.all { token -> tool.matches(token) { english.getValue(it) } }
        }.sortedBy { it.titleMisses(tokens) { id -> english.getValue(id) } }
    }

    @Test
    fun titleMatchesComeFirst() {
        assertEquals("portal_photo", searchTools("portal").first().id)
        assertEquals("pdf_sign", searchTools("sign").first().id)
    }

    @Test
    fun testAllToolsCount() {
        assertEquals(27, ALL_TOOLS.size)
    }

    @Test
    fun testMultiWordSearchMatchesKeywords() {
        val results = searchTools("merge pdf")
        assertTrue(results.any { it.id == "images_to_pdf" })
    }

    @Test
    fun testTrailingSpaceSearch() {
        val results = searchTools("jpg ")
        assertTrue(results.any { it.id == "image_convert" })
        assertTrue(results.any { it.id == "image_shrink" })
        assertTrue(results.any { it.id == "images_to_pdf" })
    }

    @Test
    fun testVerbSearch() {
        val resizeResults = searchTools("resize")
        assertTrue(resizeResults.any { it.id == "image_shrink" })
        assertTrue(resizeResults.any { it.id == "video_shrink" })

        val cutResults = searchTools("cut")
        assertTrue(cutResults.any { it.id == "video_trim" })
        assertTrue(cutResults.any { it.id == "pdf_split" })
    }

    @Test
    fun testEmptySearchMatchesAll() {
        assertEquals(27, searchTools("").size)
        assertEquals(27, searchTools("   ").size)
    }
}
