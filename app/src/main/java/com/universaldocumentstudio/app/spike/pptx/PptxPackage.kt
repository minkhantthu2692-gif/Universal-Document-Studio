package com.universaldocumentstudio.app.spike.pptx

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory

internal const val P_NS = "http://schemas.openxmlformats.org/presentationml/2006/main"
internal const val A_NS = "http://schemas.openxmlformats.org/drawingml/2006/main"
internal const val R_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
internal const val C_NS = "http://schemas.openxmlformats.org/drawingml/2006/chart"
internal const val PKG_REL_NS = "http://schemas.openxmlformats.org/package/2006/relationships"

private val CONSUMED_PARTS = setOf(
    "[Content_Types].xml",
    "_rels/.rels",
    "docProps/core.xml",
    "docProps/app.xml",
    "ppt/presentation.xml",
    "ppt/_rels/presentation.xml.rels",
)

private val CONSUMED_PREFIXES = listOf(
    "ppt/slides/",
    "ppt/charts/",
    "ppt/media/",
)

data class PptxRelationship(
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
 * Read-only PPTX package with the same safety posture as the DOCX spike: entry-name, size, count
 * and compression-ratio checks run before any part is decompressed. Parts the importer does not
 * consume can be preserved byte-for-byte.
 */
class PptxPackage private constructor(
    private val zip: ZipFile,
    val parts: List<PptxPackagePart>,
    private val contentTypes: PptxContentTypes,
) : Closeable {

    private val entriesByName = zip.entries().asSequence().associateBy { it.name }
    private val relationshipCache = mutableMapOf<String, Map<String, PptxRelationship>>()

    fun contentTypeOf(partName: String): String? {
        contentTypes.overrides[partName]?.let { return it }
        val extension = partName.substringAfterLast('.', "").lowercase()
        return contentTypes.defaults[extension]
    }

    fun openPart(partName: String): InputStream? {
        val entry = entriesByName[partName] ?: return null
        return zip.getInputStream(entry)
    }

    fun hasPart(partName: String): Boolean = entriesByName.containsKey(partName)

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
                )
            }
        } catch (error: SAXParseException) {
            throw MalformedPptxPackageException(
                "$relsPath is malformed at line ${error.lineNumber}",
                error,
            )
        }
        return relationships
    }

    fun preserveParts(
        targetDirectory: File,
        skippedParts: Set<String> = emptySet(),
    ): List<PreservedPptxPart> {
        val preserved = mutableListOf<PreservedPptxPart>()
        parts.filterNot { it.isKnown || it.name in skippedParts }.forEach { part ->
            val relativePath = part.name.split('/')
                .filter { it.isNotEmpty() && it != "." && it != ".." }
                .joinToString("/")
                .ifEmpty { "unnamed.bin" }
            val target = File(targetDirectory, relativePath)
            target.parentFile?.mkdirs()
            val digest = MessageDigest.getInstance("SHA-256")
            openPart(part.name)?.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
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
        return preserved
    }

    override fun close() = zip.close()

    companion object {
        fun open(file: File, limits: PptxReadLimits = PptxReadLimits()): PptxPackage {
            if (!file.isFile || file.length() == 0L) {
                throw NotAPptxPackageException("PPTX source is empty or missing: ${file.name}")
            }
            val zip = try {
                ZipFile(file)
            } catch (error: Exception) {
                throw NotAPptxPackageException(
                    "PPTX source is not a readable ZIP package: ${file.name}",
                    error,
                )
            }
            try {
                val entries = zip.entries().asSequence().filterNot { it.isDirectory }.toList()
                if (entries.size > limits.maxEntryCount) {
                    throw UnsafePptxPackageException(
                        "Package has ${entries.size} entries; limit is ${limits.maxEntryCount}",
                    )
                }
                var total = 0L
                entries.forEach { entry ->
                    validateEntryName(entry.name)
                    val size = entry.size
                    val compressed = entry.compressedSize
                    if (size < 0 || compressed < 0) {
                        throw UnsafePptxPackageException(
                            "Package entry '${entry.name}' has unknown size",
                        )
                    }
                    if (size > limits.maxEntryBytes) {
                        throw UnsafePptxPackageException(
                            "Package entry '${entry.name}' is $size bytes; limit is " +
                                limits.maxEntryBytes,
                        )
                    }
                    total += size
                    if (total > limits.maxTotalUncompressedBytes) {
                        throw UnsafePptxPackageException(
                            "Package inflates beyond ${limits.maxTotalUncompressedBytes} bytes",
                        )
                    }
                    if (
                        size > limits.compressionRatioCheckThresholdBytes &&
                        compressed > 0 &&
                        size.toDouble() / compressed.toDouble() > limits.maxCompressionRatio
                    ) {
                        throw UnsafePptxPackageException(
                            "Package entry '${entry.name}' exceeds the compression ratio limit",
                        )
                    }
                }
                val contentTypes = readContentTypes(zip)
                val described = entries.map { entry ->
                    val name = entry.name
                    PptxPackagePart(
                        name = name,
                        contentType = contentTypes.overrides[name]
                            ?: contentTypes.defaults[
                                name.substringAfterLast('.', "").lowercase(),
                            ],
                        compressedBytes = entry.compressedSize,
                        uncompressedBytes = entry.size,
                        isKnown = name in CONSUMED_PARTS ||
                            CONSUMED_PREFIXES.any { name.startsWith(it) },
                    )
                }
                return PptxPackage(zip, described, contentTypes)
            } catch (error: Throwable) {
                zip.close()
                throw error
            }
        }

        private fun readContentTypes(zip: ZipFile): PptxContentTypes {
            val entry = zip.getEntry("[Content_Types].xml")
                ?: return PptxContentTypes(emptyMap(), emptyMap())
            val defaults = mutableMapOf<String, String>()
            val overrides = mutableMapOf<String, String>()
            try {
                zip.getInputStream(entry).use { input ->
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
                    )
                }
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
                name.contains(':') ||
                name.split('/').any { it == ".." || it.isEmpty() }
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

internal fun parsePptxXml(stream: InputStream, handler: DefaultHandler) {
    val factory = SAXParserFactory.newInstance()
    factory.isNamespaceAware = true
    setFeatureQuietly(factory, "http://apache.org/xml/features/disallow-doctype-decl", true)
    setFeatureQuietly(factory, "http://xml.org/sax/features/external-general-entities", false)
    setFeatureQuietly(factory, "http://xml.org/sax/features/external-parameter-entities", false)
    val reader = factory.newSAXParser().xmlReader
    reader.entityResolver = org.xml.sax.EntityResolver { _, _ ->
        InputSource(ByteArrayInputStream(ByteArray(0)))
    }
    reader.contentHandler = handler
    reader.errorHandler = handler
    reader.parse(InputSource(stream))
}

private fun setFeatureQuietly(factory: SAXParserFactory, feature: String, value: Boolean) {
    try {
        factory.setFeature(feature, value)
    } catch (_: Exception) {
        // Android's SAX implementation may not know every JAXP feature; the resolver still blocks.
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
