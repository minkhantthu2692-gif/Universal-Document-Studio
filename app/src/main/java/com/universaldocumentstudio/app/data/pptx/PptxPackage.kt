package com.universaldocumentstudio.app.data.pptx

import com.universaldocumentstudio.app.domain.pptx.MalformedPptxPackageException
import com.universaldocumentstudio.app.domain.pptx.NotAPptxPackageException
import com.universaldocumentstudio.app.domain.pptx.PptxImportException
import com.universaldocumentstudio.app.domain.pptx.PptxPackagePart
import com.universaldocumentstudio.app.domain.pptx.PptxReadLimits
import com.universaldocumentstudio.app.domain.pptx.PreservedPptxPart
import com.universaldocumentstudio.app.domain.pptx.UnsafePptxPackageException
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory
import kotlinx.coroutines.CancellationException

internal const val P_NS = "http://schemas.openxmlformats.org/presentationml/2006/main"
internal const val A_NS = "http://schemas.openxmlformats.org/drawingml/2006/main"
internal const val R_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
internal const val C_NS = "http://schemas.openxmlformats.org/drawingml/2006/chart"
internal const val PKG_REL_NS = "http://schemas.openxmlformats.org/package/2006/relationships"
internal const val CONTENT_TYPES_NS =
    "http://schemas.openxmlformats.org/package/2006/content-types"

private val CONSUMED_PARTS = setOf(
    "[Content_Types].xml",
    "_rels/.rels",
    "docProps/core.xml",
    "ppt/presentation.xml",
    "ppt/_rels/presentation.xml.rels",
)

private val CONSUMED_PREFIXES = listOf(
    "ppt/slides/",
)

internal class PptxDecompressionBudget(
    private val maxEntryBytes: Long,
    private val maxTotalBytes: Long,
) {
    private var totalBytesRead = 0L

    fun limit(input: InputStream): InputStream = object : FilterInputStream(input) {
        private var entryBytesRead = 0L

        override fun read(): Int {
            val value = super.read()
            if (value >= 0) account(1)
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val count = super.read(buffer, offset, length)
            if (count > 0) account(count.toLong())
            return count
        }

        override fun skip(count: Long): Long {
            if (count <= 0) return 0
            val buffer = ByteArray(minOf(DEFAULT_BUFFER_SIZE.toLong(), count).toInt())
            var skipped = 0L
            while (skipped < count) {
                val read = read(buffer, 0, minOf(buffer.size.toLong(), count - skipped).toInt())
                if (read < 0) break
                skipped += read
            }
            return skipped
        }

        private fun account(count: Long) {
            if (count > maxEntryBytes - entryBytesRead) {
                throw UnsafePptxPackageException(
                    "Package entry exceeds the configured decompressed byte limit",
                )
            }
            if (count > maxTotalBytes - totalBytesRead) {
                throw UnsafePptxPackageException(
                    "Package exceeds the configured decompressed byte limit",
                )
            }
            entryBytesRead += count
            totalBytesRead += count
        }
    }
}

internal class PptxRelationship(
    val id: String,
    val type: String,
    val target: String,
    val isExternal: Boolean,
)

private class PptxContentTypes(
    val defaults: Map<String, String>,
    val overrides: Map<String, String>,
)

/**
 * Read-only, limited PPTX OOXML ZIP package.
 *
 * Only extraction inputs and requested unknown parts are decompressed. Every entry is validated
 * before use: name, size and compression ratio limits block zip bombs, path traversal and oversized
 * parts. This is intentionally PPTX-specific rather than a refactor of the completed DOCX reader.
 */
