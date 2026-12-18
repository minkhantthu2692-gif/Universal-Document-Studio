package com.universaldocumentstudio.app.data.export

import com.universaldocumentstudio.app.domain.export.PptxExportLimits
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * Structural validation of an exported PPTX package before reporting success.
 *
 * The validator checks ZIP safety, required OOXML parts, XML well-formedness, relationship
 * targets and slide id consistency. It is not a full PresentationML schema validator.
 */
object PptxOutputValidator {
    private const val MAX_ENTRY_BYTES = 64 * 1024 * 1024
    private const val MAX_ENTRY_COUNT = 10_000
    private const val PRESENTATION_CONTENT_TYPE =
        "application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"

    fun validate(
        bytes: ByteArray,
        limits: PptxExportLimits = PptxExportLimits(),
    ): List<String> {
        if (bytes.isEmpty()) return listOf("PPTX output is empty")
        if (bytes.size > limits.maxOutputBytes) {
            return listOf("PPTX output ${bytes.size} bytes exceeds ${limits.maxOutputBytes}")
        }
        val issues = mutableListOf<String>()
        val entryNames = linkedSetOf<String>()
        val xmlParts = linkedMapOf<String, ByteArray>()
        var entryCount = 0
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { input ->
                var entry = input.nextEntry
                while (entry != null) {
                    entryCount++
                    if (entryCount > MAX_ENTRY_COUNT) {
                        issues += "ZIP entry count exceeds $MAX_ENTRY_COUNT"
                        break
                    }
                    val name = entry.name
                    if (!isSafeEntryName(name)) issues += "unsafe ZIP entry name: $name"
                    if (!entryNames.add(name)) issues += "duplicate ZIP entry: $name"
                    if (!entry.isDirectory) {
                        val data = readBounded(input, MAX_ENTRY_BYTES)
                        if (data == null) {
                            issues += "ZIP entry $name exceeds size limit"
                        } else if (name.endsWith(".xml", ignoreCase = true) ||
                            name.endsWith(".rels", ignoreCase = true)
                        ) {
                            xmlParts[name] = data
                        }
                    }
                    entry = input.nextEntry
                }
            }
        } catch (_: Exception) {
            issues += "PPTX output is not a readable ZIP package"
            return issues.distinct()
        }

        val requiredParts = listOf(
            "[Content_Types].xml",
            "_rels/.rels",
            "ppt/presentation.xml",
            "ppt/_rels/presentation.xml.rels",
        )
        requiredParts.forEach { part ->
            if (part !in entryNames) issues += "missing $part"
        }

        val parsedXml = linkedMapOf<String, Document>()
        xmlParts.forEach { (name, data) ->
            val parsed = parseXml(data)
            if (parsed == null) {
                issues += "$name is not well formed"
            } else {
                parsedXml[name] = parsed
            }
        }

        val contentTypes = parsedXml["[Content_Types].xml"]
        if (contentTypes != null) {
            var hasPresentationOverride = false
            val overrides = contentTypes.getElementsByTagNameNS(NS_PPTX_CONTENT_TYPES, "Override")
            for (index in 0 until overrides.length) {
                val element = overrides.item(index) as? Element ?: continue
                if (element.getAttribute("PartName") == "/ppt/presentation.xml" &&
                    element.getAttribute("ContentType") == PRESENTATION_CONTENT_TYPE
                ) {
                    hasPresentationOverride = true
                }
            }
            if (!hasPresentationOverride) {
                issues += "[Content_Types].xml is missing the presentation content type"
            }
        }

        val relationshipMaps = mutableMapOf<String, Map<String, ValidatedRelationship>>()
        xmlParts.keys.filter { it.endsWith(".rels", ignoreCase = true) }.forEach { relsName ->
            val document = parsedXml[relsName] ?: return@forEach
            val relationships = parseRelationships(
                document = document,
                relsName = relsName,
                entryNames = entryNames,
                issues = issues,
            )
            relationshipMaps[relsName] = relationships
        }

