package com.universaldocumentstudio.app.domain.fonts

import com.universaldocumentstudio.app.fonts.FontTestData
import com.universaldocumentstudio.app.fonts.FontTestSignature
import com.universaldocumentstudio.app.fonts.TestNameRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SfntFontInspectorTest {
    @Test
    fun `valid TTF metadata is mapped conservatively`() {
        val metadata = inspectSuccess(FontTestData.buildFont())

        assertEquals("Test Sans", metadata.familyName)
        assertEquals("Regular", metadata.styleName)
        assertEquals("Test Sans Regular", metadata.fullName)
        assertEquals("Version 1.0", metadata.version)
        assertEquals("Test Foundry", metadata.manufacturer)
        assertEquals("Test Designer", metadata.designer)
        assertEquals(FontLicense("Test License", "https://example.test/license"), metadata.license)
        assertEquals(FontFormat.TTF, metadata.format)
        assertEquals(400, metadata.weight)
        assertFalse(metadata.italic!!)
        assertEquals(FontCoverage.SUPPORTED, metadata.latinCoverage)
        assertEquals(FontCoverage.SUPPORTED, metadata.myanmarCoverage)
        assertEquals(FontEmbeddingPermission.PERMITTED, metadata.embeddingPermission)
        assertEquals("Test Sans Regular", metadata.displayName)
    }

    @Test
    fun `OTF format 12 is parsed and restricted fsType wins`() {
        val metadata = inspectSuccess(
            FontTestData.buildFont(
                signature = FontTestSignature.OTF,
                cmapFormat = 12,
                latin = true,
                myanmar = false,
                fsType = 0x0002,
                weight = 700,
                style = "Bold",
                license = null,
                licenseUrl = null,
            ),
        )

        assertEquals(FontFormat.OTF, metadata.format)
        assertEquals(700, metadata.weight)
        assertEquals(FontCoverage.SUPPORTED, metadata.latinCoverage)
        assertEquals(FontCoverage.MISSING, metadata.myanmarCoverage)
        assertEquals(FontEmbeddingPermission.RESTRICTED, metadata.embeddingPermission)
        assertNull(metadata.license)
    }

    @Test
    fun `true signature is accepted as TrueType`() {
        val metadata = inspectSuccess(
            FontTestData.buildFont(signature = FontTestSignature.TRUE),
        )

        assertEquals(FontFormat.TTF, metadata.format)
    }

    @Test
    fun `embedding permission follows conservative fsType mapping`() {
        val cases = mapOf(
            0x0000 to FontEmbeddingPermission.PERMITTED,
            0x0002 to FontEmbeddingPermission.RESTRICTED,
            0x0004 to FontEmbeddingPermission.RESTRICTED,
            0x0008 to FontEmbeddingPermission.RESTRICTED,
            0x0006 to FontEmbeddingPermission.RESTRICTED,
            0x000E to FontEmbeddingPermission.RESTRICTED,
            0x0100 to FontEmbeddingPermission.UNKNOWN,
            0x0200 to FontEmbeddingPermission.UNKNOWN,
            0x0001 to FontEmbeddingPermission.UNKNOWN,
        )
        cases.forEach { (fsType, expected) ->
            val metadata = inspectSuccess(FontTestData.buildFont(fsType = fsType))
            assertEquals("fsType=0x${fsType.toString(16)}", expected, metadata.embeddingPermission)
        }
    }

    @Test
    fun `missing OS2 and cmap tables yield unknown metadata`() {
        val metadata = inspectSuccess(
            FontTestData.buildFont(
                includeOs2 = false,
                includeCmap = false,
            ),
        )

        assertNull(metadata.weight)
        assertEquals(FontEmbeddingPermission.UNKNOWN, metadata.embeddingPermission)
        assertEquals(FontCoverage.UNKNOWN, metadata.latinCoverage)
        assertEquals(FontCoverage.UNKNOWN, metadata.myanmarCoverage)
    }

    @Test
    fun `valid cmap with no requested scripts reports missing coverage`() {
        val metadata = inspectSuccess(
            FontTestData.buildFont(latin = false, myanmar = false),
        )

        assertEquals(FontCoverage.MISSING, metadata.latinCoverage)
        assertEquals(FontCoverage.MISSING, metadata.myanmarCoverage)
    }

    @Test
    fun `italic is inferred from head macStyle or style name`() {
        val headItalic = inspectSuccess(FontTestData.buildFont(italic = true))
        val styleItalic = inspectSuccess(
            FontTestData.buildFont(style = "Italic", italic = false),
        )

        assertTrue(headItalic.italic == true)
        assertTrue(styleItalic.italic == true)
    }

    @Test
    fun `platform 3 English name wins and typographic family is fallback`() {
        val preferred = inspectSuccess(
            FontTestData.buildFont(
                family = null,
                style = null,
                fullName = null,
                extraNameRecords = listOf(
                    TestNameRecord(
                        nameId = 1,
                        value = "Platform Zero",
                        platformId = 0,
                        encodingId = 3,
                        languageId = 0,
                    ),
                    TestNameRecord(nameId = 1, value = "Windows Family"),
                ),
            ),
        )
        val typographic = inspectSuccess(
            FontTestData.buildFont(
                family = null,
                style = null,
                fullName = null,
                extraNameRecords = listOf(
                    TestNameRecord(nameId = 16, value = "Typographic Family"),
                ),
            ),
        )

        assertEquals("Windows Family", preferred.familyName)
        assertEquals("Windows Family", preferred.displayName)
        assertEquals("Typographic Family", typographic.familyName)
        assertEquals("Typographic Family", typographic.displayName)
    }

    @Test
    fun `control characters in name strings are sanitized`() {
        val metadata = inspectSuccess(
            FontTestData.buildFont(family = "  Test\u0000\tSans  "),
        )

        assertEquals("Test Sans", metadata.familyName)
    }

    @Test
    fun `empty oversized and unsupported inputs are rejected`() {
        assertEquals(
            FontInspection.Failure(FontInspectionFailure.EMPTY),
            SfntFontInspector.inspect(ByteArray(0)),
        )
        assertEquals(
            FontInspection.Failure(FontInspectionFailure.TOO_LARGE),
            SfntFontInspector.inspect(ByteArray(SfntFontInspector.MAX_FONT_BYTES + 1)),
        )
        assertEquals(
            FontInspection.Failure(FontInspectionFailure.UNSUPPORTED_FORMAT),
            SfntFontInspector.inspect(
                FontTestData.assembleSfnt(emptyList(), FontTestSignature.WOFF),
            ),
        )
        assertEquals(
            FontInspection.Failure(FontInspectionFailure.UNSUPPORTED_FORMAT),
            SfntFontInspector.inspect(
                FontTestData.assembleSfnt(emptyList(), FontTestSignature.TTC),
            ),
        )
        val emptyTableDirectory = ByteArray(12).also { bytes ->
            FontTestData.writeU32(bytes, 0, 0x00010000L)
        }
        assertEquals(
            FontInspection.Failure(FontInspectionFailure.INVALID_FONT),
            SfntFontInspector.inspect(emptyTableDirectory),
        )
    }

    @Test
    fun `missing required tables or family name are rejected`() {
        val noHead = FontTestData.assembleSfnt(
            listOf(
                "name" to FontTestData.nameTable(listOf(TestNameRecord(1, "No Head"))),
            ),
        )
        val badHead = FontTestData.assembleSfnt(
            listOf(
                "head" to FontTestData.headTable(magic = 0),
                "name" to FontTestData.nameTable(listOf(TestNameRecord(1, "Bad Head"))),
            ),
        )
        val noName = FontTestData.buildFont(includeName = false)
        val noFamily = FontTestData.buildFont(family = null)
        val nonUnicodeFamily = FontTestData.buildFont(
            family = null,
            extraNameRecords = listOf(
                TestNameRecord(
                    nameId = 1,
                    value = "Mac Only",
                    platformId = 1,
                    encodingId = 0,
                    languageId = 0,
                ),
            ),
        )

        listOf(noHead, badHead, noName, noFamily, nonUnicodeFamily).forEach { bytes ->
            assertEquals(
                FontInspection.Failure(FontInspectionFailure.INVALID_FONT),
                SfntFontInspector.inspect(bytes),
            )
        }
    }

    @Test
    fun `truncated or out of bounds font data is rejected`() {
        val valid = FontTestData.buildFont()
        val truncated = valid.copyOf(20)
        val outOfBounds = valid.copyOf()
        FontTestData.writeU32(outOfBounds, 12 + 8, Int.MAX_VALUE.toLong())

        assertEquals(
            FontInspection.Failure(FontInspectionFailure.INVALID_FONT),
            SfntFontInspector.inspect(truncated),
        )
        assertEquals(
            FontInspection.Failure(FontInspectionFailure.INVALID_FONT),
            SfntFontInspector.inspect(outOfBounds),
        )
    }

    @Test
    fun `malformed cmap subtable is reported as unknown coverage`() {
        val bytes = FontTestData.assembleSfnt(
            listOf(
                "head" to FontTestData.headTable(),
                "name" to FontTestData.nameTable(listOf(TestNameRecord(1, "Broken Cmap"))),
                "OS/2" to FontTestData.os2Table(),
                "cmap" to FontTestData.cmapTable(ByteArray(2)),
            ),
        )
        val metadata = inspectSuccess(bytes)

        assertEquals(FontCoverage.UNKNOWN, metadata.latinCoverage)
        assertEquals(FontCoverage.UNKNOWN, metadata.myanmarCoverage)
    }

    private fun inspectSuccess(bytes: ByteArray): FontMetadata =
        (SfntFontInspector.inspect(bytes) as FontInspection.Success).metadata
}
