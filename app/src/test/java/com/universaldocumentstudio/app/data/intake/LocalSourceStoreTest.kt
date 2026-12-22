package com.universaldocumentstudio.app.data.intake

import com.universaldocumentstudio.app.domain.intake.SourceFormat
import com.universaldocumentstudio.app.domain.intake.SourceRegistration
import com.universaldocumentstudio.app.domain.intake.SourceStoreException
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalSourceStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var sourcesRoot: File
    private lateinit var store: LocalSourceStore

    @Before
    fun setUp() {
        sourcesRoot = temporaryFolder.newFolder("sources")
        store = newStore()
    }

    @Test
    fun `empty store lists nothing`() = runTest {
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun `add persists and survives reopen`() = runTest {
        val registration = registration()

        store.add(registration)

        assertEquals(listOf(registration), store.list())
        assertEquals(registration, store.find(registration.id))
        assertEquals(listOf(registration), newStore().list())
    }

    @Test
    fun `adding an existing id replaces the entry`() = runTest {
        store.add(registration(displayName = "first.pdf"))
        store.add(registration(displayName = "second.pdf"))

        val entries = store.list()

        assertEquals(1, entries.size)
        assertEquals("second.pdf", entries.single().displayName)
    }

    @Test
    fun `malformed index is reported`() = runTest {
        File(sourcesRoot, LocalSourceStore.INDEX_FILE).writeText("{not valid json")

        try {
            store.list()
            fail("Expected SourceStoreException")
        } catch (expected: SourceStoreException) {
            // expected
        }
    }

    @Test
    fun `oversized index is reported`() = runTest {
        File(sourcesRoot, LocalSourceStore.INDEX_FILE).writeBytes(
            ByteArray((LocalSourceStore.MAX_INDEX_BYTES + 1L).toInt()),
        )

        try {
            store.list()
            fail("Expected SourceStoreException")
        } catch (expected: SourceStoreException) {
            // expected
        }
    }

    private fun newStore(): LocalSourceStore =
        LocalSourceStore(sourcesRoot, ioDispatcher = Dispatchers.Unconfined)

    private fun registration(
        id: String = "source-1",
        displayName: String = "file.pdf",
    ) = SourceRegistration(
        id = id,
        displayName = displayName,
        mimeType = "application/pdf",
        declaredMimeType = "application/pdf",
        declaredMimeMatched = true,
        format = SourceFormat.PDF,
        sizeBytes = 123,
        sha256 = "abc123",
        importedAtEpochMillis = 1_000,
        storageRelativePath = "$id/original.pdf",
    )
}
