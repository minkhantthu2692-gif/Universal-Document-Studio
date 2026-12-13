package com.universaldocumentstudio.app.spike.pptx

import android.os.Build
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.domain.ir.ChartKind
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.ElementType
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * P0.7 feasibility probe: runs the native PPTX package + SAX spike on Android and records package
 * structure, extraction results, preservation and memory behaviour. Test-only harness.
 */
@RunWith(AndroidJUnit4::class)
class PptxFeasibilityProbeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val assetContext = instrumentation.context
    private val workDir = File(context.cacheDir, "pptx-spike").apply { mkdirs() }
    private val results = mutableListOf<JSONObject>()

    @Test
    fun probePptxCorpus() {
        logEnvironment()
        probeBasic()
        probeGeneratedLarge()
        probeRepeatedImports()
        probeExternalSamples()
        writeReport()
    }

    private fun probeBasic() {
        val file = copyAsset("spike_basic.pptx")
        val before = memorySnapshot()
        val preservationRoot = File(workDir, "preserved-basic").apply { deleteRecursively() }
        val result = PptxImporter.import(file, preserveUnknownPartsTo = preservationRoot)

        val document = result.document
        val issues = DocumentIrValidator.validate(document)
        assertEquals(emptyList<String>(), issues.map { it.message })
        assertEquals(3, document.pages.size)
        assertEquals(960.0, document.pages[0].size.width, 0.01)
        assertEquals(540.0, document.pages[0].size.height, 0.01)
        val elements = document.pages.flatMap { it.elements }
        assertEquals(1, elements.count { it.type == ElementType.CHART })
        assertEquals(1, elements.count { it.type == ElementType.TABLE })
        assertEquals(2, elements.count { it.type == ElementType.IMAGE })
        assertEquals(1, elements.count { it.type == ElementType.GROUP })
        val chart = elements.first { it.type == ElementType.CHART }
        assertEquals(ChartKind.BAR, chart.chart?.kind)
        assertEquals(listOf("Q1", "Q2", "Q3"), chart.chart?.categories)
        assertEquals(listOf(10.0, 20.0, 30.0), chart.chart?.series?.first()?.values)
        val table = elements.first { it.type == ElementType.TABLE }
        assertEquals(3, table.table?.rows?.size)
        assertEquals(2, table.table?.columnCount)
        assertEquals(7, result.preservedUnknownParts.size)
        result.preservedUnknownParts.forEach { part ->
            val preserved = File(preservationRoot, part.relativePath)
            check(preserved.isFile && preserved.length() == part.byteSize)
        }
        val codes = result.unsupportedFeatures.map { it.code }.toSet()
        check(codes.contains("NOTES_SLIDE_NOT_IMPORTED"))
        check(codes.contains("MEDIA_CLIP"))
        check(codes.contains("HIDDEN_SLIDE"))
        results += describe("spike_basic.pptx", file, result, before)
    }

    private fun probeGeneratedLarge() {
        val file = File(workDir, "generated_large_80_slides.pptx")
        generateLargeDeck(file, slideCount = 80, shapesPerSlide = 20)
        val before = memorySnapshot()
        val start = SystemClock.elapsedRealtimeNanos()
        val result = PptxImporter.import(file)
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000L
        val after = memorySnapshot()
        assertEquals(emptyList<String>(), DocumentIrValidator.validate(result.document).map { it.message })
        assertEquals(80, result.document.pages.size)
        assertEquals(80 * 20, result.stats.textElementCount)
        assertTrue(result.stats.characterCount > 20_000)
        Log.i(
            TAG,
            "LARGE file=${file.length()}B importMs=$elapsedMs slides=${result.stats.slideCount} " +
                "shapes=${result.stats.shapeCount} chars=${result.stats.characterCount} " +
                "pssBefore=${before.pssKb} pssAfter=${after.pssKb}",
        )
        results += describe("generated_large_80_slides.pptx", file, result, before)
            .put("measuredElapsedMs", elapsedMs)
            .put("pssAfterKb", after.pssKb)
    }

    private fun probeRepeatedImports() {
        val file = copyAsset("spike_basic.pptx")
        val pssPoints = JSONArray()
        repeat(6) { index ->
            PptxImporter.import(file)
            val pss = memorySnapshot().pssKb
            pssPoints.put(pss)
            Log.i(TAG, "REPEAT index=$index pssKb=$pss")
        }
        results += JSONObject()
            .put("name", "repeat_import_6x")
            .put("repeatPssKb", pssPoints)
    }

    private fun probeExternalSamples() {
        val root = context.getExternalFilesDir(null) ?: return
        val directory = File(root, "pptx-spike/external")
        if (!directory.isDirectory) return
        directory.listFiles { file -> file.isFile && file.extension.equals("pptx", true) }
            ?.sortedBy { it.name }
            ?.forEach { file ->
                val result = runCatching { PptxImporter.import(file) }
                val entry = JSONObject()
                    .put("name", "external/${file.name}")
                    .put("sizeBytes", file.length())
                result.fold(
                    onSuccess = { imported ->
                        entry.put("imported", true)
                            .put("slideCount", imported.stats.slideCount)
                            .put("elementCount", imported.document.pages.sumOf { it.elements.size })
                            .put("characterCount", imported.stats.characterCount)
                            .put("unknownParts", JSONArray(imported.unknownParts.map { it.name }))
                            .put("unsupported", JSONArray(
                                imported.unsupportedFeatures.map { it.code },
                            ))
                            .put("elapsedMs", imported.stats.elapsedMs)
                            .put("irIssues", DocumentIrValidator.validate(imported.document).size)
                    },
                    onFailure = { error ->
                        entry.put("imported", false)
                            .put("error", "${error.javaClass.simpleName}: ${error.message}")
                    },
                )
                results += entry
                Log.i(TAG, "EXTERNAL $entry")
            }
    }

    private fun generateLargeDeck(file: File, slideCount: Int, shapesPerSlide: Int) {
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            fun putXml(name: String, build: StringBuilder.() -> Unit) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(buildString(build).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            putXml("[Content_Types].xml") {
                append("<?xml version=\"1.0\"?><Types xmlns=\"$CONTENT_TYPES_NS\">")
                append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-")
                append("package.relationships+xml\"/>")
                append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
                append("<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.")
                append("openxmlformats-officedocument.presentationml.presentation.main+xml\"/>")
                repeat(slideCount) { index ->
                    append("<Override PartName=\"/ppt/slides/slide${index + 1}.xml\" ")
                    append("ContentType=\"application/vnd.openxmlformats-officedocument.")
                    append("presentationml.slide+xml\"/>")
                }
                append("</Types>")
            }
            putXml("_rels/.rels") {
                append("<?xml version=\"1.0\"?><Relationships xmlns=\"$PACKAGE_RELATIONSHIP_NS\">")
                append("<Relationship Id=\"rId1\" Type=\"$DOC_REL_NS/officeDocument\" ")
                append("Target=\"ppt/presentation.xml\"/></Relationships>")
            }
            putXml("ppt/presentation.xml") {
                append("<?xml version=\"1.0\"?><p:presentation xmlns:p=\"$P_NS\" ")
                append("xmlns:r=\"$R_NS\"><p:sldIdLst>")
                repeat(slideCount) { index ->
                    append("<p:sldId id=\"${255 + index + 1}\" r:id=\"rIdSlide${index + 1}\"/>")
                }
                append("</p:sldIdLst><p:sldSz cx=\"12192000\" cy=\"6858000\"/></p:presentation>")
            }
            putXml("ppt/_rels/presentation.xml.rels") {
                append("<?xml version=\"1.0\"?><Relationships xmlns=\"$PACKAGE_RELATIONSHIP_NS\">")
                repeat(slideCount) { index ->
                    append("<Relationship Id=\"rIdSlide${index + 1}\" ")
                    append("Type=\"$DOC_REL_NS/slide\" ")
                    append("Target=\"slides/slide${index + 1}.xml\"/>")
                }
                append("</Relationships>")
            }
            repeat(slideCount) { slideIndex ->
                putXml("ppt/slides/slide${slideIndex + 1}.xml") {
                    append("<?xml version=\"1.0\"?><p:sld xmlns:p=\"$P_NS\" ")
                    append("xmlns:a=\"$A_NS\" xmlns:r=\"$R_NS\"><p:cSld><p:spTree>")
                    append("<p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/>")
                    append("<p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>")
                    repeat(shapesPerSlide) { shapeIndex ->
                        val id = shapeIndex + 2
                        val x = 400_000 + (shapeIndex % 4) * 2_800_000
                        val y = 1_200_000 + (shapeIndex / 4) * 1_000_000
                        append("<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" ")
                        append("name=\"Generated $id\"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>")
                        append("<p:spPr><a:xfrm><a:off x=\"$x\" y=\"$y\"/>")
                        append("<a:ext cx=\"2400000\" cy=\"800000\"/></a:xfrm>")
                        append("<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr>")
                        append("<p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r>")
                        append("<a:rPr lang=\"en-US\" sz=\"1400\"/>")
                        append("<a:t>Slide ${slideIndex + 1} shape ${shapeIndex + 1} generated text")
                        append(" for the PPTX spike memory probe.</a:t></a:r></a:p></p:txBody></p:sp>")
                    }
                    append("</p:spTree></p:cSld></p:sld>")
                }
            }
        }
    }

    private fun describe(
        name: String,
        file: File,
        result: PptxImportResult,
        before: MemorySnapshot,
    ): JSONObject = JSONObject()
        .put("name", name)
        .put("sizeBytes", file.length())
        .put("imported", true)
        .put("elapsedMs", result.stats.elapsedMs)
        .put("partCount", result.stats.partCount)
        .put("unknownPartCount", result.stats.unknownPartCount)
        .put("unknownParts", JSONArray(result.unknownParts.map { it.name }))
        .put("slideCount", result.stats.slideCount)
        .put("shapeCount", result.stats.shapeCount)
        .put("textElementCount", result.stats.textElementCount)
        .put("imageCount", result.stats.imageCount)
        .put("chartCount", result.stats.chartCount)
        .put("tableCount", result.stats.tableCount)
        .put("characterCount", result.stats.characterCount)
        .put("assetCount", result.document.assets.size)
        .put("elementCount", result.document.pages.sumOf { it.elements.size })
        .put("unsupported", JSONArray(result.unsupportedFeatures.map { it.code }))
        .put("warnings", JSONArray(result.warnings))
        .put("irIssues", DocumentIrValidator.validate(result.document).size)
        .put("pssBeforeKb", before.pssKb)
        .put("pssAfterKb", memorySnapshot().pssKb)

    private fun copyAsset(name: String): File {
        val target = File(workDir, name)
        assetContext.assets.open("pptx/$name").use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }

    private fun memorySnapshot(): MemorySnapshot {
        val info = Debug.MemoryInfo()
        Debug.getMemoryInfo(info)
        val runtime = Runtime.getRuntime()
        return MemorySnapshot(
            pssKb = info.totalPss,
            javaHeapKb = (runtime.totalMemory() - runtime.freeMemory()) / 1024,
        )
    }

    private fun logEnvironment() {
        val environment = JSONObject()
            .put("sdkInt", Build.VERSION.SDK_INT)
            .put("release", Build.VERSION.RELEASE)
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("buildFingerprint", Build.FINGERPRINT)
            .put("parser", "java.util.zip.ZipFile + javax.xml.parsers SAX")
        Log.i(TAG, "ENV $environment")
        results += JSONObject().put("environment", environment)
    }

    private fun writeReport() {
        val payload = JSONObject()
            .put("generatedAtEpochMs", System.currentTimeMillis())
            .put("results", JSONArray(results))
        val text = payload.toString(2)
        listOfNotNull(context.getExternalFilesDir(null), context.filesDir).forEach { root ->
            val directory = File(root, "pptx-spike").apply { mkdirs() }
            File(directory, "p0-7-report.json").writeText(text)
        }
        Log.i(TAG, "REPORT $text")
    }

    private data class MemorySnapshot(val pssKb: Int, val javaHeapKb: Long)

    private companion object {
        const val TAG = "PptxSpike"
        const val P_NS = "http://schemas.openxmlformats.org/presentationml/2006/main"
        const val A_NS = "http://schemas.openxmlformats.org/drawingml/2006/main"
        const val R_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        const val DOC_REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        const val CONTENT_TYPES_NS = "http://schemas.openxmlformats.org/package/2006/content-types"
        const val PACKAGE_RELATIONSHIP_NS =
            "http://schemas.openxmlformats.org/package/2006/relationships"
    }
}
