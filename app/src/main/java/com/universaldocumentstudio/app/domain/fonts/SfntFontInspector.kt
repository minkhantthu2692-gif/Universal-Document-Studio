package com.universaldocumentstudio.app.domain.fonts

data class FontMetadata(
    val familyName: String,
    val styleName: String? = null,
    val fullName: String? = null,
    val version: String? = null,
    val manufacturer: String? = null,
    val designer: String? = null,
    val licenseName: String? = null,
    val licenseUrl: String? = null,
    val format: FontFormat,
    val weight: Int? = null,
    val italic: Boolean? = null,
    val latinCoverage: FontCoverage = FontCoverage.UNKNOWN,
    val myanmarCoverage: FontCoverage = FontCoverage.UNKNOWN,
    val embeddingPermission: FontEmbeddingPermission = FontEmbeddingPermission.UNKNOWN,
) {
    val displayName: String
        get() = (fullName?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(familyName.takeIf { it.isNotBlank() }, styleName?.takeIf { it.isNotBlank() })
                .joinToString(" ")).take(FontDescriptor.MAX_DISPLAY_NAME_LENGTH)

    val license: FontLicense?
        get() = licenseName?.let { FontLicense(it, licenseUrl) }
}

sealed interface FontInspection {
    data class Success(val metadata: FontMetadata) : FontInspection

    data class Failure(val reason: FontInspectionFailure) : FontInspection
}

enum class FontInspectionFailure {
    EMPTY,
    TOO_LARGE,
    UNSUPPORTED_FORMAT,
    INVALID_FONT,
}

object SfntFontInspector {
    const val MAX_FONT_BYTES: Int = FontLimits.MAX_FONT_BYTES
    private const val MIN_HEAD_LENGTH = 54
    private const val HEAD_MAGIC = 0x5F0F3CF5L
    private const val MAX_TABLES = 512
    private const val MAX_NAME_RECORDS = 2_048
    private const val MAX_NAME_BYTES = 4_096
    private const val MAX_NAME_CHARS = 200
    private const val MAX_LICENSE_CHARS = 600
    private const val MAX_LICENSE_URL_CHARS = 2_048
    private const val LATIN_PROBE = 0x0041
    private const val MYANMAR_PROBE = 0x1000

    fun inspect(bytes: ByteArray): FontInspection {
        if (bytes.isEmpty()) return FontInspection.Failure(FontInspectionFailure.EMPTY)
        if (bytes.size > MAX_FONT_BYTES) {
            return FontInspection.Failure(FontInspectionFailure.TOO_LARGE)
        }
        val format = detectFormat(bytes)
            ?: return FontInspection.Failure(FontInspectionFailure.UNSUPPORTED_FORMAT)
        if (bytes.size < 12) return invalid()
        val numTables = u16(bytes, 4)
        if (numTables !in 1..MAX_TABLES) return invalid()
        val directoryEnd = 12L + numTables.toLong() * 16L
        if (directoryEnd > bytes.size) return invalid()

        val tables = mutableMapOf<String, TableRecord>()
        for (index in 0 until numTables) {
            val recordOffset = 12 + index * 16
            val tag = ascii(bytes, recordOffset, 4) ?: return invalid()
            val offset = u32(bytes, recordOffset + 8)
            val length = u32(bytes, recordOffset + 12)
            if (offset < directoryEnd || length < 0L) return invalid()
            val end = offset + length
            if (offset > bytes.size || end > bytes.size) return invalid()
            tables[tag] = TableRecord(offset.toInt(), length.toInt())
        }

        val head = tables["head"] ?: return invalid()
        if (head.length < MIN_HEAD_LENGTH) return invalid()
        if (u32(bytes, head.offset + 12) != HEAD_MAGIC) return invalid()
        val macStyle = u16(bytes, head.offset + 44)
        val headItalic = (macStyle and 0x0002) != 0

        val nameTable = tables["name"] ?: return invalid()
        val names = parseNames(bytes, nameTable)
        val familyName = names[NAME_FAMILY]
            ?: names[NAME_TYPOGRAPHIC_FAMILY]
            ?: return invalid()
        val styleName = names[NAME_SUBFAMILY] ?: names[NAME_TYPOGRAPHIC_SUBFAMILY]

        val os2 = tables["OS/2"]?.let { parseOs2(bytes, it) } ?: Os2Info(null, FontEmbeddingPermission.UNKNOWN)
        val coverage = tables["cmap"]?.let { parseCmap(bytes, it) } ?: CmapCoverage(
            Latin = FontCoverage.UNKNOWN,
            Myanmar = FontCoverage.UNKNOWN,
        )

        val metadata = FontMetadata(
            familyName = familyName,
            styleName = styleName,
            fullName = names[NAME_FULL_NAME],
            version = names[NAME_VERSION],
            manufacturer = names[NAME_MANUFACTURER],
            designer = names[NAME_DESIGNER],
            licenseName = names[NAME_LICENSE],
            licenseUrl = names[NAME_LICENSE_URL],
            format = format,
            weight = os2.weight,
            italic = headItalic || styleName?.contains("italic", ignoreCase = true) == true,
            latinCoverage = coverage.Latin,
            myanmarCoverage = coverage.Myanmar,
            embeddingPermission = os2.embeddingPermission,
        )
        return FontInspection.Success(metadata)
    }

