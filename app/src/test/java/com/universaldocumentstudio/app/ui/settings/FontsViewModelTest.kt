package com.universaldocumentstudio.app.ui.settings

import com.universaldocumentstudio.app.domain.fonts.BuiltInPlatformFonts
import com.universaldocumentstudio.app.domain.fonts.FontCatalog
import com.universaldocumentstudio.app.domain.fonts.FontCatalogResult
import com.universaldocumentstudio.app.domain.fonts.FontCatalogSnapshot
import com.universaldocumentstudio.app.domain.fonts.FontCoverage
import com.universaldocumentstudio.app.domain.fonts.FontDescriptor
import com.universaldocumentstudio.app.domain.fonts.FontEmbeddingPermission
import com.universaldocumentstudio.app.domain.fonts.FontFormat
import com.universaldocumentstudio.app.domain.fonts.FontImportFailureReason
import com.universaldocumentstudio.app.domain.fonts.FontImportResult
import com.universaldocumentstudio.app.domain.fonts.FontLicense
import com.universaldocumentstudio.app.domain.fonts.FontRemoveFailureReason
import com.universaldocumentstudio.app.domain.fonts.FontRemoveResult
import com.universaldocumentstudio.app.domain.fonts.FontSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FontsViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `init loads snapshot and selects first platform built-in`() = runTest {
        val imported = importedFont()
        val catalog = FakeFontCatalog(snapshot(imported = listOf(imported), skipped = 2))
        val state = FontsViewModel(catalog).state.value

        assertEquals(1, catalog.listCalls)
        assertFalse(state.isLoading)
        assertFalse(state.loadFailed)
        assertEquals(BuiltInPlatformFonts.all.size + 2, state.fonts.size)
        assertEquals(BuiltInPlatformFonts.all, state.builtInFonts)
        assertEquals(listOf(imported), state.importedFonts)
        assertEquals(1, state.systemFonts.size)
        assertEquals(BuiltInPlatformFonts.SANS_SERIF_ID, state.selectedFontId)
        assertEquals(BuiltInPlatformFonts.SANS_SERIF_ID, state.selectedFont?.id)
        assertEquals(2, state.skippedImportedFiles)
        assertTrue(state.systemFontsAvailable)
        assertTrue(state.canImport)
        assertTrue(state.canSelect)
    }

    @Test
    fun `load failure can be retried and propagates system availability`() = runTest {
        val catalog = FakeFontCatalog(snapshot())
        catalog.listHandler = { FontCatalogResult.Failure() }
        val viewModel = FontsViewModel(catalog)

        assertTrue(viewModel.state.value.loadFailed)
        assertFalse(viewModel.state.value.isLoading)
        assertTrue(viewModel.state.value.fonts.isEmpty())
        assertNull(viewModel.state.value.selectedFont)
        assertFalse(viewModel.state.value.canImport)
        assertFalse(viewModel.state.value.canSelect)

        catalog.listHandler = {
            FontCatalogResult.Success(snapshot(systemAvailable = false))
        }
        viewModel.refresh()

        assertEquals(2, catalog.listCalls)
        assertFalse(viewModel.state.value.loadFailed)
        assertFalse(viewModel.state.value.systemFontsAvailable)
        assertTrue(viewModel.state.value.fonts.isNotEmpty())
        assertEquals(BuiltInPlatformFonts.SANS_SERIF_ID, viewModel.state.value.selectedFontId)
    }

    @Test
    fun `selection ignores unknown ids and clears transient feedback`() = runTest {
        val imported = importedFont()
        val catalog = FakeFontCatalog(snapshot(imported = listOf(imported), skipped = 1))
        val viewModel = FontsViewModel(catalog)
        viewModel.dismissNotice()

        viewModel.selectFont(imported.id)
        assertEquals(imported.id, viewModel.state.value.selectedFontId)
        assertEquals(imported, viewModel.state.value.selectedFont)

        viewModel.selectFont("missing-font")
        assertEquals(imported.id, viewModel.state.value.selectedFontId)
    }

    @Test
    fun `importing selects the new font and reports fresh and duplicate outcomes`() = runTest {
        val imported = importedFont()
        var currentSnapshot = snapshot()
        val catalog = FakeFontCatalog(currentSnapshot)
        catalog.listHandler = { FontCatalogResult.Success(currentSnapshot) }
        catalog.importHandler = { uri ->
            assertEquals("content://fonts/test", uri)
            currentSnapshot = snapshot(imported = listOf(imported))
            FontImportResult.Success(imported, alreadyImported = false)
        }
        val viewModel = FontsViewModel(catalog)

        viewModel.onFontPicked("content://fonts/test")

        assertEquals(listOf("content://fonts/test"), catalog.importedUris)
        assertEquals(2, catalog.listCalls)
        assertEquals(imported.id, viewModel.state.value.selectedFontId)
        assertEquals(FontsNotice.Imported(imported.displayName), viewModel.state.value.notice)
        assertFalse(viewModel.state.value.isImporting)
        assertNull(viewModel.state.value.message)
        assertTrue(viewModel.state.value.fonts.contains(imported))

        catalog.importHandler = { FontImportResult.Success(imported, alreadyImported = true) }
        viewModel.dismissNotice()
        viewModel.onFontPicked("content://fonts/duplicate")

        assertEquals(
            FontsNotice.AlreadyImported(imported.displayName),
            viewModel.state.value.notice,
        )
        assertEquals(3, catalog.listCalls)
        assertFalse(viewModel.state.value.isImporting)
    }

    @Test
    fun `cancelled picker does nothing and import failures map to messages`() = runTest {
        val catalog = FakeFontCatalog(snapshot())
        val viewModel = FontsViewModel(catalog)

        viewModel.onFontPicked(null)
        assertTrue(catalog.importedUris.isEmpty())
        assertEquals(1, catalog.listCalls)

        val mappings = mapOf(
            FontImportFailureReason.EMPTY_FILE to FontsMessage.IMPORT_EMPTY,
            FontImportFailureReason.TOO_LARGE to FontsMessage.IMPORT_TOO_LARGE,
            FontImportFailureReason.UNSUPPORTED_FORMAT to FontsMessage.IMPORT_UNSUPPORTED_FORMAT,
            FontImportFailureReason.INVALID_FONT to FontsMessage.IMPORT_INVALID_FONT,
            FontImportFailureReason.LIMIT_REACHED to FontsMessage.IMPORT_LIMIT,
            FontImportFailureReason.UNREADABLE to FontsMessage.IMPORT_UNREADABLE,
            FontImportFailureReason.STORAGE_ERROR to FontsMessage.IMPORT_STORAGE,
        )
        mappings.forEach { (reason, expected) ->
            catalog.importHandler = { FontImportResult.Failure(reason) }
            viewModel.onFontPicked("content://fonts/fail")
            assertEquals(expected, viewModel.state.value.message)
            assertFalse(viewModel.state.value.isImporting)
            assertTrue(viewModel.state.value.notice == null)
            assertEquals(1, catalog.listCalls)
        }
    }

    @Test
    fun `unexpected import exception becomes a storage error`() = runTest {
        val catalog = FakeFontCatalog(snapshot())
        catalog.importHandler = { throw IllegalStateException("boom") }
        val viewModel = FontsViewModel(catalog)

        viewModel.onFontPicked("content://fonts/fail")

        assertEquals(FontsMessage.IMPORT_STORAGE, viewModel.state.value.message)
        assertFalse(viewModel.state.value.isImporting)
    }

    @Test
    fun `import is disabled at the imported-font limit`() = runTest {
        val imported = (0 until 32).map { index ->
            importedFont(
                idSuffix = index.toString(16).padStart(64, '0'),
                displayName = "Imported $index",
            )
        }
        val catalog = FakeFontCatalog(snapshot(imported = imported))
        val viewModel = FontsViewModel(catalog)

        assertTrue(viewModel.state.value.importLimitReached)
        assertFalse(viewModel.state.value.canImport)

        viewModel.onFontPicked("content://fonts/one-too-many")

        assertTrue(catalog.importedUris.isEmpty())
        assertEquals(1, catalog.listCalls)
    }

    @Test
    fun `removing selected imported font reloads and falls back to first built-in`() = runTest {
        val imported = importedFont()
        var currentSnapshot = snapshot(imported = listOf(imported))
        val catalog = FakeFontCatalog(currentSnapshot)
        catalog.listHandler = { FontCatalogResult.Success(currentSnapshot) }
        catalog.removeHandler = { fontId ->
            assertEquals(imported.id, fontId)
            currentSnapshot = snapshot()
            FontRemoveResult.Success
        }
        val viewModel = FontsViewModel(catalog)
        viewModel.selectFont(imported.id)

        viewModel.requestRemove(imported.id)
        assertEquals(imported, viewModel.state.value.pendingRemoval)
        assertTrue(viewModel.state.value.canDismissRemoval)

        viewModel.confirmRemove()

        assertEquals(listOf(imported.id), catalog.removedIds)
        assertEquals(2, catalog.listCalls)
        assertNull(viewModel.state.value.pendingRemoval)
        assertFalse(viewModel.state.value.isRemoving)
        assertFalse(viewModel.state.value.fonts.contains(imported))
        assertEquals(BuiltInPlatformFonts.SANS_SERIF_ID, viewModel.state.value.selectedFontId)
        assertEquals(FontsNotice.Removed(imported.displayName), viewModel.state.value.notice)
    }

    @Test
    fun `only imported fonts can request removal and confirmation can be cancelled`() = runTest {
        val imported = importedFont()
        val catalog = FakeFontCatalog(snapshot(imported = listOf(imported)))
        val viewModel = FontsViewModel(catalog)

        viewModel.requestRemove(BuiltInPlatformFonts.SANS_SERIF_ID)
        assertNull(viewModel.state.value.pendingRemoval)

        viewModel.requestRemove(imported.id)
        assertTrue(viewModel.state.value.pendingRemoval != null)
        viewModel.dismissRemoveConfirmation()
        assertNull(viewModel.state.value.pendingRemoval)
        assertTrue(catalog.removedIds.isEmpty())

        viewModel.confirmRemove()
        assertTrue(catalog.removedIds.isEmpty())
        assertEquals(1, catalog.listCalls)
    }

    @Test
    fun `removal failures map to messages and keep current catalog`() = runTest {
        val imported = importedFont()
        val catalog = FakeFontCatalog(snapshot(imported = listOf(imported)))
        val viewModel = FontsViewModel(catalog)

        catalog.removeHandler = {
            FontRemoveResult.Failure(FontRemoveFailureReason.NOT_REMOVABLE)
        }
        viewModel.requestRemove(imported.id)
        viewModel.confirmRemove()
        assertEquals(FontsMessage.REMOVE_NOT_REMOVABLE, viewModel.state.value.message)
        assertFalse(viewModel.state.value.isRemoving)
        assertNull(viewModel.state.value.pendingRemoval)
        assertTrue(viewModel.state.value.fonts.contains(imported))

        catalog.removeHandler = {
            FontRemoveResult.Failure(FontRemoveFailureReason.STORAGE_ERROR)
        }
        viewModel.dismissMessage()
        viewModel.requestRemove(imported.id)
        viewModel.confirmRemove()
        assertEquals(FontsMessage.REMOVE_STORAGE, viewModel.state.value.message)
        assertFalse(viewModel.state.value.isRemoving)
        assertTrue(viewModel.state.value.fonts.contains(imported))
        assertEquals(1, catalog.listCalls)
    }

    @Test
    fun `unexpected removal exception and reload failure are handled as errors`() = runTest {
        val imported = importedFont()
        val catalog = FakeFontCatalog(snapshot(imported = listOf(imported)))
        val viewModel = FontsViewModel(catalog)
        catalog.removeHandler = { throw IllegalStateException("boom") }
        viewModel.requestRemove(imported.id)
        viewModel.confirmRemove()
        assertEquals(FontsMessage.REMOVE_STORAGE, viewModel.state.value.message)
        assertFalse(viewModel.state.value.isRemoving)

        catalog.removeHandler = { FontRemoveResult.Success }
        catalog.listHandler = { FontCatalogResult.Success(snapshot()) }
        viewModel.requestRemove(imported.id)
        viewModel.confirmRemove()

        assertFalse(viewModel.state.value.loadFailed)
        assertFalse(viewModel.state.value.fonts.contains(imported))

        catalog.listHandler = {
            FontCatalogResult.Success(snapshot(imported = listOf(imported)))
        }
        viewModel.refresh()
        assertTrue(viewModel.state.value.fonts.contains(imported))

        catalog.listHandler = { FontCatalogResult.Failure() }
        viewModel.requestRemove(imported.id)
        viewModel.confirmRemove()
        assertTrue(viewModel.state.value.loadFailed)
        assertFalse(viewModel.state.value.isRemoving)
        assertTrue(viewModel.state.value.fonts.isEmpty())
        assertNull(viewModel.state.value.notice)
    }

    @Test
    fun `catalog exceptions during load and feedback dismissal are handled`() = runTest {
        val catalog = FakeFontCatalog(snapshot())
        catalog.listHandler = { throw IllegalStateException("boom") }
        val viewModel = FontsViewModel(catalog)

        assertTrue(viewModel.state.value.loadFailed)

        catalog.listHandler = { FontCatalogResult.Success(snapshot(skipped = 1)) }
        viewModel.refresh()
        assertFalse(viewModel.state.value.loadFailed)
        assertEquals(1, viewModel.state.value.skippedImportedFiles)

        catalog.importHandler = { FontImportResult.Failure(FontImportFailureReason.EMPTY_FILE) }
        viewModel.onFontPicked("content://fonts/empty")
        assertEquals(FontsMessage.IMPORT_EMPTY, viewModel.state.value.message)
        viewModel.dismissMessage()
        assertNull(viewModel.state.value.message)
    }

    private fun importedFont(
        idSuffix: String = "a".repeat(64),
        displayName: String = "Imported Sans Regular",
        coverage: FontCoverage = FontCoverage.SUPPORTED,
        embedding: FontEmbeddingPermission = FontEmbeddingPermission.PERMITTED,
    ): FontDescriptor = FontDescriptor(
        id = "imported:$idSuffix.ttf",
        displayName = displayName,
        familyName = "Imported Sans",
        styleName = "Regular",
        source = FontSource.IMPORTED,
        format = FontFormat.TTF,
        weight = 400,
        italic = false,
        latinCoverage = coverage,
        myanmarCoverage = coverage,
        license = FontLicense("Open Font License"),
        embeddingPermission = embedding,
        canRemove = true,
    )

    private fun snapshot(
        imported: List<FontDescriptor> = emptyList(),
        systemAvailable: Boolean = true,
        skipped: Int = 0,
    ): FontCatalogSnapshot {
        val system = if (systemAvailable) {
            listOf(
                FontDescriptor(
                    id = "system:${"b".repeat(64)}",
                    displayName = "Roboto Regular",
                    familyName = "Roboto",
                    styleName = "Regular",
                    source = FontSource.SYSTEM,
                    format = FontFormat.UNKNOWN,
                    weight = 400,
                    italic = false,
                    embeddingPermission = FontEmbeddingPermission.RESTRICTED,
                ),
            )
        } else {
            emptyList()
        }
        return FontCatalogSnapshot(
            fonts = BuiltInPlatformFonts.all + imported + system,
            systemFontsAvailable = systemAvailable,
            skippedImportedFiles = skipped,
        )
    }

    private class FakeFontCatalog(
        initialState: FontCatalogSnapshot,
    ) : FontCatalog {
        var listCalls = 0
        var importedUris = mutableListOf<String>()
        var removedIds = mutableListOf<String>()
        var listHandler: (() -> FontCatalogResult)? = {
            FontCatalogResult.Success(initialState)
        }
        var importHandler: ((String) -> FontImportResult)? = {
            FontImportResult.Failure(FontImportFailureReason.UNREADABLE)
        }
        var removeHandler: ((String) -> FontRemoveResult)? = {
            FontRemoveResult.Failure(FontRemoveFailureReason.STORAGE_ERROR)
        }

        override suspend fun list(): FontCatalogResult {
            listCalls += 1
            return listHandler?.invoke() ?: FontCatalogResult.Failure()
        }

        override suspend fun importFont(uri: String): FontImportResult {
            importedUris += uri
            return importHandler?.invoke(uri)
                ?: FontImportResult.Failure(FontImportFailureReason.UNREADABLE)
        }

        override suspend fun removeFont(fontId: String): FontRemoveResult {
            removedIds += fontId
            return removeHandler?.invoke(fontId)
                ?: FontRemoveResult.Failure(FontRemoveFailureReason.STORAGE_ERROR)
        }
    }
}
