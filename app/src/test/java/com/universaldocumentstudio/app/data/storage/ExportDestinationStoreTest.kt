package com.universaldocumentstudio.app.data.storage

import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ExportDestinationStoreTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `read returns null when nothing is stored`() = runTest {
        assertNull(store().read())
    }

    @Test
    fun `write and read round trip a normalized destination`() = runTest {
        val store = store()
        val destination = StoredExportDestination(
            treeUri = "content://com.android.externalstorage.documents/tree/primary%3ADownload",
            folderName = "  Down\nloads  ",
        )

        store.write(destination)

        val read = store.read()
        assertEquals(destination.treeUri, read?.treeUri)
        assertEquals("Downloads", read?.folderName)
        assertEquals(1, read?.version)
    }

    @Test
    fun `write replaces an existing destination and clear removes it`() = runTest {
        val store = store()
        store.write(
            StoredExportDestination(treeUri = "content://provider/tree/first", folderName = "First"),
        )
        store.write(
            StoredExportDestination(treeUri = "content://provider/tree/second", folderName = "Second"),
        )

        val replaced = store.read()
        assertEquals("content://provider/tree/second", replaced?.treeUri)
        assertEquals("Second", replaced?.folderName)

        store.clear()
        assertNull(store.read())
        assertFalse(file().exists())
        store.clear()
    }

    @Test
    fun `folder name is bounded and control characters are removed`() = runTest {
        val store = store()
        val longName = "A".repeat(120)

        store.write(
            StoredExportDestination(treeUri = "content://provider/tree/a", folderName = longName),
        )
        assertEquals(80, store.read()?.folderName?.length)

        store.write(
            StoredExportDestination(treeUri = "content://provider/tree/b", folderName = "\u0000 \n "),
        )
        assertNull(store.read()?.folderName)
    }

    @Test
    fun `invalid malformed and unsupported stored data reads as not set`() = runTest {
        val cases = listOf(
            "not json",
            """{"version":2,"treeUri":"content://provider/tree/a","folderName":"A"}""",
            """{"version":1,"treeUri":"https://example.com/a","folderName":"A"}""",
            """{"version":1,"treeUri":"","folderName":"A"}""",
            """{"version":1,"folderName":"A"}""",
        )
        cases.forEach { raw ->
            val stored = file()
            stored.parentFile?.mkdirs()
            stored.writeText(raw)
            assertNull(raw, store().read())
        }
    }

    @Test
    fun `oversized stored data reads as not set`() = runTest {
        val stored = file()
        stored.parentFile?.mkdirs()
        stored.writeBytes(ByteArray((ExportDestinationStore.MAX_STORE_BYTES + 1L).toInt()))

        assertNull(store().read())
    }

    @Test
    fun `write rejects invalid destinations`() = runTest {
        val store = store()
        val invalidUris = listOf("", "https://example.com/tree", "/data/user/0/app/files")
        invalidUris.forEach { uri ->
            val failed = runCatching {
                store.write(StoredExportDestination(treeUri = uri, folderName = "Bad"))
            }.isFailure
            assertTrue(uri, failed)
        }
        val unsupportedVersion = runCatching {
            store.write(
                StoredExportDestination(
                    version = 99,
                    treeUri = "content://provider/tree/a",
                    folderName = "A",
                ),
            )
        }.isFailure
        assertTrue(unsupportedVersion)
        assertFalse(file().exists())
    }

    private fun file(): File = File(temporaryFolder.root, "datastore/export_destination.json")

    private fun store(): ExportDestinationStore = ExportDestinationStore(
        file = file(),
        ioDispatcher = UnconfinedTestDispatcher(),
    )
}