    private fun detectFormat(bytes: ByteArray): FontFormat? {
        if (bytes.size < 4) return null
        return when {
            u32(bytes, 0) == 0x00010000L -> FontFormat.TTF
            ascii(bytes, 0, 4) == "true" -> FontFormat.TTF
            ascii(bytes, 0, 4) == "OTTO" -> FontFormat.OTF
            else -> null
        }
    }

    private fun parseOs2(bytes: ByteArray, table: TableRecord): Os2Info {
        if (table.length < 10) return Os2Info(null, FontEmbeddingPermission.UNKNOWN)
        val weight = u16(bytes, table.offset + 4).takeIf {
            it in FontDescriptor.MIN_FONT_WEIGHT..FontDescriptor.MAX_FONT_WEIGHT
        }
        val fsType = u16(bytes, table.offset + 8)
        val usage = fsType and 0x000F
        val permission = when {
            (fsType and 0x0002) != 0 -> FontEmbeddingPermission.RESTRICTED
            usage == 0x0004 || usage == 0x0008 -> FontEmbeddingPermission.RESTRICTED
            fsType == 0 -> FontEmbeddingPermission.PERMITTED
            else -> FontEmbeddingPermission.UNKNOWN
        }
        return Os2Info(weight, permission)
    }

    private fun parseNames(bytes: ByteArray, table: TableRecord): Map<Int, String> {
        if (table.length < 6) return emptyMap()
        val format = u16(bytes, table.offset)
        if (format != 0 && format != 1) return emptyMap()
        val count = u16(bytes, table.offset + 2)
        val stringOffset = u16(bytes, table.offset + 4)
        if (count > MAX_NAME_RECORDS) return emptyMap()
        val recordsEnd = 6L + count.toLong() * 12L
        if (recordsEnd > table.length || stringOffset < recordsEnd || stringOffset > table.length) {
            return emptyMap()
        }
        val best = mutableMapOf<Int, ScoredName>()
        for (index in 0 until count) {
            val record = table.offset + 6 + index * 12
            val platformId = u16(bytes, record)
            val encodingId = u16(bytes, record + 2)
            val languageId = u16(bytes, record + 4)
            val nameId = u16(bytes, record + 6)
            val length = u16(bytes, record + 8)
            val offset = u16(bytes, record + 10)
            if (length > MAX_NAME_BYTES) continue
            val start = table.offset.toLong() + stringOffset.toLong() + offset.toLong()
            val end = start + length.toLong()
            if (end > table.offset.toLong() + table.length) continue
            if (nameId !in DISPLAY_NAME_IDS) continue
            if (!isUnicodeName(platformId, encodingId)) continue
            if (length % 2 != 0) continue
            val decoded = sanitize(
                String(bytes, start.toInt(), length, Charsets.UTF_16BE),
                if (nameId == NAME_LICENSE) MAX_LICENSE_CHARS else MAX_NAME_CHARS,
            ) ?: continue
            val score = when {
                platformId == 3 && languageId == 0x0409 -> 4
                platformId == 3 -> 3
                platformId == 0 -> 2
                else -> 0
            }
            val existing = best[nameId]
            if (existing == null || score > existing.score) {
                best[nameId] = ScoredName(decoded, score)
            }
        }
        return best.mapValues { it.value.value }
    }

