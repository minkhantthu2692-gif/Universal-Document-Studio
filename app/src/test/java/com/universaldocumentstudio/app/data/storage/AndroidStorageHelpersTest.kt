package com.universaldocumentstudio.app.data.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AndroidStorageHelpersTest {

    @Test
    fun `tree document id produces only the folder display name`() {
        assertEquals("Documents", deriveFolderNameFromTreeDocumentId("primary:Documents"))
        assertEquals("Reports", deriveFolderNameFromTreeDocumentId("primary:Documents/Reports"))
        assertEquals(
            "Download",
            deriveFolderNameFromTreeDocumentId("raw:/storage/emulated/0/Download"),
        )
        assertEquals("Backups", deriveFolderNameFromTreeDocumentId("content:Backups"))
        assertNull(deriveFolderNameFromTreeDocumentId("primary:"))
        assertNull(deriveFolderNameFromTreeDocumentId("   "))
        assertNull(deriveFolderNameFromTreeDocumentId(null))
    }

    @Test
    fun `tree document id folder name drops control characters and is bounded`() {
        assertEquals("BadName", deriveFolderNameFromTreeDocumentId("primary:Bad\u0000Name"))
        assertEquals(80, deriveFolderNameFromTreeDocumentId("primary:${"x".repeat(100)}")?.length)
    }

    @Test
    fun `export file name strips directories and control characters`() {
        assertEquals("backup.udsbackup", sanitizeExportFileName("backup.udsbackup"))
        assertEquals("backup.bin", sanitizeExportFileName("../folder/backup.bin"))
        assertEquals("backup.bin", sanitizeExportFileName("..\\folder\\backup.bin"))
        assertEquals("backup.bin", sanitizeExportFileName("back\u0000up.bin"))
        assertEquals("export.bin", sanitizeExportFileName(""))
        assertEquals("export.bin", sanitizeExportFileName("..."))
        assertEquals(160, sanitizeExportFileName("a".repeat(300)).length)
    }
}
