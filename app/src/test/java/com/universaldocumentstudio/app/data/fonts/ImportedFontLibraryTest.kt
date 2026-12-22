package com.universaldocumentstudio.app.data.fonts

import com.universaldocumentstudio.app.domain.fonts.FontCoverage
import com.universaldocumentstudio.app.domain.fonts.FontEmbeddingPermission
import com.universaldocumentstudio.app.domain.fonts.FontFormat
import com.universaldocumentstudio.app.domain.fonts.FontImportFailureReason
import com.universaldocumentstudio.app.domain.fonts.FontImportResult
import com.universaldocumentstudio.app.domain.fonts.FontRemoveFailureReason
import com.universaldocumentstudio.app.domain.fonts.FontRemoveResult
import com.universaldocumentstudio.app.domain.fonts.FontSource
import com.universaldocumentstudio.app.fonts.FontTestData
import com.universaldocumentstudio.app.fonts.FontTestSignature
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImportedFontLibraryTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var directory: File

    @Before
    fun setUp() {
        directory = File(temporaryFolder.root, "fonts/imported")
    }

    @Test
    fun `import stores validated font under checksum name and lists metadata`() = runBlocking {
        val bytes = FontTestData.buildFont(license = "Test License")
        val library = library()
        val result = library.importStream { bytes.inputStream() }

        val success = result as FontImportResult.Success
        assertFalse(success.alreadyImported)
        assertEquals(FontSource.IMPORTED, success.font.source)
        assertEquals(FontFormat.TTF, success.font.format)
        assertEquals("Test Sans Regular", success.font.displayName)
        assertEquals("Test Sans", success.font.familyName)
        assertEquals("Test License", success.font.license?.name)
        assertEquals(FontCoverage.SUPPORTED, success.font.latinCoverage)
        assertEquals(FontCoverage.SUPPORTED, success.font.myanmarCoverage)
        assertEquals(FontEmbeddingPermission.PERMITTED, success.font.embeddingPermission)
        assertTrue(success.font.canRemove)
        assertEquals(400, success.font.weight)

        val expectedHash = ImportedFontLibrary.sha256(bytes)
        assertEquals("imported:$expectedHash.ttf", success.font.id)
        val stored = File(directory, "$expectedHash.ttf")
        assertTrue(stored.isFile)
        assertArrayEquals(bytes, stored.readBytes())
        assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".tmp") })

        val snapshot = library.list()
        assertEquals(1, snapshot.fonts.size)
        assertEquals(0, snapshot.skippedFiles)
        assertEquals(success.font, snapshot.fonts.single())
    }

    @Test
    fun `duplicate import reports already imported without creating another file`() = runBlocking {
        val bytes = FontTestData.buildFont()
        val library = library()

        val first = library.importStream { bytes.inputStream() } as FontImportResult.Success
        val second = library.importStream { ByteArrayInputStream(bytes) } as FontImportResult.Success

        assertFalse(first.alreadyImported)
        assertTrue(second.alreadyImported)
        assertEquals(first.font, second.font)
        assertEquals(1, directory.listFiles().orEmpty().size)
        assertEquals(1, library.list().fonts.size)
    }

    @Test
    fun `OTF import uses otf extension and records format`() = runBlocking {
        val bytes = FontTestData.buildFont(signature = FontTestSignature.OTF, cmapFormat = 12)
        val library = library()

        val success = library.importStream { bytes.inputStream() } as FontImportResult.Success

        assertEquals(FontFormat.OTF, success.font.format)
        assertEquals("imported:${ImportedFontLibrary.sha256(bytes)}.otf", success.font.id)
        assertTrue(File(directory, "${ImportedFontLibrary.sha256(bytes)}.otf").isFile)
    }

    @Test
    fun `invalid empty unsupported and oversized streams return typed failures`() = runBlocking {
        val library = library(maxFontBytes = 64)

        assertEquals(
            FontImportResult.Failure(FontImportFailureReason.EMPTY_FILE),
            library.importStream { ByteArray(0).inputStream() },
        )
        assertEquals(
            FontImportResult.Failure(FontImportFailureReason.UNSUPPORTED_FORMAT),
            library.importStream {
                FontTestData.assembleSfnt(emptyList(), FontTestSignature.WOFF).inputStream()
            },
        )
        assertEquals(
            FontImportResult.Failure(FontImportFailureReason.INVALID_FONT),
            library.importStream { byteArrayOf(0, 1, 0, 0, 0, 1).inputStream() },
        )
        val oversized = FontTestData.buildFont().copyOf(65)
        assertEquals(
            FontImportResult.Failure(FontImportFailureReason.TOO_LARGE),
            library.importStream { oversized.inputStream() },
        )
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `unreadable streams return unreadable and storage failures stay typed`() = runBlocking {
        val library = library()

        assertEquals(
            FontImportResult.Failure(FontImportFailureReason.UNREADABLE),
            library.importStream { null },
        )
        assertEquals(
            FontImportResult.Failure(FontImportFailureReason.UNREADABLE),
            library.importStream { throw IOException("unreadable") },
        )
        assertEquals(
            FontImportResult.Failure(FontImportFailureReason.UNREADABLE),
            library.importStream { throw SecurityException("denied") },
        )

        val fileInsteadOfDirectory = File(temporaryFolder.root, "not-a-directory")
        assertTrue(fileInsteadOfDirectory.createNewFile())
        val brokenLibrary = ImportedFontLibrary(
            directory = fileInsteadOfDirectory,
            ioDispatcher = Dispatchers.Unconfined,
        )
        assertEquals(
            FontImportResult.Failure(FontImportFailureReason.STORAGE_ERROR),
            brokenLibrary.importStream { FontTestData.buildFont().inputStream() },
        )
        assertTrue(runCatching { brokenLibrary.list() }.exceptionOrNull() is IOException)
    }

    @Test
    fun `import limit is enforced but duplicates still resolve`() = runBlocking {
        val firstBytes = FontTestData.buildFont(family = "First Sans")
        val secondBytes = FontTestData.buildFont(family = "Second Sans")
        val library = library(maxImportedFonts = 1)

        val first = library.importStream { firstBytes.inputStream() } as FontImportResult.Success
        val duplicate = library.importStream { firstBytes.inputStream() } as FontImportResult.Success
        val limited = library.importStream { secondBytes.inputStream() }

        assertFalse(first.alreadyImported)
        assertTrue(duplicate.alreadyImported)
        assertEquals(
            FontImportResult.Failure(FontImportFailureReason.LIMIT_REACHED),
            limited,
        )
        assertEquals(1, directory.listFiles().orEmpty().size)
    }

    @Test
    fun `list ignores temp files invalid names and corrupt named files`() = runBlocking {
        val validBytes = FontTestData.buildFont(
            family = "Valid Sans",
            fullName = "Valid Sans Regular",
        )
        val validHash = ImportedFontLibrary.sha256(validBytes)
        File(directory, "$validHash.ttf").apply {
            parentFile?.mkdirs()
            writeBytes(validBytes)
        }
        File(directory, "not-a-font.ttf").writeBytes(validBytes)
        File(directory, ".font-import-123.tmp").writeBytes(validBytes)
        val wrongHashBytes = FontTestData.buildFont(family = "Wrong Hash")
        File(directory, "${"0".repeat(64)}.ttf").writeBytes(wrongHashBytes)
        val emptyHash = ImportedFontLibrary.sha256(ByteArray(0))
        File(directory, "$emptyHash.otf").writeBytes(ByteArray(0))
        File(directory, "${"a".repeat(64)}.ttf").mkdirs()

        val snapshot = library().list()

        assertEquals(listOf("Valid Sans Regular"), snapshot.fonts.map { it.displayName })
        assertEquals(3, snapshot.skippedFiles)
    }

    @Test
    fun `remove only deletes valid imported ids and is idempotent`() = runBlocking {
        val bytes = FontTestData.buildFont()
        val library = library()
        val imported = library.importStream { bytes.inputStream() } as FontImportResult.Success
        val stored = ImportedFontFiles.resolve(temporaryFolder.root, imported.font.id)
        assertTrue(stored != null && stored.isFile)

        assertEquals(
            FontRemoveResult.Failure(FontRemoveFailureReason.NOT_REMOVABLE),
            library.remove("builtin:sans-serif"),
        )
        assertEquals(
            FontRemoveResult.Failure(FontRemoveFailureReason.NOT_REMOVABLE),
            library.remove("imported:../escape.ttf"),
        )
        assertTrue(stored!!.exists())

        assertEquals(FontRemoveResult.Success, library.remove(imported.font.id))
        assertFalse(stored.exists())
        assertTrue(library.list().fonts.isEmpty())
        assertEquals(FontRemoveResult.Success, library.remove(imported.font.id))
    }

    @Test
    fun `non-file entry with a valid imported id is not removed`() = runBlocking {
        val bytes = FontTestData.buildFont()
        val id = "imported:${ImportedFontLibrary.sha256(bytes)}.ttf"
        directory.resolve("${ImportedFontLibrary.sha256(bytes)}.ttf").mkdirs()

        val result = library().remove(id)

        assertEquals(
            FontRemoveResult.Failure(FontRemoveFailureReason.STORAGE_ERROR),
            result,
        )
        assertNull(ImportedFontFiles.resolve(temporaryFolder.root, "imported:${"0".repeat(64)}.ttf"))
    }

    @Test
    fun `imported preview resolver rejects unsafe ids and accepts stored files`() {
        val bytes = FontTestData.buildFont()
        val filename = "${ImportedFontLibrary.sha256(bytes)}.ttf"
        directory.mkdirs()
        File(directory, filename).writeBytes(bytes)
        val id = "imported:$filename"

        assertTrue(ImportedFontFiles.resolve(temporaryFolder.root, id)?.isFile == true)
        assertNull(ImportedFontFiles.resolve(temporaryFolder.root, "builtin:sans-serif"))
        assertNull(ImportedFontFiles.resolve(temporaryFolder.root, "imported:../$filename"))
        assertNull(ImportedFontFiles.resolve(temporaryFolder.root, "imported:${"0".repeat(64)}.ttf"))
        assertEquals(ImportedFontFiles.directory(temporaryFolder.root), directory)
    }

    private fun library(
        maxImportedFonts: Int = 32,
        maxFontBytes: Int = 16 * 1024 * 1024,
    ): ImportedFontLibrary = ImportedFontLibrary(
        directory = directory,
        ioDispatcher = Dispatchers.Unconfined,
        maxImportedFonts = maxImportedFonts,
        maxFontBytes = maxFontBytes,
    )
}