internal class PptxPackage private constructor(
    private val zip: ZipFile,
    val parts: List<PptxPackagePart>,
    private val contentTypes: PptxContentTypes,
    private val sourcePath: String,
    private val decompressionBudget: PptxDecompressionBudget,
    private val checkCancellation: () -> Unit,
) : Closeable {

    private val entriesByName = zip.entries().asSequence().associateBy { it.name }
    private val relationshipCache = mutableMapOf<String, Map<String, PptxRelationship>>()

    fun contentTypeOf(partName: String): String? {
        contentTypes.overrides[partName]?.let { return it }
        val extension = partName.substringAfterLast('.', "").lowercase()
        return contentTypes.defaults[extension]
    }

    fun hasPart(partName: String): Boolean = entriesByName.containsKey(partName)

    fun openPart(partName: String): InputStream? {
        val entry = entriesByName[partName] ?: return null
        return decompressionBudget.limit(zip.getInputStream(entry))
    }

    /** Reads `<dir>/_rels/<name>.rels` for [sourcePart] and resolves relative targets. */
    fun relationshipsFor(sourcePart: String): Map<String, PptxRelationship> =
        relationshipCache.getOrPut(sourcePart) {
            val directory = sourcePart.substringBeforeLast('/', "")
            val fileName = sourcePart.substringAfterLast('/')
            val relsPath = if (directory.isEmpty()) {
                "_rels/$fileName.rels"
            } else {
                "$directory/_rels/$fileName.rels"
            }
            readRelationships(relsPath, directory)
        }

    private fun readRelationships(
        relsPath: String,
        baseDirectory: String,
    ): Map<String, PptxRelationship> {
        val stream = openPart(relsPath) ?: return emptyMap()
        val relationships = mutableMapOf<String, PptxRelationship>()
        try {
            stream.use { input ->
                parsePptxXml(
                    input,
                    object : DefaultHandler() {
                        override fun startElement(
                            uri: String?,
                            localName: String?,
                            qName: String?,
                            attributes: Attributes,
                        ) {
                            if ((localName ?: qName) != "Relationship") return
                            val id = attributes.value("Id") ?: return
                            val target = attributes.value("Target") ?: return
                            val external = attributes.value("TargetMode")
                                ?.equals("External", ignoreCase = true) == true
                            relationships[id] = PptxRelationship(
                                id = id,
                                type = attributes.value("Type").orEmpty(),
                                target = if (external) {
                                    target
                                } else {
                                    resolvePartTarget(baseDirectory, target)
                                },
                                isExternal = external,
                            )
                        }
                    },
                    checkCancellation,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: SAXParseException) {
            throw MalformedPptxPackageException(
                "$relsPath is malformed at line ${error.lineNumber}",
                error,
            )
        }
        return relationships
    }

    /** Copies each uninterpreted package part into [targetDirectory], byte-for-byte. */
    fun preserveParts(
        targetDirectory: File,
        skippedParts: Set<String>,
    ): List<PreservedPptxPart> {
        if (!targetDirectory.exists() && !targetDirectory.mkdirs()) {
            throw java.io.IOException("Cannot create preservation directory")
        }
        if (!targetDirectory.isDirectory) {
            throw java.io.IOException("Preservation target is not a directory")
        }
        val root = targetDirectory.canonicalFile
        val rootPath = root.path + File.separator
        val partsToPreserve = parts.filterNot { it.isKnown || it.name in skippedParts }
        val normalizedTargets = HashSet<String>(partsToPreserve.size)
        val targets = partsToPreserve.map { part ->
            val relativePath = safeRelativePath(part.name)
            val target = File(root, relativePath)
            val targetPath = target.canonicalFile.path
            if (!targetPath.startsWith(rootPath)) {
                throw UnsafePptxPackageException("Preservation target escaped its directory")
            }
            val normalizedPath = relativePath.lowercase(java.util.Locale.ROOT)
            if (!normalizedTargets.add(normalizedPath)) {
                throw UnsafePptxPackageException("Package contains colliding preservation paths")
            }
            if (targetPath == sourcePath || target.exists()) {
                throw java.io.IOException("Preservation target already exists")
            }
            part to (relativePath to target)
        }
        val targetNames = normalizedTargets
        targets.forEach { (_, path) ->
            var parentPath = path.first.substringBeforeLast('/', "")
            while (parentPath.isNotEmpty()) {
                if (parentPath.lowercase(java.util.Locale.ROOT) in targetNames) {
                    throw UnsafePptxPackageException(
                        "Package part path conflicts with a parent file",
                    )
                }
                parentPath = parentPath.substringBeforeLast('/', "")
            }
        }
        val preserved = mutableListOf<PreservedPptxPart>()
        val createdFiles = mutableListOf<File>()
        try {
            targets.forEach { (part, path) ->
                checkCancellation()
                val (relativePath, target) = path
                target.parentFile?.let { parent ->
                    if (!parent.exists() && !parent.mkdirs()) {
                        throw java.io.IOException("Cannot create preservation subdirectory")
                    }
                }
                if (!target.createNewFile()) {
                    throw java.io.IOException("Preservation target already exists")
                }
                createdFiles += target
                val digest = MessageDigest.getInstance("SHA-256")
                val stream = openPart(part.name)
                    ?: throw MalformedPptxPackageException(
                        "Package part disappeared during extraction",
                    )
                stream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            checkCancellation()
                            val read = input.read(buffer)
                            if (read < 0) break
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                        }
                    }
                }
                preserved += PreservedPptxPart(
                    entryName = part.name,
                    relativePath = relativePath,
                    byteSize = target.length(),
                    sha256 = digest.digest().toHex(),
                )
            }
        } catch (failure: Throwable) {
            createdFiles.forEach(File::delete)
            throw failure
        }
        return preserved
    }

    override fun close() = zip.close()

    companion object {
        fun containsPptxMainPart(file: File): Boolean {
            val zip = try {
                ZipFile(file)
            } catch (error: Exception) {
                throw NotAPptxPackageException("PPTX source is not a readable ZIP package", error)
            }
            return zip.use {
                it.getEntry("[Content_Types].xml") != null &&
                    it.getEntry("ppt/presentation.xml") != null
            }
        }

        fun open(
            file: File,
            limits: PptxReadLimits = PptxReadLimits(),
            checkCancellation: () -> Unit = {},
        ): PptxPackage {
            if (!file.isFile || file.length() == 0L) {
                throw NotAPptxPackageException("PPTX source is empty or missing")
            }
            if (file.length() > limits.maxSourceBytes) {
                throw UnsafePptxPackageException("PPTX source exceeds the configured byte limit")
            }
            val zip = try {
                ZipFile(file)
            } catch (error: Exception) {
                throw NotAPptxPackageException(
                    "PPTX source is not a readable ZIP package",
                    error,
                )
            }
            try {
                val allEntries = ArrayList<java.util.zip.ZipEntry>(
                    minOf(limits.maxEntryCount, 4_096),
                )
                val archiveEntries = zip.entries()
                while (archiveEntries.hasMoreElements()) {
                    if (allEntries.size >= limits.maxEntryCount) {
                        throw UnsafePptxPackageException("Package exceeds the entry count limit")
                    }
                    allEntries += archiveEntries.nextElement()
                }
                val entries = allEntries.filterNot { it.isDirectory }
                var totalUncompressed = 0L
                val uniqueNames = HashSet<String>(entries.size)
                entries.forEach { entry ->
                    checkCancellation()
                    validateEntryName(entry.name)
                    if (!uniqueNames.add(entry.name)) {
                        throw UnsafePptxPackageException("Package contains duplicate entry names")
                    }
                    val size = entry.size
                    val compressed = entry.compressedSize
                    if (size < 0 || compressed < 0) {
                        throw UnsafePptxPackageException(
                            "Package entry '${entry.name}' has unknown size",
                        )
                    }
                    if (size > 0 && compressed == 0L) {
                        throw UnsafePptxPackageException(
                            "Package entry '${entry.name}' has an invalid compressed size",
                        )
                    }
                    if (size > limits.maxEntryBytes) {
                        throw UnsafePptxPackageException(
                            "Package entry '${entry.name}' is $size bytes; limit is " +
                                "${limits.maxEntryBytes}",
                        )
                    }
                    if (size > limits.maxTotalUncompressedBytes - totalUncompressed) {
                        throw UnsafePptxPackageException(
                            "Package inflates beyond the configured total byte limit",
                        )
                    }
                    totalUncompressed += size
                    if (
                        size > limits.compressionRatioCheckThresholdBytes &&
                        size.toDouble() / compressed.toDouble() > limits.maxCompressionRatio
                    ) {
                        throw UnsafePptxPackageException(
                            "Package entry '${entry.name}' exceeds the compression ratio limit",
                        )
                    }
                }

                val decompressionBudget = PptxDecompressionBudget(
                    limits.maxEntryBytes,
                    limits.maxTotalUncompressedBytes,
                )
                val contentTypes = readContentTypes(zip, checkCancellation, decompressionBudget)
                checkCancellation()
                val described = entries.map { entry ->
                    PptxPackagePart(
                        name = entry.name,
                        contentType = contentTypes.overrides[entry.name]
                            ?: contentTypes.defaults[
                                entry.name.substringAfterLast('.', "").lowercase(),
                            ],
                        compressedBytes = entry.compressedSize,
                        uncompressedBytes = entry.size,
                        isKnown = entry.name in CONSUMED_PARTS ||
                            CONSUMED_PREFIXES.any { entry.name.startsWith(it) },
                    )
                }
                if (described.isEmpty()) throw MalformedPptxPackageException("Package has no entries")
                return PptxPackage(
                    zip,
                    described,
                    contentTypes,
                    file.canonicalPath,
                    decompressionBudget,
                    checkCancellation,
                )
            } catch (error: Throwable) {
                zip.close()
                throw error
            }
        }

        private fun readContentTypes(
            zip: ZipFile,
            checkCancellation: () -> Unit,
            decompressionBudget: PptxDecompressionBudget,
        ): PptxContentTypes {
            val entry = zip.getEntry("[Content_Types].xml")
                ?: return PptxContentTypes(emptyMap(), emptyMap())
            val defaults = mutableMapOf<String, String>()
            val overrides = mutableMapOf<String, String>()
            try {
                decompressionBudget.limit(zip.getInputStream(entry)).use { input ->
                    parsePptxXml(
                        input,
                        object : DefaultHandler() {
                            override fun startElement(
                                uri: String?,
                                localName: String?,
                                qName: String?,
                                attributes: Attributes,
                            ) {
                                when (localName ?: qName) {
                                    "Default" -> {
                                        val extension = attributes.value("Extension")
                                        val type = attributes.value("ContentType")
                                        if (extension != null && type != null) {
                                            defaults[extension.lowercase()] = type
                                        }
                                    }

                                    "Override" -> {
                                        val partName = attributes.value("PartName")
                                        val type = attributes.value("ContentType")
                                        if (partName != null && type != null) {
                                            overrides[partName.removePrefix("/")] = type
                                        }
                                    }
                                }
                            }
                        },
                        checkCancellation,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: SAXParseException) {
                throw MalformedPptxPackageException(
                    "[Content_Types].xml is malformed at line ${error.lineNumber}",
                    error,
                )
            }
            return PptxContentTypes(defaults, overrides)
        }

        private fun validateEntryName(name: String) {
            if (
                name.isEmpty() ||
                name.startsWith("/") ||
                name.contains('\\') ||
                name.split('/').any { it == "." || it == ".." || it.isEmpty() } ||
                name.contains(':')
            ) {
                throw UnsafePptxPackageException("Unsafe package entry name: '$name'")
            }
        }
    }
}

internal fun resolvePartTarget(baseDirectory: String, target: String): String {
    if (target.startsWith("/")) return target.removePrefix("/")
    val segments = (baseDirectory.split('/').filter { it.isNotEmpty() } +
        target.split('/')).toMutableList()
    val resolved = mutableListOf<String>()
    segments.forEach { segment ->
        when (segment) {
            "", "." -> Unit
            ".." -> if (resolved.isNotEmpty()) resolved.removeAt(resolved.lastIndex)
            else -> resolved += segment
        }
    }
    return resolved.joinToString("/")
}

internal fun safeRelativePath(entryName: String): String =
    entryName.split('/')
        .filter { it.isNotEmpty() && it != "." && it != ".." }
        .joinToString("/")
        .ifEmpty { "unnamed.bin" }

/**
 * Streaming SAX parser configured to reject DTDs and external entities. Android's SAX
 * implementation does not recognise every JAXP security feature, so unsupported feature flags
 * are ignored while the entity resolver still blocks external resolution.
 */
internal fun parsePptxXml(
    stream: InputStream,
    handler: DefaultHandler,
    checkCancellation: () -> Unit = {},
) {
    val factory = SAXParserFactory.newInstance()
    factory.isNamespaceAware = true
    setFeatureQuietly(factory, "http://apache.org/xml/features/disallow-doctype-decl", true)
    setFeatureQuietly(factory, "http://xml.org/sax/features/external-general-entities", false)
    setFeatureQuietly(factory, "http://xml.org/sax/features/external-parameter-entities", false)
    val parser = factory.newSAXParser()
    val reader = parser.xmlReader
    reader.entityResolver = org.xml.sax.EntityResolver { _, _ ->
        InputSource(ByteArrayInputStream(ByteArray(0)))
    }
    val guardedHandler = object : DefaultHandler() {
        override fun startDocument() {
            checkCancellation()
            handler.startDocument()
        }

        override fun endDocument() {
            checkCancellation()
            handler.endDocument()
        }

        override fun startElement(
            uri: String?,
            localName: String?,
            qName: String?,
            attributes: Attributes,
        ) {
            checkCancellation()
            handler.startElement(uri, localName, qName, attributes)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            checkCancellation()
            handler.endElement(uri, localName, qName)
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            checkCancellation()
            handler.characters(ch, start, length)
        }

        override fun warning(exception: SAXParseException) = handler.warning(exception)

        override fun error(exception: SAXParseException) = handler.error(exception)

        override fun fatalError(exception: SAXParseException) = handler.fatalError(exception)
    }
    reader.contentHandler = guardedHandler
    reader.errorHandler = guardedHandler
    try {
        reader.parse(InputSource(stream))
    } catch (error: SAXException) {
        var cause: Throwable? = error
        while (cause != null) {
            when (cause) {
                is CancellationException -> throw cause
                is PptxImportException -> throw cause
            }
            val next = if (cause is SAXException) cause.exception ?: cause.cause else cause.cause
            if (next === cause) break
            cause = next
        }
        throw error
    }
}

private fun setFeatureQuietly(factory: SAXParserFactory, feature: String, value: Boolean) {
    try {
        factory.setFeature(feature, value)
    } catch (_: Exception) {
        // Not supported by this platform SAX implementation; entity resolver still applies.
    }
}

internal fun Attributes.value(localName: String): String? {
    for (index in 0 until length) {
        if (getLocalName(index) == localName || getQName(index) == localName) {
            return getValue(index)
        }
    }
    return null
}

internal fun Attributes.value(namespace: String, localName: String): String? {
    for (index in 0 until length) {
        if (getLocalName(index) == localName && getURI(index) == namespace) {
            return getValue(index)
        }
    }
    return null
}

internal fun ByteArray.toHex(): String = joinToString("") { byte -> "%02x".format(byte) }
