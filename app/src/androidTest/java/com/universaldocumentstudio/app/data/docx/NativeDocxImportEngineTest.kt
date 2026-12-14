package com.universaldocumentstudio.app.data.docx

import android.os.Build
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.universaldocumentstudio.app.domain.docx.DocxImportOutcome
import com.universaldocumentstudio.app.domain.docx.DocxImportRequest
import com.universaldocumentstudio.app.domain.docx.DocxImportResult
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.ElementType
import kotlinx.coroutines.runBlocking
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
 * P2.2 instrumentation probe for native DOCX extraction and bounded-memory behavior.
 */
@RunWith(AndroidJUnit4::class)
class DocxFeasibilityProbeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val assetContext = instrumentation.context
    private val workDir = File(context.cacheDir, "docx-p2-2").apply { mkdirs() }
    private val results = mutableListOf<JSONObject>()

    @Test
    fun probeDocxCorpus() {
        logEnvironment()
        probeBasic()
        probeMixed()
        probeGeneratedLarge()
        probeRepeatedImports()
        probeExternalSamples()
        writeReport()
    }

    private fun probeBasic() {
        val file = copyAsset("spike_basic.docx")
        val before = memorySnapshot()
        val preservationRoot = File(workDir, "preserved-basic").apply { deleteRecursively() }
        val result = importDocx(file, preservationRoot)

        val document = result.document
        val issues = DocumentIrValidator.validate(document)
        val elements = document.sections.flatMap { it.elements }
        check(elements.count { it.type == ElementType.HEADING } == 2)
        check(elements.count { it.type == ElementType.TABLE } == 1)
        assertEquals(1, elements.count { it.type == ElementType.IMAGE })
        assertEquals(1, document.assets.size)
        check(result.unsupportedFeatures.none { it.code == "EMBEDDED_IMAGE_NOT_EXTRACTED" })
        check(result.preservedUnknownParts.isNotEmpty())
        result.preservedUnknownParts.forEach { part ->
            val preserved = File(preservationRoot, part.relativePath)
            check(preserved.isFile && preserved.length() == part.byteSize)
        }
        val text = elements.mapNotNull { it.text?.plainText }.joinToString("\n")
        check(text.contains("Universal Document Studio DOCX Spike"))
        check(text.contains("\u1019\u103c\u1014\u103a\u1019\u102c \u1005\u102c\u101e\u102c\u1038"))
        assertEquals(emptyList<String>(), issues.map { it.message })
        results += describe("spike_basic.docx", file, result, before)
    }

    private fun probeMixed() {
        val file = copyAsset("spike_mixed.docx")
        val result = importDocx(file)
        val codes = result.unsupportedFeatures.map { it.code }.toSet()
        check(codes.contains("CONTENT_CONTROL"))
        check(codes.contains("OMML_EQUATION"))
        check(codes.contains("FOOTNOTE_REFERENCE"))
        check(codes.contains("VERTICAL_MERGE"))
        assertEquals(emptyList<String>(), DocumentIrValidator.validate(result.document).map { it.message })
        results += describe("spike_mixed.docx", file, result, memorySnapshot())
    }

    private fun probeGeneratedLarge() {
        val file = File(workDir, "generated_large_2000_paragraphs.docx")
        generateLargeDocx(file, paragraphs = 2_000, tableRows = 200)
        val before = memorySnapshot()
        val start = SystemClock.elapsedRealtimeNanos()
        val result = importDocx(file)
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000L
        val after = memorySnapshot()
        assertEquals(emptyList<String>(), DocumentIrValidator.validate(result.document).map { it.message })
        assertEquals(2_000 + 200 * 4, result.stats.paragraphCount)
        assertEquals(1, result.stats.tableCount)
        check(result.stats.characterCount > 100_000)
        Log.i(
            TAG,
            "LARGE file=${file.length()}B importMs=$elapsedMs paragraphs=" +
                "${result.stats.paragraphCount} chars=${result.stats.characterCount} " +
                "pssBefore=${before.pssKb} pssAfter=${after.pssKb}",
        )
        results += describe("generated_large_2000_paragraphs.docx", file, result, before)
            .put("measuredElapsedMs", elapsedMs)
            .put("pssAfterKb", after.pssKb)
    }

    private fun probeRepeatedImports() {
        val file = copyAsset("spike_basic.docx")
        val pssPoints = JSONArray()
        repeat(6) { index ->
            importDocx(file)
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
        val directory = File(root, "docx-p2-2/external")
        if (!directory.isDirectory) return
        directory.listFiles { file -> file.isFile && file.extension.equals("docx", true) }
            ?.sortedBy { it.name }
            ?.forEach { file ->
                val result = runCatching { importDocx(file) }
                val entry = JSONObject()
                    .put("name", "external/${file.name}")
                    .put("sizeBytes", file.length())
                result.fold(
                    onSuccess = { imported ->
                        entry.put("imported", true)
                            .put("elementCount", imported.document.sections.sumOf {
                                it.elements.size
                            })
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

    private fun generateLargeDocx(file: File, paragraphs: Int, tableRows: Int) {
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
                append("<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.")
                append("openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>")
                append("</Types>")
            }
            putXml("_rels/.rels") {
                append("<?xml version=\"1.0\"?><Relationships xmlns=\"$PACKAGE_RELATIONSHIP_NS\">")
                append("<Relationship Id=\"rId1\" Type=\"$WORD_REL_NS/officeDocument\" ")
                append("Target=\"word/document.xml\"/></Relationships>")
            }
            putXml("word/styles.xml") {
                append("<?xml version=\"1.0\"?><w:styles xmlns:w=\"$WORD_NS\">")
                append("<w:style w:type=\"paragraph\" w:styleId=\"Heading1\">")
                append("<w:name w:val=\"heading 1\"/></w:style></w:styles>")
            }
            putXml("word/document.xml") {
                append("<?xml version=\"1.0\"?><w:document xmlns:w=\"$WORD_NS\"><w:body>")
                repeat(paragraphs) { index ->
                    append("<w:p>")
                    if (index % 50 == 0) {
                        append("<w:pPr><w:pStyle w:val=\"Heading1\"/></w:pPr>")
                    }
                    append("<w:r><w:t>Generated paragraph ${index + 1} with </w:t></w:r>")
                    append("<w:r><w:rPr><w:b/></w:rPr><w:t>bold</w:t></w:r>")
                    append("<w:r><w:t> runs for the DOCX spike memory probe.</w:t></w:r>")
                    append("</w:p>")
                }
                append("<w:tbl><w:tblGrid>")
                repeat(4) { append("<w:gridCol w:w=\"2000\"/>") }
                append("</w:tblGrid>")
                repeat(tableRows) { row ->
                    append("<w:tr>")
                    repeat(4) { column ->
                        append("<w:tc><w:p><w:r><w:t>R${row + 1}C${column + 1}</w:t></w:r>")
                        append("</w:p></w:tc>")
                    }
                    append("</w:tr>")
                }
                append("</w:tbl>")
                append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/></w:sectPr>")
                append("</w:body></w:document>")
            }
        }
    }

    private fun describe(
        name: String,
        file: File,
        result: DocxImportResult,
        before: MemorySnapshot,
    ): JSONObject = JSONObject()
        .put("name", name)
        .put("sizeBytes", file.length())
        .put("imported", true)
        .put("elapsedMs", result.stats.elapsedMs)
        .put("partCount", result.stats.partCount)
        .put("unknownPartCount", result.stats.unknownPartCount)
        .put("unknownParts", JSONArray(result.unknownParts.map { it.name }))
        .put("paragraphCount", result.stats.paragraphCount)
        .put("tableCount", result.stats.tableCount)
        .put("imageCount", result.stats.imageCount)
        .put("characterCount", result.stats.characterCount)
        .put("assetCount", result.document.assets.size)
        .put("elementCount", result.document.sections.sumOf { it.elements.size })
        .put("unsupported", JSONArray(result.unsupportedFeatures.map { it.code }))
        .put("warnings", JSONArray(result.warnings))
        .put("irIssues", DocumentIrValidator.validate(result.document).size)
        .put("pssBeforeKb", before.pssKb)
        .put("pssAfterKb", memorySnapshot().pssKb)

    private fun copyAsset(name: String): File {
        val target = File(workDir, name)
        assetContext.assets.open("docx/$name").use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }

    private fun importDocx(
        file: File,
        preserveTo: File? = null,
    ): DocxImportResult = runBlocking {
        val preservationDirectory = preserveTo
            ?: File(workDir, "preserved-${System.nanoTime()}")
        val assetsDirectory = File(workDir, "assets-${System.nanoTime()}")
        try {
            when (
                val outcome = NativeDocxImportEngine().extract(
                    DocxImportRequest(
                        sourceFile = file,
                        preserveUnknownPartsTo = preservationDirectory,
                        embeddedAssetsTo = assetsDirectory,
                    ),
                )
            ) {
                is DocxImportOutcome.Success -> outcome.extraction
                is DocxImportOutcome.Unsupported ->
                    error("DOCX import reported unsupported: ${outcome.reason}")
                is DocxImportOutcome.Failure ->
                    error("DOCX import failed: ${outcome.reason} (${outcome.detail.orEmpty()})")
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
            val directory = File(root, "docx-p2-2").apply { mkdirs() }
            File(directory, "p2-2-report.json").writeText(text)
        }
        Log.i(TAG, "REPORT $text")
    }

    private data class MemorySnapshot(val pssKb: Int, val javaHeapKb: Long)

    private companion object {
        const val TAG = "DocxImport"
        const val WORD_REL_NS =
            "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    }
}
