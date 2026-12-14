package com.universaldocumentstudio.app.data.docx

import com.universaldocumentstudio.app.domain.docx.DocxImportOutcome
import com.universaldocumentstudio.app.domain.docx.DocxImportRequest
import com.universaldocumentstudio.app.domain.docx.DocxImportResult
import com.universaldocumentstudio.app.domain.docx.DocxReadLimits
import kotlinx.coroutines.runBlocking
import org.junit.rules.TemporaryFolder
import java.io.File

internal class DocxImportTestSupport(
    private val temporaryFolder: TemporaryFolder,
) {
    private val engine = NativeDocxImportEngine()
    private var preservationIndex = 0
    private var assetsIndex = 0

    fun outcome(
        file: File,
        limits: DocxReadLimits = DocxReadLimits(),
        preserveTo: File = temporaryFolder.newFolder("preserved-${preservationIndex++}"),
        assetsTo: File = temporaryFolder.newFolder("assets-${assetsIndex++}"),
        request: (DocxImportRequest) -> DocxImportRequest = { it },
    ): DocxImportOutcome = runBlocking {
        engine.extract(
            request(
                DocxImportRequest(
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
        limits: DocxReadLimits = DocxReadLimits(),
        preserveTo: File = temporaryFolder.newFolder("preserved-${preservationIndex++}"),
        assetsTo: File = temporaryFolder.newFolder("assets-${assetsIndex++}"),
    ): DocxImportResult = when (val result = outcome(file, limits, preserveTo, assetsTo)) {
        is DocxImportOutcome.Success -> result.extraction
        is DocxImportOutcome.Unsupported -> error("Expected success but was unsupported: $result")
        is DocxImportOutcome.Failure -> error("Expected success but failed: $result")
    }

    fun failure(
        file: File,
        limits: DocxReadLimits = DocxReadLimits(),
        preserveTo: File = temporaryFolder.newFolder("preserved-${preservationIndex++}"),
        assetsTo: File = temporaryFolder.newFolder("assets-${assetsIndex++}"),
    ): DocxImportOutcome.Failure = when (val result = outcome(file, limits, preserveTo, assetsTo)) {
        is DocxImportOutcome.Failure -> result
        is DocxImportOutcome.Success -> error("Expected failure but succeeded")
        is DocxImportOutcome.Unsupported -> error("Expected failure but was unsupported: $result")
    }

    fun unsupported(file: File): DocxImportOutcome.Unsupported =
        when (val result = outcome(file)) {
            is DocxImportOutcome.Unsupported -> result
            is DocxImportOutcome.Success -> error("Expected unsupported but succeeded")
            is DocxImportOutcome.Failure -> error("Expected unsupported but failed: $result")
        }
}
