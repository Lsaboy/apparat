package com.omniforge.apparat.core.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class TranslationsTest {

    private val res = File("src/main/res")
    private val placeholder = Regex("""%(?:\d+\$)?[-#+0,]*\d*(?:\.\d+)?[a-zA-Z%]""")

    private fun strings(file: File): Map<String, String> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.childNodes
        return (0 until nodes.length).map { nodes.item(it) }.filter { it.nodeName == "string" }.associate {
            it.attributes.getNamedItem("name").nodeValue to it.textContent
        }
    }

    private fun languages() = res.listFiles().orEmpty().filter {
        it.name.startsWith("values-") && File(it, "strings.xml").exists()
    }

    private fun placeholders(text: String) = placeholder.findAll(text).map { it.value }.sorted().toList()

    /** A translated string with different arguments crashes or misprints when it's formatted. */
    @Test
    fun everyTranslationTakesTheSameArgumentsAsEnglish() {
        val english = strings(File(res, "values/strings.xml"))
        for (language in languages()) {
            for ((name, text) in strings(File(language, "strings.xml"))) {
                val source = english[name] ?: continue
                assertEquals("${language.name}/$name", placeholders(source), placeholders(text))
            }
        }
    }

    @Test
    fun everyOfferedLanguageIsDeclaredAndTranslated() {
        val config = File(res, "xml/locales_config.xml").readText()
        val filters = File("build.gradle.kts").readLines().first { it.contains("localeFilters") }
        for (tag in AppLanguage.NATIVE_NAMES.keys) {
            assertTrue("$tag missing from locales_config", config.contains("android:name=\"$tag\""))
            if (tag != "en") assertTrue("$tag has no strings", File(res, "values-$tag/strings.xml").exists())
            assertTrue("$tag missing from localeFilters", filters.contains("\"$tag\""))
        }
    }
}
