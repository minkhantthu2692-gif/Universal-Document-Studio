package com.universaldocumentstudio.app.bench

import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Host-JVM contract test for the P2.16 extraction benchmark corpus, thresholds and recorded
 * smoke baseline. It validates only repository data and never runs a recognizer or claims
 * accuracy. The Python harness has its own tests under `tools/bench/tests/`.
 */
class ExtractionBenchmarkCorpusTest {
    private fun projectRoot(): File {
        val start = System.getProperty("user.dir") ?: "."
        var current: File? = File(start).absoluteFile
        while (current != null) {
            if (File(current, "tools/bench/manifest.json").isFile) return current
            current = current.parentFile
        }
        return File(start)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(file.readBytes())
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun smokeManifestReferencesValidHashedCommittedFiles() {
        val root = projectRoot()
        val manifestFile = File(root, "tools/bench/manifest.json")
        assumeTrue("P2.16 benchmark manifest not found", manifestFile.isFile)
        val manifest = Json.parseToJsonElement(manifestFile.readText()).jsonObject
        assertEquals(1, manifest.getValue("schemaVersion").jsonPrimitive.int)
        assertEquals("repo-root", manifest.getValue("pathBase").jsonPrimitive.content)
        val samples = manifest.getValue("samples").jsonArray
        assertTrue("smoke corpus must contain samples", samples.isNotEmpty())
        val ids = HashSet<String>()
        val tracks = HashSet<String>()
        for (element in samples) {
            val sample = element.jsonObject
            val id = sample.getValue("id").jsonPrimitive.content
            assertTrue("duplicate sample id $id", ids.add(id))
            tracks.add(sample.getValue("track").jsonPrimitive.content)
            val file = File(root, sample.getValue("file").jsonPrimitive.content)
            assertTrue("missing corpus file $file", file.isFile)
            assertEquals("sha256 mismatch for $id", sha256(file), sample.getValue("sha256").jsonPrimitive.content)
            val provenance = sample.getValue("provenance").jsonObject
            assertEquals("synthetic", provenance.getValue("kind").jsonPrimitive.content)
            assertTrue(provenance.getValue("license").jsonPrimitive.content.isNotBlank())
            val groundTruth = sample.getValue("groundTruth")
            val structure = sample.getValue("structure")
            if (groundTruth !is kotlinx.serialization.json.JsonNull) {
                val ref = groundTruth.jsonObject
                val truthFile = File(root, ref.getValue("ref").jsonPrimitive.content)
                assertTrue("missing truth file $truthFile", truthFile.isFile)
                assertEquals(sha256(truthFile), ref.getValue("sha256").jsonPrimitive.content)
            }
            if (structure !is kotlinx.serialization.json.JsonNull) {
                val ref = structure.jsonObject
                val truthFile = File(root, ref.getValue("ref").jsonPrimitive.content)
                assertTrue("missing structure file $truthFile", truthFile.isFile)
                assertEquals(sha256(truthFile), ref.getValue("sha256").jsonPrimitive.content)
            }
        }
        for (required in listOf("printed_ocr", "preprocessing", "layout", "table", "math", "digital_text", "figure_chart", "malformed")) {
            assertTrue("missing track $required", tracks.contains(required))
        }
    }

    @Test
    fun everyThresholdStaysProposedWithoutInventedValues() {
        val root = projectRoot()
        val thresholdsFile = File(root, "tools/bench/thresholds.json")
        assumeTrue("P2.16 thresholds not found", thresholdsFile.isFile)
        val thresholds = Json.parseToJsonElement(thresholdsFile.readText()).jsonObject
        assertEquals(1, thresholds.getValue("schemaVersion").jsonPrimitive.int)
        val rules = thresholds.getValue("rules").jsonArray
        assertTrue(rules.isNotEmpty())
        for (element in rules) {
            val rule = element.jsonObject
            assertEquals("proposed", rule.getValue("status").jsonPrimitive.content)
            assertTrue("proposed rule must not carry a value", rule.getValue("value") is kotlinx.serialization.json.JsonNull)
            assertTrue(rule.getValue("minSamples").jsonPrimitive.int >= 10)
        }
    }

    @Test
    fun recordedSmokeBaselineIsHonestAndHasNoHeadlineScore() {
        val root = projectRoot()
        val summaryFile = File(root, "tools/bench/baselines/smoke-abstain-reference/summary.json")
        assumeTrue("P2.16 recorded baseline not found", summaryFile.isFile)
        val summary = Json.parseToJsonElement(summaryFile.readText()).jsonObject
        assertTrue(summary["headlineScore"] == null)
        val config = summary.getValue("config").jsonObject
        assertEquals("host", config.getValue("runMode").jsonPrimitive.content)
        assertEquals("abstain-reference", config.getValue("engine").jsonObject.getValue("id").jsonPrimitive.content)
        assertEquals(33, summary.getValue("corpus").jsonObject.getValue("samples").jsonPrimitive.int)
        val confidence = summary.getValue("confidence").jsonObject
        assertEquals("unmeasured", confidence.getValue("status").jsonPrimitive.content)
        val performance = summary.getValue("performance").jsonObject
        assertEquals("unmeasured", performance.getValue("status").jsonPrimitive.content)
        val critical = summary.getValue("criticalSlices").jsonObject
        for (label in listOf("printed_ocr.Mymr", "handwriting", "table.merged_cells", "expectation.known_unsupported", "missing_content")) {
            assertNotNull("missing critical slice $label", critical[label])
        }
        for (element in summary.getValue("thresholds").jsonArray) {
            val rule = element.jsonObject
            assertEquals("report_only_no_ratified_value", rule.getValue("evaluation").jsonPrimitive.content)
        }
        val robustness = summary.getValue("robustness").jsonObject
        assertEquals(33, robustness.getValue("failedSamples").jsonPrimitive.int)
        val referenceRuns = summary.getValue("sampleScores").jsonArray
        assertEquals(33, referenceRuns.size)
        assertTrue(referenceRuns.all { it.jsonObject.getValue("abstained").jsonPrimitive.boolean })
        assertNull(summary["overallAccuracy"])
    }
}
