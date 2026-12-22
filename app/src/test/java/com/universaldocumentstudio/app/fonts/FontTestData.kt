package com.universaldocumentstudio.app.fonts

enum class FontTestSignature {
    TTF,
    TRUE,
    OTF,
    WOFF,
    TTC,
}

data class TestNameRecord(
    val nameId: Int,
    val value: String,
    val platformId: Int = 3,
    val encodingId: Int = 1,
    val languageId: Int = 0x0409,
)

object FontTestData {
    fun buildFont(
        family: String? = "Test Sans",
        style: String? = "Regular",
        fullName: String? = "Test Sans Regular",
        version: String? = "Version 1.0",
        manufacturer: String? = "Test Foundry",
        designer: String? = "Test Designer",
        license: String? = "Test License",
        licenseUrl: String? = "https://example.test/license",
        weight: Int = 400,
        fsType: Int = 0,
        italic: Boolean = false,
        includeOs2: Boolean = true,
        includeCmap: Boolean = true,
        cmapFormat: Int = 4,
        latin: Boolean = true,
        myanmar: Boolean = true,
        signature: FontTestSignature = FontTestSignature.TTF,
        includeName: Boolean = true,
        extraNameRecords: List<TestNameRecord> = emptyList(),
    ): ByteArray {
        val tables = mutableListOf<Pair<String, ByteArray>>()
        tables += "head" to headTable(macStyle = if (italic) 0x0002 else 0)
        if (includeName) {
            val records = buildList {
                family?.let { add(TestNameRecord(1, it)) }
                style?.let { add(TestNameRecord(2, it)) }
                fullName?.let { add(TestNameRecord(4, it)) }
                version?.let { add(TestNameRecord(5, it)) }
                manufacturer?.let { add(TestNameRecord(8, it)) }
                designer?.let { add(TestNameRecord(9, it)) }
                license?.let { add(TestNameRecord(13, it)) }
                licenseUrl?.let { add(TestNameRecord(14, it)) }
                addAll(extraNameRecords)
            }
            tables += "name" to nameTable(records)
        }
        if (includeOs2) {
            tables += "OS/2" to os2Table(weight = weight, fsType = fsType)
        }
        if (includeCmap) {
            tables += "cmap" to when (cmapFormat) {
                12 -> cmapTable(
                    subtable = cmapFormat12(latin = latin, myanmar = myanmar),
                    platformId = 3,
                    encodingId = 10,
                )
                else -> cmapTable(
                    subtable = cmapFormat4(latin = latin, myanmar = myanmar),
                    platformId = 3,
                    encodingId = 1,
                )
            }
        }
        return assembleSfnt(tables, signature)
    }

    fun assembleSfnt(
        tables: List<Pair<String, ByteArray>>,
        signature: FontTestSignature = FontTestSignature.TTF,
    ): ByteArray {
        val directorySize = 12 + tables.size * 16
        val offsets = mutableListOf<Int>()
        var cursor = directorySize
        tables.forEach { (_, data) ->
            cursor = (cursor + 3) and 3.inv()
            offsets += cursor
            cursor += data.size
        }
        cursor = (cursor + 3) and 3.inv()
        val result = ByteArray(cursor)
        when (signature) {
            FontTestSignature.TTF -> writeU32(result, 0, 0x00010000L)
            FontTestSignature.TRUE -> "true".forEachIndexed { index, char ->
                result[index] = char.code.toByte()
            }
            FontTestSignature.OTF -> "OTTO".forEachIndexed { index, char ->
                result[index] = char.code.toByte()
            }
            FontTestSignature.WOFF -> "wOFF".forEachIndexed { index, char ->
                result[index] = char.code.toByte()
            }
            FontTestSignature.TTC -> "ttcf".forEachIndexed { index, char ->
                result[index] = char.code.toByte()
            }
        }
        writeU16(result, 4, tables.size)
        tables.forEachIndexed { index, (tag, data) ->
            val record = 12 + index * 16
            val tagBytes = tag.padEnd(4, ' ').take(4).toByteArray(Charsets.US_ASCII)
            tagBytes.copyInto(result, record)
            writeU32(result, record + 4, 0L)
            writeU32(result, record + 8, offsets[index].toLong())
            writeU32(result, record + 12, data.size.toLong())
            data.copyInto(result, offsets[index])
        }
        return result
    }

