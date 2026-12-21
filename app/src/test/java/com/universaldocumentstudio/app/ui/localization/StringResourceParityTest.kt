package com.universaldocumentstudio.app.ui.localization

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class StringResourceParityTest {
    @Test
    fun everyTranslatableEnglishResourceExistsInMyanmar() {
        val english = loadResources("values")
        val myanmar = loadResources("values-my")

        val missingStrings = english.strings.keys - myanmar.strings.keys
        val extraStrings = myanmar.strings.keys - english.strings.keys
        assertEquals("Myanmar strings missing for: $missingStrings", emptySet<String>(), missingStrings)
        assertEquals("Myanmar strings without an English source: $extraStrings", emptySet<String>(), extraStrings)

        val missingPlurals = english.plurals.keys - myanmar.plurals.keys
        val extraPlurals = myanmar.plurals.keys - english.plurals.keys
        assertEquals("Myanmar plurals missing for: $missingPlurals", emptySet<String>(), missingPlurals)
        assertEquals("Myanmar plurals without an English source: $extraPlurals", emptySet<String>(), extraPlurals)
    }

    @Test
    fun formatArgumentsMatchBetweenEnglishAndMyanmar() {
        val english = loadResources("values")
        val myanmar = loadResources("values-my")

        for ((name, value) in english.strings) {
            val translated = myanmar.strings[name] ?: continue
            assertEquals(
                "Format arguments differ for string $name",
                formatArguments(value),
                formatArguments(translated),
            )
        }
        for ((name, quantities) in english.plurals) {
            val translated = myanmar.plurals[name] ?: continue
            val englishOther = quantities["other"]
            val myanmarOther = translated["other"]
            assertTrue("Missing 'other' quantity for English plural $name", englishOther != null)
            assertTrue("Missing 'other' quantity for Myanmar plural $name", myanmarOther != null)
            assertEquals(
                "Format arguments differ for plural $name",
                formatArguments(englishOther.orEmpty()),
                formatArguments(myanmarOther.orEmpty()),
            )
        }
    }

    private data class Resources(
        val strings: Map<String, String>,
        val plurals: Map<String, Map<String, String>>,
    )

    private fun loadResources(directory: String): Resources {
        val file = listOf(
            File("src/main/res/$directory/strings.xml"),
            File("app/src/main/res/$directory/strings.xml"),
        ).firstOrNull { it.isFile }
            ?: error("Could not locate $directory/strings.xml from ${File(".").absolutePath}")
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.documentElement.childNodes
        val strings = linkedMapOf<String, String>()
        val plurals = linkedMapOf<String, Map<String, String>>()
        for (index in 0 until nodes.length) {
            val element = nodes.item(index) as? Element ?: continue
            val name = element.getAttribute("name")
            when (element.tagName) {
                "string" -> {
                    if (element.getAttribute("translatable") != "false") {
                        strings[name] = element.textContent
                    }
                }

                "plurals" -> {
                    val quantities = linkedMapOf<String, String>()
                    val items = element.childNodes
                    for (itemIndex in 0 until items.length) {
                        val item = items.item(itemIndex) as? Element ?: continue
                        if (item.tagName == "item") {
                            quantities[item.getAttribute("quantity")] = item.textContent
                        }
                    }
                    plurals[name] = quantities
                }
            }
        }
        return Resources(strings, plurals)
    }

    private fun formatArguments(value: String): Set<Int> {
        val arguments = sortedSetOf<Int>()
        var nextImplicit = 1
        val matcher = FORMAT_ARGUMENT.findAll(value)
        for (match in matcher) {
            val explicit = match.groupValues[1].toIntOrNull()
            if (explicit != null) {
                arguments += explicit
            } else {
                arguments += nextImplicit
                nextImplicit += 1
            }
        }
        return arguments
    }

    private companion object {
        val FORMAT_ARGUMENT = Regex("%(\\d+\\$)?[a-zA-Z]")
    }
}
