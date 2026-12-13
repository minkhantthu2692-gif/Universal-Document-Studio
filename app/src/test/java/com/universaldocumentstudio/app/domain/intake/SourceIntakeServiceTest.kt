package com.universaldocumentstudio.app.domain.intake

import com.universaldocumentstudio.app.data.intake.LocalSourceStore
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SourceIntakeServiceTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var sourcesRoot: File
    private lateinit var store: LocalSourceStore

    @Before
    fun setUp() {
        sourcesRoot = temporaryFolder.newFolder("sources")
        store = LocalSourceStore(sourcesRoot, ioDispatcher = Dispatchers.Unconfined)
    }

    @Test
    fun `valid pdf is copied hashed and registered`() = runTest {
        val bytes = "%PDF-1.7\nhello world".toByteArray()
        val service = service()

        val result = service.intake(source(bytes))

        val registered = result as IntakeResult.Registered
        assertEquals(SourceFormat.PDF, registered.source.format)
        assertEquals(bytes.size.toLong(), registered.source.sizeBytes)
        assertEquals(sha256(bytes), registered.source.sha256)
        assertEquals(42L, registered.source.importedAtEpochMillis)
        assertEquals(listOf(registered.source), store.list())

        val stored = File(sourcesRoot, registered.source.storageRelativePath)
        assertTrue(stored.exists())
        assertArrayEquals(bytes, stored.readBytes())
        assertEquals("id-1/original.pdf", registered.source.storageRelativePath)
    }

    @Test
    fun `unsupported content is rejected without storing`() = runTest {
        val result = service().intake(
            source(
                bytes = byteArrayOf(0x00, 0x01, 0x02, 0x03),
                name = "data.bin",
                mime = "application/octet-stream",
            ),
        )

        assertEquals(IntakeRejection.UNSUPPORTED_FORMAT, (result as IntakeResult.Rejected).reason)
        assertTrue(store.list().isEmpty())
        assertTrue(incomingFiles().isEmpty())
    }

    @Test
    fun `declared size above the limit is rejected`() = runTest {
        val service = service(IntakePolicy(maxBytes = 10))

        val result = service.intake(
            source(bytes = "%PDF-1.7\n".toByteArray(), size = 11),
        )

        assertEquals(IntakeRejection.TOO_LARGE, (result as IntakeResult.Rejected).reason)
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun `stream exceeding the limit is rejected and cleaned up`() = runTest {
        val service = service(IntakePolicy(maxBytes = 12, signatureBytes = 8))
        val large = ("%PDF-1.7\n" + "x".repeat(20)).toByteArray()

        val result = service.intake(source(large))

        assertEquals(IntakeRejection.TOO_LARGE, (result as IntakeResult.Rejected).reason)
        assertTrue(store.list().isEmpty())
        assertTrue(incomingFiles().isEmpty())
    }

    @Test
    fun `docx container is accepted from mime and zip signature`() = runTest {
        val bytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00) + "content".toByteArray()

        val result = service().intake(
            source(
                bytes = bytes,
                name = "document.docx",
                mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            ),
        )

        val registered = result as IntakeResult.Registered
        assertEquals(SourceFormat.DOCX, registered.source.format)
        assertTrue(File(sourcesRoot, "id-1/original.docx").exists())
    }

    @Test
    fun `store failure removes the copied source`() = runTest {
        val failingStore = object : SourceStore {
            override suspend fun list(): List<SourceRegistration> = emptyList()
            override suspend fun find(id: String): SourceRegistration? = null
            override suspend fun add(registration: SourceRegistration) {
                throw SourceStoreException("boom")
            }
        }
        val service = SourceIntakeService(
            sourcesRoot = sourcesRoot,
            sourceStore = failingStore,
            ioDispatcher = Dispatchers.Unconfined,
            idGenerator = { "fail-id" },
        )

        val result = service.intake(source("%PDF-1.7\n".toByteArray()))

        assertTrue(result is IntakeResult.Failed)
        assertFalse(File(sourcesRoot, "fail-id").exists())
    }

    private fun service(policy: IntakePolicy = IntakePolicy()) = SourceIntakeService(
        sourcesRoot = sourcesRoot,
        sourceStore = store,
        policy = policy,
        clock = { 42L },
        idGenerator = { "id-1" },
        ioDispatcher = Dispatchers.Unconfined,
    )

    private fun source(
        bytes: ByteArray,
        name: String = "sample.pdf",
        mime: String? = "application/pdf",
        size: Long? = bytes.size.toLong(),
    ) = IntakeSource(
        displayName = name,
        declaredMimeType = mime,
        declaredSizeBytes = size,
        openStream = { ByteArrayInputStream(bytes) },
    )

    private fun incomingFiles(): List<File> =
        File(sourcesRoot, ".incoming").listFiles()?.toList().orEmpty()

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { byte ->
            (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
        }
    }
}