        val presentation = parsedXml["ppt/presentation.xml"]
        if (presentation != null) {
            val root = presentation.documentElement
            if (root == null || root.localName != "presentation" ||
                root.namespaceURI != NS_PPTX_P
            ) {
                issues += "ppt/presentation.xml root is not p:presentation"
            }
            val slideIds = presentation.getElementsByTagNameNS(NS_PPTX_P, "sldId")
            val slideParts = entryNames.filter { name ->
                name.startsWith("ppt/slides/") &&
                    name.endsWith(".xml") &&
                    !name.contains("/_rels/")
            }
            if (slideIds.length == 0) issues += "presentation has no slides"
            if (slideIds.length != slideParts.size) {
                issues += "presentation has ${slideIds.length} slide ids but ${slideParts.size} slide parts"
            }
            val presentationRels = relationshipMaps["ppt/_rels/presentation.xml.rels"].orEmpty()
            for (index in 0 until slideIds.length) {
                val slideId = slideIds.item(index) as? Element ?: continue
                val relationshipId = slideId.getAttributeNS(NS_PPTX_R, "id")
                    .ifBlank { slideId.getAttribute("r:id") }
                if (relationshipId.isBlank()) {
                    issues += "slide id ${index + 1} is missing r:id"
                    continue
                }
                val relationship = presentationRels[relationshipId]
                if (relationship == null) {
                    issues += "slide id ${index + 1} relationship $relationshipId is missing"
                } else if (!relationship.type.endsWith("/slide")) {
                    issues += "slide id ${index + 1} relationship is not a slide relationship"
                }
            }
        }
        return issues.distinct()
    }

    private data class ValidatedRelationship(
        val id: String,
        val type: String,
        val target: String,
        val external: Boolean,
    )

    private fun parseRelationships(
        document: Document,
        relsName: String,
        entryNames: Set<String>,
        issues: MutableList<String>,
    ): Map<String, ValidatedRelationship> {
        val result = linkedMapOf<String, ValidatedRelationship>()
        val root = document.documentElement
        val baseDirectory = relationshipBaseDirectory(relsName)
        val nodes = document.getElementsByTagNameNS(NS_PPTX_PKG_REL, "Relationship")
        for (index in 0 until nodes.length) {
            val element = nodes.item(index) as? Element ?: continue
            val id = element.getAttribute("Id")
            val type = element.getAttribute("Type")
            val target = element.getAttribute("Target")
            val targetMode = element.getAttribute("TargetMode")
            if (id.isBlank() || target.isBlank() || type.isBlank()) {
                issues += "$relsName contains an incomplete relationship"
                continue
            }
            if (result.containsKey(id)) {
                issues += "$relsName contains duplicate relationship id $id"
                continue
            }
            val external = targetMode.equals("External", ignoreCase = true)
            val relationship = ValidatedRelationship(id, type, target, external)
            result[id] = relationship
            if (!external) {
                val resolved = resolveTarget(baseDirectory, target)
                if (resolved !in entryNames) {
                    issues += "$relsName relationship $id targets missing part $resolved"
                }
                if (resolved.isEmpty() || resolved.split('/').any { it == ".." }) {
                    issues += "$relsName relationship $id has an unsafe target"
                }
            }
        }
        if (root == null || root.localName != "Relationships" ||
            root.namespaceURI != NS_PPTX_PKG_REL
        ) {
            issues += "$relsName root is not Relationships"
        }
        return result
    }

    private fun relationshipBaseDirectory(relsName: String): String {
        val normalized = relsName.replace('\\', '/')
        val marker = "/_rels/"
        val index = normalized.indexOf(marker)
        return if (index >= 0) normalized.substring(0, index) else ""
    }

    private fun resolveTarget(baseDirectory: String, target: String): String {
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

    private fun isSafeEntryName(name: String): Boolean {
        if (name.isEmpty() || name.startsWith("/") || name.contains('\\') ||
            name.contains(':')
        ) {
            return false
        }
        return name.split('/').none { it == "." || it == ".." || it.isEmpty() }
    }

    private fun readBounded(input: ZipInputStream, limit: Int): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) return null
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun parseXml(bytes: ByteArray): Document? {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            setFeatureQuietly("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeatureQuietly("http://xml.org/sax/features/external-general-entities", false)
            setFeatureQuietly("http://xml.org/sax/features/external-parameter-entities", false)
            setFeatureQuietly("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }
        return try {
            factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
        } catch (_: Exception) {
            null
        }
    }

    private fun DocumentBuilderFactory.setFeatureQuietly(feature: String, value: Boolean) {
        try {
            setFeature(feature, value)
        } catch (_: Exception) {
            // Not every parser implementation recognises every JAXP feature.
        }
    }
}
