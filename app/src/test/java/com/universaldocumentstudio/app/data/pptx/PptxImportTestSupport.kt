package com.universaldocumentstudio.app.data.pptx

import com.universaldocumentstudio.app.domain.pptx.PptxImportOutcome
import com.universaldocumentstudio.app.domain.pptx.PptxImportRequest
import com.universaldocumentstudio.app.domain.pptx.PptxImportResult
import com.universaldocumentstudio.app.domain.pptx.PptxReadLimits
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.rules.TemporaryFolder

internal class PptxImportTestSupport(
    private val temporaryFolder: TemporaryFolder,
) {
    private val engine = NativePptxImportEngine()
    private var preservationIndex = 0
    private var assetsIndex = 0

    fun outcome(
        file: File,
        limits: PptxReadLimits = PptxReadLimits(),
        preserveTo: File = temporaryFolder.newFolder("preserved-${preservationIndex++}"),
        assetsTo: File = temporaryFolder.newFolder("assets-${assetsIndex++}"),
        request: (PptxImportRequest) -> PptxImportRequest = { it },
    ): PptxImportOutcome = runBlocking {
        engine.extract(
            request(
                PptxImportRequest(
                    sourceFile = file,
                    preserveUnknownPartsTo = preserveTo,
                    embeddedAssetsTo = assetsTo,
                    limits = limits,
                ),
            ),
        )
    }

    fun success(
        file: File,
        limits: PptxReadLimits = PptxReadLimits(),
        preserveTo: File = temporaryFolder.newFolder("preserved-${preservationIndex++}"),
        assetsTo: File = temporaryFolder.newFolder("assets-${assetsIndex++}"),
    ): PptxImportResult = when (val result = outcome(file, limits, preserveTo, assetsTo)) {
        is PptxImportOutcome.Success -> result.extraction
        is PptxImportOutcome.Unsupported -> error("Expected success but was unsupported: $result")
        is PptxImportOutcome.Failure -> error("Expected success but failed: $result")
    }

    fun failure(
        file: File,
        limits: PptxReadLimits = PptxReadLimits(),
        preserveTo: File = temporaryFolder.newFolder("preserved-${preservationIndex++}"),
        assetsTo: File = temporaryFolder.newFolder("assets-${assetsIndex++}"),
    ): PptxImportOutcome.Failure = when (val result = outcome(file, limits, preserveTo, assetsTo)) {
        is PptxImportOutcome.Failure -> result
        is PptxImportOutcome.Success -> error("Expected failure but succeeded")
        is PptxImportOutcome.Unsupported -> error("Expected failure but was unsupported: $result")
    }

    fun unsupported(file: File): PptxImportOutcome.Unsupported =
        when (val result = outcome(file)) {
            is PptxImportOutcome.Unsupported -> result
            is PptxImportOutcome.Success -> error("Expected unsupported but succeeded")
            is PptxImportOutcome.Failure -> error("Expected unsupported but failed: $result")
        }

    fun corpus(name: String): File {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream("pptx/$name")) {
            "Missing test resource pptx/$name"
        }
        val target = temporaryFolder.newFile(name)
        stream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
        return target
    }
}
