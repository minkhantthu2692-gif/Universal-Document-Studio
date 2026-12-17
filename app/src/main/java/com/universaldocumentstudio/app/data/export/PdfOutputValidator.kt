package com.universaldocumentstudio.app.data.export

/**
 * Structural validation for generated PDF bytes.
 *
 * It checks the header/EOF marker, cross-reference table offsets, object boundaries, catalog/page
 * tree and page count using a strict 1:1 Latin-1 byte view. It is not a full PDF conformance
 * parser; a successful result means the generated file is structurally well formed.
 */
object PdfOutputValidator {
    fun validate(bytes: ByteArray, expectedPageCount: Int? = null): List<String> {
        val issues = mutableListOf<String>()
        if (bytes.isEmpty()) return listOf("PDF output is empty")
        val text = String(bytes, Charsets.ISO_8859_1)
        if (!text.startsWith("%PDF-1.4")) issues += "missing PDF-1.4 header"
        if (!text.trimEnd().endsWith("%%EOF")) issues += "missing EOF marker"

        val startXrefIndex = text.lastIndexOf("startxref")
        if (startXrefIndex < 0) {
            issues += "missing startxref"
            return issues
        }
        val afterStartXref = text.substring(startXrefIndex + "startxref".length).trimStart()
        val startXrefValue = afterStartXref.substringBefore('\n').trim().substringBefore('\r')
        val xrefOffset = startXrefValue.toIntOrNull()
        if (xrefOffset == null || xrefOffset <= 0 || xrefOffset >= bytes.size) {
            issues += "startxref offset is invalid"
            return issues
        }
        if (!text.startsWith("xref", xrefOffset)) {
            issues += "startxref does not point to xref"
            return issues
        }
        val xrefSection = text.substring(xrefOffset)
        val lines = xrefSection.split('\n')
        if (lines.size < 3) {
            issues += "xref table is truncated"
            return issues
        }
        val headerParts = lines[1].trim().split(Regex("\\s+"))
        val firstObject = headerParts.getOrNull(0)?.toIntOrNull()
        val entryCount = headerParts.getOrNull(1)?.toIntOrNull()
        if (firstObject != 0 || entryCount == null || entryCount < 1) {
            issues += "xref header is invalid"
            return issues
        }
        if (lines.size < entryCount + 2) {
            issues += "xref entries are truncated"
            return issues
        }
        val offsets = mutableMapOf<Int, Int>()
        for (id in 0 until entryCount) {
            val entry = lines[id + 2]
            val parts = entry.trim().split(Regex("\\s+"))
            if (parts.size < 3 || parts[0].length != 10 || parts[1].length != 5) {
                issues += "xref entry $id is malformed"
                continue
            }
            val offset = parts[0].toIntOrNull()
            val marker = parts[2]
            if (offset == null) {
                issues += "xref entry $id has an invalid offset"
                continue
            }
            if (marker == "n") {
                offsets[id] = offset
                if (id == 0) {
                    issues += "object 0 must be free"
                }
                if (offset <= 0 || offset >= bytes.size || !text.startsWith("$id 0 obj", offset)) {
                    issues += "xref entry $id does not point to its object"
                }
            } else if (marker != "f") {
                issues += "xref entry $id has an invalid marker"
            }
        }
        val trailerIndex = xrefSection.indexOf("trailer")
        if (trailerIndex < 0) {
            issues += "missing trailer"
            return issues
        }
        val trailerEnd = xrefSection.indexOf("startxref", trailerIndex)
        val trailer = xrefSection.substring(trailerIndex, if (trailerEnd > trailerIndex) trailerEnd else xrefSection.length)
        val size = Regex("/Size\\s+(\\d+)").find(trailer)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (size == null || size != entryCount) {
            issues += "trailer Size does not match xref entry count"
        }
        val rootId = Regex("/Root\\s+(\\d+)\\s+0\\s+R").find(trailer)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (rootId == null) {
            issues += "trailer has no Root reference"
            return issues
        }
        if (rootId !in offsets) {
            issues += "trailer Root object is missing"
            return issues
        }
        val rootBody = objectBody(text, rootId, offsets)
        if (rootBody == null) {
            issues += "Root object body is missing"
            return issues
        }
        if (!rootBody.contains("/Type /Catalog")) issues += "Root object is not a Catalog"
        val pagesId = Regex("/Pages\\s+(\\d+)\\s+0\\s+R").find(rootBody)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (pagesId == null) {
            issues += "Catalog has no Pages reference"
            return issues
        }
        val pagesBody = objectBody(text, pagesId, offsets)
        if (pagesBody == null) {
            issues += "Pages object body is missing"
            return issues
        }
        if (!pagesBody.contains("/Type /Pages")) issues += "Pages object has the wrong type"
        val count = Regex("/Count\\s+(\\d+)").find(pagesBody)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (count == null || count < 0) {
            issues += "Pages object has no valid Count"
        } else {
            if (expectedPageCount != null && count != expectedPageCount) {
                issues += "page count $count does not match expected $expectedPageCount"
            }
            val kidsMatch = Regex("/Kids\\s*\\[(.*?)]", RegexOption.DOT_MATCHES_ALL).find(pagesBody)
            val kidRefs = kidsMatch?.groupValues?.getOrNull(1)
                ?.let { Regex("(\\d+)\\s+0\\s+R").findAll(it).map { match -> match.groupValues[1].toInt() }.toList() }
                ?: emptyList()
            if (kidRefs.size != count) {
                issues += "Kids count does not match Count"
            }
            kidRefs.forEach { kidId ->
                val kidBody = objectBody(text, kidId, offsets)
                if (kidBody == null) {
                    issues += "page object $kidId is missing"
                } else {
                    if (!kidBody.contains("/Type /Page") || kidBody.contains("/Type /Pages")) {
                        issues += "object $kidId is not a Page"
                    }
                    if (!kidBody.contains("/Parent $pagesId 0 R")) {
                        issues += "page object $kidId has the wrong Parent"
                    }
                }
            }
        }
        return issues
    }

    private fun objectBody(text: String, id: Int, offsets: Map<Int, Int>): String? {
        val offset = offsets[id] ?: return null
        val start = text.indexOf("obj", offset)
        if (start < 0) return null
        val end = text.indexOf("endobj", start + 3)
        if (end < 0) return null
        return text.substring(start + 3, end)
    }
}
