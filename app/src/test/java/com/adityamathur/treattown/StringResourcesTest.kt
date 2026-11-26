package com.adityamathur.treattown

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Checks every strings.xml in the app and feature modules: all 9 languages are complete,
 * format arguments match English, apostrophes are escaped and no banned word slipped in.
 */
class StringResourcesTest {

    private val root = File("..").canonicalFile
    private val modules = listOf("app", "feature/game", "feature/meta")
    private val locales = listOf("es", "pt-rBR", "hi", "in", "ru", "de", "fr", "tr")

    private data class Entry(val text: String, val translatable: Boolean)

    private fun read(file: File): Map<String, Entry> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).associate { i ->
            val e = nodes.item(i) as Element
            e.getAttribute("name") to Entry(e.textContent, e.getAttribute("translatable") != "false")
        }
    }

    private fun stringsFile(module: String, qualifier: String?) =
        File(root, "$module/src/main/res/values${qualifier?.let { "-$it" } ?: ""}/strings.xml")

    /** Positional arguments like %1$d / %2$s. Translations may reorder them or use one twice. */
    private fun args(text: String): Set<String> = Regex("%(\\d+)\\$([ds])").findAll(text).map { it.value }.toSortedSet()

    @TestFactory
    fun translationsAreCompleteAndMatchEnglish(): List<DynamicTest> = modules.flatMap { module ->
        val english = read(stringsFile(module, null)).filterValues { it.translatable }
        locales.map { locale ->
            DynamicTest.dynamicTest("$module values-$locale") {
                val file = stringsFile(module, locale)
                assertTrue(file.exists(), "missing $file")
                val translated = read(file)
                assertEquals(english.keys.sorted(), translated.keys.sorted(), "keys differ in $file")
                for ((key, entry) in english) {
                    val other = translated.getValue(key).text
                    assertEquals(args(entry.text), args(other), "format arguments differ for $key in $file")
                    assertTrue(other.isNotBlank(), "$key is empty in $file")
                }
            }
        }
    }

    @Test
    fun apostrophesAreEscaped() {
        allFiles().forEach { file ->
            read(file).forEach { (key, entry) ->
                assertTrue(!Regex("(?<!\\\\)'").containsMatchIn(entry.text), "unescaped apostrophe in $key ($file)")
            }
        }
    }

    @Test
    fun noBannedWords() {
        // Stored reversed so the words themselves never appear in the code.
        val banned = Regex(listOf("ydnac", "hsurc", "agas").joinToString("|") { it.reversed() }, RegexOption.IGNORE_CASE)
        allFiles().forEach { file ->
            read(file).forEach { (key, entry) ->
                assertTrue(!banned.containsMatchIn(entry.text), "banned word in $key ($file)")
            }
        }
    }

    private fun allFiles(): List<File> = modules.flatMap { m -> (listOf<String?>(null) + locales).map { stringsFile(m, it) } }.filter { it.exists() }
}
