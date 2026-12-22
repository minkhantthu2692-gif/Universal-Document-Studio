package com.universaldocumentstudio.app.audit

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.NodeList

/**
 * Static host-JVM guards for security and compatibility configuration that review can easily miss.
 *
 * These tests do not prove runtime behaviour; they pin the manifest and backup configuration that
 * must stay least-privilege and reproducible.
 */
class ProductionConfigAuditTest {

    @Test
    fun `manifest declares no permissions and only launcher aliases are exported`() {
        val manifest = parseXml("src/main/AndroidManifest.xml").documentElement

        assertEquals(0, manifest.getElementsByTagName("uses-permission").length)
        assertEquals(0, manifest.getElementsByTagName("permission").length)
        assertEquals(0, manifest.getElementsByTagName("service").length)
        assertEquals(0, manifest.getElementsByTagName("receiver").length)
        assertEquals(0, manifest.getElementsByTagName("provider").length)

        val application = manifest.getElementsByTagName("application").item(0) as Element
        assertEquals("false", application.getAttribute("android:allowBackup"))
        assertEquals("false", application.getAttribute("android:fullBackupContent"))
        assertEquals("@xml/data_extraction_rules", application.getAttribute("android:dataExtractionRules"))
        assertEquals("", application.getAttribute("android:networkSecurityConfig"))
        assertTrue(
            application.getAttribute("android:usesCleartextTraffic")
                .let { it.isEmpty() || it == "false" },
        )

        val activities = manifest.getElementsByTagName("activity")
        assertEquals(1, activities.length)
        val activity = activities.item(0) as Element
        assertEquals("false", activity.getAttribute("android:exported"))

        val aliases = manifest.getElementsByTagName("activity-alias")
        assertEquals(3, aliases.length)
        for (index in 0 until aliases.length) {
            val alias = aliases.item(index) as Element
            assertEquals("true", alias.getAttribute("android:exported"))
            val actions = aliasElements(alias, "action").map { it.getAttribute("android:name") }
            val categories = aliasElements(alias, "category").map { it.getAttribute("android:name") }
            assertEquals(listOf("android.intent.action.MAIN"), actions)
            assertEquals(listOf("android.intent.category.LAUNCHER"), categories)
        }
    }

    @Test
    fun `backup and device transfer rules exclude all app data`() {
        val rules = parseXml("src/main/res/xml/data_extraction_rules.xml").documentElement
        assertEquals("data-extraction-rules", rules.tagName)

        for (sectionName in listOf("cloud-backup", "device-transfer")) {
            val sections = rules.getElementsByTagName(sectionName)
            assertEquals("Expected one $sectionName section", 1, sections.length)
            val section = sections.item(0) as Element
            assertEquals(0, section.getElementsByTagName("include").length)
            val excludes = aliasElements(section, "exclude")
            assertEquals("Expected one root exclude in $sectionName", 1, excludes.size)
            assertEquals("root", excludes.single().getAttribute("domain"))
            assertEquals(".", excludes.single().getAttribute("path"))
        }
    }

    @Test
    fun `dependency catalog pins concrete versions without dynamic ranges`() {
        val catalog = listOf(
            File("gradle/libs.versions.toml"),
            File("../gradle/libs.versions.toml"),
        ).firstOrNull { it.isFile }
            ?: error("Could not locate gradle/libs.versions.toml")

        var inVersions = false
        var versionCount = 0
        val quotedValue = Regex("""=\s*"([^"]*)"""")
        for (rawLine in catalog.readLines()) {
            val line = rawLine.trim()
            if (line.startsWith("[")) {
                inVersions = line == "[versions]"
                continue
            }
            if (!inVersions || line.isEmpty() || line.startsWith("#")) continue
            val value = quotedValue.find(line)?.groupValues?.getOrNull(1) ?: continue
            versionCount += 1
            assertFalse(
                "Dynamic version '$value' is not allowed in libs.versions.toml",
                value.contains("+") || value.startsWith("latest.") || value.contains("["),
            )
        }
        assertTrue("Expected pinned versions in [versions]", versionCount > 0)
    }

    private fun aliasElements(parent: Element, tagName: String): List<Element> {
        val nodes: NodeList = parent.getElementsByTagName(tagName)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun parseXml(relativePath: String) =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(
            listOf(
                File(relativePath),
                File("app/$relativePath"),
            ).firstOrNull { it.isFile }
                ?: error("Could not locate $relativePath from ${File(".").absolutePath}"),
        )
}
