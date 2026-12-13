package com.universaldocumentstudio.app.spike.docx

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

internal const val WORD_NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
internal const val WORD_STRICT_NS = "http://purl.oclc.org/ooxml/wordprocessingml/main"
internal const val RELATIONSHIP_NS =
    "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
internal const val PACKAGE_RELATIONSHIP_NS =
    "http://schemas.openxmlformats.org/package/2006/relationships"
internal const val CONTENT_TYPES_NS =
    "http://schemas.openxmlformats.org/package/2006/content-types"

private val CONSUMED_PARTS = setOf(
    "[Content_Types].xml",
    "_rels/.rels",
    "docProps/core.xml",
    "docProps/app.xml",
    "word/document.xml",
    "word/styles.xml",
    "word/numbering.xml",
    "word/_rels/document.xml.rels",
)

internal class DocxRelationship(
    val id: String,
    val type: String,
    val target: String,
    val isExternal: Boolean,
)

private class ContentTypes(
    val defaults: Map<String, String>,
    val overrides: Map<String, String>,
)

/**
 * Read-only, limited OOXML ZIP package.
 *
 * Only the entries needed for spike evaluation are decompressed. Every entry is validated before
 * use: name, size and compression ratio limits block zip bombs, path traversal and oversized parts.
 */
class DocxPackage private constructor(
    private val zip: ZipFile,
    val parts: List<DocxPackagePart>,
    private val contentTypes: ContentTypes,
) : Closeable {

    private val entriesByName = zip.entries().asSequence().associateBy { it.name }

    fun contentTypeOf(partName: String): String? {
        contentTypes.overrides[partName]?.let { return it }
        val extension = partName.substringAfterLast('.', "").lowercase()
        return contentTypes.defaults[extension]
    }

    fun openPart(partName: String): InputStream? {
        val entry = entriesByName[partName] ?: return null
        return zip.getInputStream(entry)
    }

    /** Copies every entry the spike does not interpret into [targetDirectory], byte-for-byte. */
    fun preserveParts(
        targetDirectory: File,
        skippedParts: Set<String>,
    ): List<PreservedDocxPart> {
        val preserved = mutableListOf<PreservedDocxPart>()
        parts.filterNot { it.isKnown || it.name in skippedParts }.forEach { part ->
            val relativePath = safeRelativePath(part.name)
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
            preserved += PreservedDocxPart(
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
        fun open(file: File, limits: DocxReadLimits = DocxReadLimits()): DocxPackage {
            if (!file.isFile || file.length() == 0L) {
                throw NotADocxPackageException("DOCX source is empty or missing: ${file.name}")
            }
            val zip = try {
                ZipFile(file)
            } catch (error: Exception) {
                throw NotADocxPackageException(
                    "DOCX source is not a readable ZIP package: ${file.name}",
                    error,
                )
            }
            try {
                val entries = zip.entries().asSequence().filterNot { it.isDirectory }.toList()
                if (entries.size > limits.maxEntryCount) {
                    throw UnsafeDocxPackageException(
                        "Package has ${entries.size} entries; limit is ${limits.maxEntryCount}",
                    )
                }
                var totalUncompressed = 0L
                val parts = entries.map { entry ->
                    validateEntryName(entry.name)
                    val size = entry.size
                    val compressed = entry.compressedSize
                    if (size < 0 || compressed < 0) {
                        throw UnsafeDocxPackageException(
                            "Package entry '${entry.name}' has unknown size",
                        )
                    }
                    if (size > limits.maxEntryBytes) {
                        throw UnsafeDocxPackageException(
                            "Package entry '${entry.name}' is $size bytes; limit is " +
                                "${limits.maxEntryBytes}",
                        )
                    }
                    totalUncompressed += size
                    if (totalUncompressed > limits.maxTotalUncompressedBytes) {
                        throw UnsafeDocxPackageException(
                            "Package inflates beyond ${limits.maxTotalUncompressedBytes} bytes",
                        )
                    }
                    if (
                        size > limits.compressionRatioCheckThresholdBytes &&
                        compressed > 0 &&
                        size.toDouble() / compressed.toDouble() > limits.maxCompressionRatio
                    ) {
                        throw UnsafeDocxPackageException(
                            "Package entry '${entry.name}' exceeds the compression ratio limit",
                        )
                    }
                    entry.name
                }.toSet()

                val contentTypes = readContentTypes(zip)
                val described = entries.map { entry ->
                    DocxPackagePart(
                        name = entry.name,
                        contentType = contentTypes.overrides[entry.name]
                            ?: contentTypes.defaults[
                                entry.name.substringAfterLast('.', "").lowercase(),
                            ],
                        compressedBytes = entry.compressedSize,
                        uncompressedBytes = entry.size,
                        isKnown = entry.name in CONSUMED_PARTS ||
                            entry.name.startsWith("word/media/"),
                    )
                }
                check(parts.isNotEmpty()) { "Package has no file entries" }
                return DocxPackage(zip, described, contentTypes)
            } catch (error: Throwable) {
                zip.close()
                throw error
            }
        }

        private fun readContentTypes(zip: ZipFile): ContentTypes {
            val entry = zip.getEntry("[Content_Types].xml")
                ?: return ContentTypes(emptyMap(), emptyMap())
            val defaults = mutableMapOf<String, String>()
            val overrides = mutableMapOf<String, String>()
            try {
                zip.getInputStream(entry).use { input ->
                    parseXml(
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
                throw MalformedDocxPackageException(
                    "[Content_Types].xml is malformed at line ${error.lineNumber}",
                    error,
                )
            }
            return ContentTypes(defaults, overrides)
        }

        private fun validateEntryName(name: String) {
            if (
                name.isEmpty() ||
                name.startsWith("/") ||
                name.contains('\\') ||
                name.split('/').any { it == ".." } ||
                name.contains(':')
            ) {
                throw UnsafeDocxPackageException("Unsafe package entry name: '$name'")
            }
            if (name.split('/').any { it.isEmpty() }) {
                throw UnsafeDocxPackageException("Package entry name has an empty segment: '$name'")
            }
        }
    }
}

internal fun safeRelativePath(entryName: String): String =
    entryName.split('/')
        .filter { it.isNotEmpty() && it != "." && it != ".." }
        .joinToString("/")
        .ifEmpty { "unnamed.bin" }

/** Parses the package relationships file used by `word/document.xml`. */
internal fun readDocumentRelationships(packageRef: DocxPackage): Map<String, DocxRelationship> {
    val input = packageRef.openPart("word/_rels/document.xml.rels") ?: return emptyMap()
    val relationships = mutableMapOf<String, DocxRelationship>()
    try {
        input.use { stream ->
            parseXml(
                stream,
                object : DefaultHandler() {
                    override fun startElement(
                        uri: String?,
                        localName: String?,
                        qName: String?,
                        attributes: Attributes,
                    ) {
                        if ((localName ?: qName) != "Relationship") return
                        val id = attributes.value("Id") ?: return
                        val type = attributes.value("Type").orEmpty()
                        val target = attributes.value("Target") ?: return
                        relationships[id] = DocxRelationship(
                            id = id,
                            type = type,
                            target = target,
                            isExternal = attributes.value("TargetMode")
                                ?.equals("External", ignoreCase = true) == true,
                        )
                    }
                },
            )
        }
    } catch (error: SAXParseException) {
        throw MalformedDocxPackageException(
            "word/_rels/document.xml.rels is malformed at line ${error.lineNumber}",
            error,
        )
    }
    return relationships
}

/**
 * Streaming SAX parser configured to reject DTDs and external entities. Android's SAX
 * implementation does not recognise every JAXP security feature, so unsupported feature flags
 * are ignored while the entity resolver still blocks external resolution.
 */
internal fun parseXml(stream: InputStream, handler: DefaultHandler) {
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
    reader.contentHandler = handler
    reader.errorHandler = handler
    reader.parse(InputSource(stream))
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
