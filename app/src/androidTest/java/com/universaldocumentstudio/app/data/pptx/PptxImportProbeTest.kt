package com.universaldocumentstudio.app.data.pptx

import android.os.Build
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.ElementType
import com.universaldocumentstudio.app.domain.pptx.PptxImportOutcome
import com.universaldocumentstudio.app.domain.pptx.PptxImportRequest
import com.universaldocumentstudio.app.domain.pptx.PptxImportResult
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P2.3 instrumentation probe for native PPTX slide/text/shape extraction and bounded-memory
 * behavior. Compiled with the debug AndroidTest variant; run on a connected device.
 */
@RunWith(AndroidJUnit4::class)
class PptxImportProbeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val assetContext = instrumentation.context
    private val workDir = File(context.cacheDir, "pptx-p2-3").apply { mkdirs() }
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
        val result = importPptx(file, preservationRoot)

        val document = result.document
        val issues = DocumentIrValidator.validate(document)
        val elements = document.pages.flatMap { it.elements }
        assertEquals(3, document.pages.size)
        assertEquals(5, result.stats.shapeCount)
        assertEquals(9, result.stats.textElementCount)
        assertEquals(1, result.stats.imageCount)
        assertEquals(1, elements.count { it.type == ElementType.IMAGE })
        check(elements.none { it.type == ElementType.CHART })
        check(elements.none { it.type == ElementType.TABLE })
        assertEquals(1, document.assets.size)
        check(result.unsupportedFeatures.none { it.code == "EMBEDDED_IMAGE_NOT_EXTRACTED" })
        check(result.unsupportedFeatures.any { it.code == "HIDDEN_SLIDE" })
        check(result.unsupportedFeatures.any { it.code == "MEDIA_CLIP" })
        assertEquals(11, result.preservedUnknownParts.size)
        result.preservedUnknownParts.forEach { part ->
            val preserved = File(preservationRoot, part.relativePath)
            check(preserved.isFile && preserved.length() == part.byteSize)
        }
        val text = elements.mapNotNull { it.text?.plainText }.joinToString("\n")
        check(text.contains("Universal Document Studio PPTX Spike"))
        check(text.contains("\u1019\u103c\u1014\u103a\u1019\u102c \u1010\u1004\u103a\u101e\u102c\u1038"))
        assertEquals(emptyList<String>(), issues.map { it.message })
        results += describe("spike_basic.pptx", file, result, before)
    }

    private fun probeGeneratedLarge() {
        val slideCount = 300
        val file = File(workDir, "generated_${slideCount}_slides.pptx")
        generateLargePptx(file, slideCount)
        val before = memorySnapshot()
        val start = SystemClock.elapsedRealtimeNanos()
        val result = importPptx(file)
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000L
        val after = memorySnapshot()
        assertEquals(emptyList<String>(), DocumentIrValidator.validate(result.document).map { it.message })
        assertEquals(slideCount, result.stats.slideCount)
        assertEquals(slideCount, result.stats.shapeCount)
        assertEquals(slideCount * 3, result.stats.textElementCount)
        check(result.stats.characterCount > 10_000)
        Log.i(
            TAG,
            "LARGE file=${file.length()}B importMs=$elapsedMs slides=${result.stats.slideCount} " +
                "shapes=${result.stats.shapeCount} chars=${result.stats.characterCount} " +
                "pssBefore=${before.pssKb} pssAfter=${after.pssKb}",
        )
        results += describe("generated_${slideCount}_slides.pptx", file, result, before)
            .put("measuredElapsedMs", elapsedMs)
            .put("pssAfterKb", after.pssKb)
    }

    private fun probeRepeatedImports() {
        val file = copyAsset("spike_basic.pptx")
        val pssPoints = JSONArray()
        repeat(6) { index ->
            importPptx(file)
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
        val directory = File(root, "pptx-p2-3/external")
        if (!directory.isDirectory) return
        directory.listFiles { file -> file.isFile && file.extension.equals("pptx", true) }
            ?.sortedBy { it.name }
            ?.forEach { file ->
                val result = runCatching { importPptx(file) }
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

    private fun generateLargePptx(file: File, slideCount: Int) {
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            fun putXml(name: String, build: StringBuilder.() -> Unit) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(buildString(build).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            putXml("[Content_Types].xml") {
                append("<?xml version=\"1.0\"?><Types xmlns=\"$CONTENT_TYPES_NS\">")
                append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
                append("</Types>")
            }
            putXml("_rels/.rels") {
                append("<?xml version=\"1.0\"?><Relationships xmlns=\"$PACKAGE_REL_NS\">")
                append("<Relationship Id=\"rId1\" Type=\"$OFFICE_REL_NS/officeDocument\" ")
                append("Target=\"ppt/presentation.xml\"/></Relationships>")
            }
            putXml("ppt/presentation.xml") {
                append("<?xml version=\"1.0\"?><p:presentation xmlns:p=\"$PRESENTATION_NS\" ")
                append("xmlns:r=\"$OFFICE_REL_NS\"><p:sldIdLst>")
                repeat(slideCount) { index ->
                    append("<p:sldId id=\"${256 + index}\" r:id=\"rId${index + 1}\"/>")
                }
                append("</p:sldIdLst><p:sldSz cx=\"12192000\" cy=\"6858000\"/></p:presentation>")
            }
            putXml("ppt/_rels/presentation.xml.rels") {
                append("<?xml version=\"1.0\"?><Relationships xmlns=\"$PACKAGE_REL_NS\">")
                repeat(slideCount) { index ->
                    append("<Relationship Id=\"rId${index + 1}\" Type=\"$OFFICE_REL_NS/slide\" ")
                    append("Target=\"slides/slide${index + 1}.xml\"/>")
                }
                append("</Relationships>")
            }
            repeat(slideCount) { index ->
                putXml("ppt/slides/slide${index + 1}.xml") {
                    append("<?xml version=\"1.0\"?><p:sld xmlns:p=\"$PRESENTATION_NS\" ")
                    append("xmlns:a=\"$DRAWING_NS\"><p:cSld><p:spTree>")
                    append("<p:sp><p:nvSpPr><p:cNvPr id=\"2\" name=\"Title\"/>")
                    append("<p:cNvSpPr/><p:nvPr><p:ph type=\"title\"/></p:nvPr></p:nvSpPr>")
                    append("<p:spPr><a:xfrm><a:off x=\"838200\" y=\"365125\"/>")
                    append("<a:ext cx=\"10515600\" cy=\"1000000\"/></a:xfrm>")
                    append("<a:prstGeom prst=\"rect\"/></p:spPr><p:txBody><a:p><a:r>")
                    append("<a:t>Generated slide ${index + 1}</a:t></a:r></a:p></p:txBody></p:sp>")
                    append("<p:sp><p:nvSpPr><p:cNvPr id=\"3\" name=\"Body\"/>")
                    append("<p:cNvSpPr/><p:nvPr><p:ph type=\"body\"/></p:nvPr></p:nvSpPr>")
                    append("<p:spPr><a:xfrm><a:off x=\"838200\" y=\"1800000\"/>")
                    append("<a:ext cx=\"6000000\" cy=\"900000\"/></a:xfrm>")
                    append("<a:prstGeom prst=\"rect\"/></p:spPr><p:txBody><a:p><a:r>")
                    append("<a:t>Body paragraph with </a:t></a:r><a:r><a:rPr b=\"1\"/>")
                    append("<a:t>bold</a:t></a:r></a:p></p:txBody></p:sp>")
                    append("<p:sp><p:nvSpPr><p:cNvPr id=\"4\" name=\"Box\"/>")
                    append("<p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr>")
                    append("<a:xfrm><a:off x=\"6500000\" y=\"1800000\"/>")
                    append("<a:ext cx=\"2400000\" cy=\"1200000\"/></a:xfrm>")
                    append("<a:prstGeom prst=\"roundRect\"/><a:solidFill>")
                    append("<a:srgbClr val=\"1F5C99\"/></a:solidFill></p:spPr><p:txBody>")
                    append("<a:p><a:r><a:t>Decision ${index + 1}</a:t></a:r></a:p>")
                    append("</p:txBody></p:sp>")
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

    private fun importPptx(
        file: File,
        preserveTo: File? = null,
    ): PptxImportResult = runBlocking {
        val preservationDirectory = preserveTo
            ?: File(workDir, "preserved-${System.nanoTime()}")
        val assetsDirectory = File(workDir, "assets-${System.nanoTime()}")
        try {
            when (
                val outcome = NativePptxImportEngine().extract(
                    PptxImportRequest(
                        sourceFile = file,
                        preserveUnknownPartsTo = preservationDirectory,
                        embeddedAssetsTo = assetsDirectory,
                    ),
                )
            ) {
                is PptxImportOutcome.Success -> outcome.extraction
                is PptxImportOutcome.Unsupported ->
                    error("PPTX import reported unsupported: ${outcome.reason}")
                is PptxImportOutcome.Failure ->
                    error("PPTX import failed: ${outcome.reason} (${outcome.detail.orEmpty()})")
            }
        } finally {
            if (preserveTo == null) preservationDirectory.deleteRecursively()
            assetsDirectory.deleteRecursively()
        }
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
            val directory = File(root, "pptx-p2-3").apply { mkdirs() }
            File(directory, "p2-3-report.json").writeText(text)
        }
        Log.i(TAG, "REPORT $text")
    }

    private data class MemorySnapshot(val pssKb: Int, val javaHeapKb: Long)

    private companion object {
        const val TAG = "PptxImport"
        const val PRESENTATION_NS =
            "http://schemas.openxmlformats.org/presentationml/2006/main"
        const val DRAWING_NS = "http://schemas.openxmlformats.org/drawingml/2006/main"
        const val OFFICE_REL_NS =
            "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        const val PACKAGE_REL_NS =
            "http://schemas.openxmlformats.org/package/2006/relationships"
        const val CONTENT_TYPES_NS =
            "http://schemas.openxmlformats.org/package/2006/content-types"
    }
}