    private fun isUnicodeName(platformId: Int, encodingId: Int): Boolean =
        platformId == 0 || (platformId == 3 && encodingId in setOf(0, 1, 10))

    private fun parseCmap(bytes: ByteArray, table: TableRecord): CmapCoverage {
        if (table.length < 4) return CmapCoverage(FontCoverage.UNKNOWN, FontCoverage.UNKNOWN)
        if (u16(bytes, table.offset) != 0) {
            return CmapCoverage(FontCoverage.UNKNOWN, FontCoverage.UNKNOWN)
        }
        val count = u16(bytes, table.offset + 2)
        if (count > 256) return CmapCoverage(FontCoverage.UNKNOWN, FontCoverage.UNKNOWN)
        val recordsEnd = 4L + count.toLong() * 8L
        if (recordsEnd > table.length) {
            return CmapCoverage(FontCoverage.UNKNOWN, FontCoverage.UNKNOWN)
        }
        var anyValid = false
        var latin = false
        var myanmar = false
        for (index in 0 until count) {
            val record = table.offset + 4 + index * 8
            val subOffset = u32(bytes, record + 4)
            if (subOffset < 0L || subOffset > table.length - 2L) continue
            val absolute = table.offset.toLong() + subOffset
            if (absolute > Int.MAX_VALUE) continue
            val subtableLength = table.length.toLong() - subOffset
            val supported = parseCmapSubtable(bytes, absolute.toInt(), subtableLength) ?: continue
            anyValid = true
            latin = latin || supported.latin
            myanmar = myanmar || supported.myanmar
            if (latin && myanmar) break
        }
        if (!anyValid) return CmapCoverage(FontCoverage.UNKNOWN, FontCoverage.UNKNOWN)
        return CmapCoverage(
            Latin = if (latin) FontCoverage.SUPPORTED else FontCoverage.MISSING,
            Myanmar = if (myanmar) FontCoverage.SUPPORTED else FontCoverage.MISSING,
        )
    }

    private fun parseCmapSubtable(
        bytes: ByteArray,
        offset: Int,
        availableLength: Long,
    ): CoverageProbe? {
        if (availableLength < 4L) return null
        return when (u16(bytes, offset)) {
            4 -> parseCmapFormat4(bytes, offset, availableLength)
            12 -> parseCmapFormat12(bytes, offset, availableLength)
            else -> null
        }
    }

    private fun parseCmapFormat4(
        bytes: ByteArray,
        offset: Int,
        availableLength: Long,
    ): CoverageProbe? {
        if (availableLength < 16L) return null
        val declaredLength = u16(bytes, offset + 2)
        if (declaredLength < 16 || declaredLength.toLong() > availableLength) return null
        val segCountX2 = u16(bytes, offset + 6)
        if (segCountX2 == 0 || segCountX2 % 2 != 0) return null
        val segCount = segCountX2 / 2
        val endCodes = 14
        val startCodes = endCodes + segCount * 2 + 2
        val idDeltas = startCodes + segCount * 2
        val idRangeOffsets = idDeltas + segCount * 2
        val glyphArray = idRangeOffsets + segCount * 2
        if (glyphArray > declaredLength) return null
        fun supports(codePoint: Int): Boolean? {
            if (codePoint !in 0..0xFFFF) return false
            var segment = -1
            for (index in 0 until segCount) {
                val endCode = u16(bytes, offset + endCodes + index * 2)
                if (endCode >= codePoint) {
                    segment = index
                    break
                }
            }
            if (segment < 0) return false
            val startCode = u16(bytes, offset + startCodes + segment * 2)
            if (codePoint < startCode) return false
            val delta = u16(bytes, offset + idDeltas + segment * 2)
            val rangeOffset = u16(bytes, offset + idRangeOffsets + segment * 2)
            val glyph = if (rangeOffset == 0) {
                (codePoint + delta) and 0xFFFF
            } else {
                val glyphOffset = idRangeOffsets + segment * 2 + rangeOffset +
                    (codePoint - startCode) * 2
                if (glyphOffset < 0 || glyphOffset + 2 > declaredLength) return null
                u16(bytes, offset + glyphOffset)
            }
            if (glyph == 0) return false
            return ((glyph + delta) and 0xFFFF) != 0
        }
        val latin = supports(LATIN_PROBE) ?: return null
        val myanmar = supports(MYANMAR_PROBE) ?: return null
        return CoverageProbe(latin = latin, myanmar = myanmar)
    }