    fun headTable(
        magic: Long = 0x5F0F3CF5L,
        macStyle: Int = 0,
    ): ByteArray = ByteArray(54).also { table ->
        writeU32(table, 12, magic)
        writeU16(table, 44, macStyle)
    }

    fun os2Table(
        weight: Int = 400,
        fsType: Int = 0,
    ): ByteArray = ByteArray(10).also { table ->
        writeU16(table, 4, weight)
        writeU16(table, 8, fsType)
    }

    fun nameTable(records: List<TestNameRecord>): ByteArray {
        val stringOffset = 6 + records.size * 12
        val encoded = records.map { record ->
            record.value.toByteArray(Charsets.UTF_16BE)
        }
        val total = stringOffset + encoded.sumOf { it.size }
        val result = ByteArray(total)
        writeU16(result, 0, 0)
        writeU16(result, 2, records.size)
        writeU16(result, 4, stringOffset)
        var stringCursor = stringOffset
        records.forEachIndexed { index, record ->
            val at = 6 + index * 12
            val bytes = encoded[index]
            writeU16(result, at, record.platformId)
            writeU16(result, at + 2, record.encodingId)
            writeU16(result, at + 4, record.languageId)
            writeU16(result, at + 6, record.nameId)
            writeU16(result, at + 8, bytes.size)
            writeU16(result, at + 10, stringCursor - stringOffset)
            bytes.copyInto(result, stringCursor)
            stringCursor += bytes.size
        }
        return result
    }

    fun cmapTable(
        subtable: ByteArray,
        platformId: Int = 3,
        encodingId: Int = 1,
    ): ByteArray {
        val result = ByteArray(12 + subtable.size)
        writeU16(result, 0, 0)
        writeU16(result, 2, 1)
        writeU16(result, 4, platformId)
        writeU16(result, 6, encodingId)
        writeU32(result, 8, 12L)
        subtable.copyInto(result, 12)
        return result
    }

    fun cmapFormat4(
        latin: Boolean = true,
        myanmar: Boolean = true,
    ): ByteArray {
        val segments = buildList {
            if (latin) add(Triple(0x0041, 0x0041, (1 - 0x0041) and 0xFFFF))
            if (myanmar) add(Triple(0x1000, 0x1000, (1 - 0x1000) and 0xFFFF))
            add(Triple(0xFFFF, 0xFFFF, 1))
        }
        val segmentCount = segments.size
        val length = 16 + segmentCount * 8
        val result = ByteArray(length)
        writeU16(result, 0, 4)
        writeU16(result, 2, length)
        writeU16(result, 4, 0)
        writeU16(result, 6, segmentCount * 2)
        writeU16(result, 8, 0)
        writeU16(result, 10, 0)
        writeU16(result, 12, 0)
        val endCodes = 14
        val startCodes = 16 + segmentCount * 2
        val idDeltas = 16 + segmentCount * 4
        val idRangeOffsets = 16 + segmentCount * 6
        writeU16(result, endCodes + segmentCount * 2, 0)
        segments.forEachIndexed { index, segment ->
            writeU16(result, endCodes + index * 2, segment.second)
            writeU16(result, startCodes + index * 2, segment.first)
            writeU16(result, idDeltas + index * 2, segment.third)
            writeU16(result, idRangeOffsets + index * 2, 0)
        }
        return result
    }

    fun cmapFormat12(
        latin: Boolean = true,
        myanmar: Boolean = true,
    ): ByteArray {
        val groups = buildList {
            if (latin) add(Triple(0x0041, 0x0041, 1))
            if (myanmar) add(Triple(0x1000, 0x1000, 1))
        }
        val result = ByteArray(16 + groups.size * 12)
        writeU16(result, 0, 12)
        writeU16(result, 2, 0)
        writeU32(result, 4, result.size.toLong())
        writeU32(result, 8, 0L)
        writeU32(result, 12, groups.size.toLong())
        groups.forEachIndexed { index, group ->
            val at = 16 + index * 12
            writeU32(result, at, group.first.toLong())
            writeU32(result, at + 4, group.second.toLong())
            writeU32(result, at + 8, group.third.toLong())
        }
        return result
    }

    fun writeU16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value ushr 8).toByte()
        bytes[offset + 1] = value.toByte()
    }

    fun writeU32(bytes: ByteArray, offset: Int, value: Long) {
        bytes[offset] = (value ushr 24).toByte()
        bytes[offset + 1] = (value ushr 16).toByte()
        bytes[offset + 2] = (value ushr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }
}
