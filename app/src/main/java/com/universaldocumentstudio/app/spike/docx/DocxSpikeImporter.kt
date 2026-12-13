package com.universaldocumentstudio.app.spike.docx

import com.universaldocumentstudio.app.domain.ir.DocumentIr
import com.universaldocumentstudio.app.domain.ir.DocumentIrValidator
import com.universaldocumentstudio.app.domain.ir.DocumentMetadata
import com.universaldocumentstudio.app.domain.ir.DocumentSettings
import com.universaldocumentstudio.app.domain.ir.RevisionInfo
import com.universaldocumentstudio.app.domain.ir.Section
import com.universaldocumentstudio.app.domain.ir.SourceInfo
import com.universaldocumentstudio.app.domain.ir.SourceType
import com.universaldocumentstudio.app.domain.ir.LayoutMode
import java.io.File
import java.security.MessageDigest

/**
 * P0.6 DOCX feasibility importer.
 *
 * Not wired into the app UI and not a production import engine: it demonstrates that a native
 * streaming ZIP + SAX pipeline can produce a structurally valid Document IR v1 from a small
 * sample while preserving unknown package parts and reporting what it cannot model.
 */
object DocxSpikeImporter {

    fun import(
        file: File,
        limits: DocxReadLimits = DocxReadLimits(),
        preserveUnknownPartsTo: File? = null,
    ): DocxImportResult {
        val startedAt = System.nanoTime()
        val sourceHash = sha256OfFile(file)
        DocxPackage.open(file, limits).use { packageRef ->
            val relationships = readDocumentRelationships(packageRef)
            val parser = DocxDocumentParser(packageRef, relationships, limits)
            val body = parser.parse()
            val core = readCoreProperties(packageRef)
            val firstHeading = body.elements
                .firstOrNull { it.type == com.universaldocumentstudio.app.domain.ir.ElementType.HEADING }
                ?.text
                ?.plainText
                ?.takeIf { it.isNotBlank() }
            val title = core.title
                ?: firstHeading
                ?: file.nameWithoutExtension

            val document = DocumentIr(
                documentId = "docx-spike-${sourceHash.take(16)}",
                title = title,
                sourceInfo = SourceInfo(
                    sourceType = SourceType.DOCX,
                    displayName = file.name,
                    mimeType = DOCX_MIME_TYPE,
                    sizeBytes = file.length(),
                    contentHash = sourceHash,
                    pageCount = null,
                    originalUnits = "twip",
                ),
                documentSettings = DocumentSettings(
                    defaultLayoutMode = LayoutMode.FLOW,
                    pageSize = body.pageSize,
                ),
                sections = listOf(
                    Section(
                        id = "section-1",
                        title = title,
                        order = 0,
                        layoutMode = LayoutMode.FLOW,
                        elements = body.elements,
                        sourceMapping = com.universaldocumentstudio.app.domain.ir.SourceMapping(
                            sourceKind = com.universaldocumentstudio.app.domain.ir.SourceKind.DOCX,
                            packagePart = "word/document.xml",
                            elementRef = "w:body",
                            extractionMethod = com.universaldocumentstudio.app.domain.ir
                                .ExtractionMethod.NATIVE_STRUCTURE,
                        ),
                    ),
                ),
                assets = body.assets,
                metadata = DocumentMetadata(
                    author = core.author,
                    subject = core.subject,
                    keywords = core.keywords,
                    createdAtEpochMillis = core.createdEpochMillis,
                    modifiedAtEpochMillis = core.modifiedEpochMillis,
                ),
                revisionInfo = RevisionInfo(
                    revisionId = "rev-1",
                    createdAtEpochMillis = System.currentTimeMillis(),
                    createdBy = "docx-spike",
                    note = "P0.6 DOCX OOXML feasibility import",
                ),
            )

            val validationIssues = DocumentIrValidator.validate(document)
            val warnings = body.warnings.toMutableList()
            if (validationIssues.isNotEmpty()) {
                warnings += "Document IR validation reported ${validationIssues.size} issue(s): " +
                    validationIssues.joinToString("; ") { "${it.path}: ${it.message}" }
            }

            val preserved = if (preserveUnknownPartsTo != null) {
                packageRef.preserveParts(
                    targetDirectory = preserveUnknownPartsTo,
                    skippedParts = setOf("[Content_Types].xml", "_rels/.rels"),
                )
            } else {
                emptyList()
            }

            return DocxImportResult(
                document = document,
                parts = packageRef.parts,
                unsupportedFeatures = body.unsupported,
                warnings = warnings,
                stats = DocxImportStats(
                    partCount = packageRef.parts.size,
                    unknownPartCount = packageRef.parts.count { !it.isKnown },
                    paragraphCount = body.paragraphCount,
                    tableCount = body.tableCount,
                    imageCount = body.imageCount,
                    characterCount = body.characterCount,
                    elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L,
                ),
                preservedUnknownParts = preserved,
            )
        }
    }

    private fun sha256OfFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    const val DOCX_MIME_TYPE =
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
}