    private fun parseCmapFormat12(
        bytes: ByteArray,
        offset: Int,
        availableLength: Long,
    ): CoverageProbe? {
        if (availableLength < 16L) return null
        val declaredLength = u32(bytes, offset + 4)
        if (declaredLength < 16L || declaredLength > availableLength || declaredLength > Int.MAX_VALUE) {
            return null
        }
        val length = declaredLength.toInt()
        val groups = u32(bytes, offset + 12)
        if (groups < 0L || groups > 100_000L) return null
        if (16L + groups * 12L > length.toLong()) return null
        fun supports(codePoint: Int): Boolean {
            val target = codePoint.toLong()
            for (index in 0 until groups.toInt()) {
                val groupOffset = offset + 16 + index * 12
                val startChar = u32(bytes, groupOffset)
                val endChar = u32(bytes, groupOffset + 4)
                if (target < startChar) return false
                if (target <= endChar) {
                    val startGlyph = u32(bytes, groupOffset + 8)
                    return startGlyph != 0L && startGlyph + (target - startChar) != 0L
                }
            }
            return false
        }
        return CoverageProbe(
            latin = supports(LATIN_PROBE),
            myanmar = supports(MYANMAR_PROBE),
        )
    }

    private fun sanitize(raw: String, maxChars: Int): String? {
        val builder = StringBuilder(minOf(raw.length, maxChars))
        var pendingSpace = false
        for (character in raw) {
            if (builder.length >= maxChars) break
            when {
                character == '\uFEFF' -> Unit
                character.isWhitespace() || character.isISOControl() -> pendingSpace = builder.isNotEmpty()
                else -> {
                    if (pendingSpace && builder.isNotEmpty() && builder.length < maxChars) {
                        builder.append(' ')
                    }
                    pendingSpace = false
                    builder.append(character)
                }
            }
        }
        return builder.toString().trim().takeIf { it.isNotEmpty() }
    }

    private fun invalid(): FontInspection = FontInspection.Failure(FontInspectionFailure.INVALID_FONT)

    private fun u16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun u32(bytes: ByteArray, offset: Int): Long =
        (u16(bytes, offset).toLong() shl 16) or u16(bytes, offset + 2).toLong()

    private fun ascii(bytes: ByteArray, offset: Int, length: Int): String? {
        if (offset < 0 || length < 0 || offset.toLong() + length.toLong() > bytes.size) return null
        val characters = CharArray(length)
        for (index in 0 until length) {
            val value = bytes[offset + index].toInt() and 0xFF
            if (value !in 0x20..0x7E) return null
            characters[index] = value.toChar()
        }
        return String(characters)
    }

    private data class TableRecord(val offset: Int, val length: Int)

    private data class ScoredName(val value: String, val score: Int)

    private data class Os2Info(
        val weight: Int?,
        val embeddingPermission: FontEmbeddingPermission,
    )

    private data class CmapCoverage(
        val Latin: FontCoverage,
        val Myanmar: FontCoverage,
    )

    private data class CoverageProbe(
        val latin: Boolean,
        val myanmar: Boolean,
    )

    private const val NAME_FAMILY = 1
    private const val NAME_SUBFAMILY = 2
    private const val NAME_FULL_NAME = 4
    private const val NAME_VERSION = 5
    private const val NAME_TYPOGRAPHIC_FAMILY = 16
    private const val NAME_TYPOGRAPHIC_SUBFAMILY = 17
    private const val NAME_MANUFACTURER = 8
    private const val NAME_DESIGNER = 9
    private const val NAME_LICENSE = 13
    private const val NAME_LICENSE_URL = 14
    private val DISPLAY_NAME_IDS = setOf(
        NAME_FAMILY,
        NAME_SUBFAMILY,
        NAME_FULL_NAME,
        NAME_VERSION,
        NAME_MANUFACTURER,
        NAME_DESIGNER,
        NAME_LICENSE,
        NAME_LICENSE_URL,
        NAME_TYPOGRAPHIC_FAMILY,
        NAME_TYPOGRAPHIC_SUBFAMILY,
    )
}
