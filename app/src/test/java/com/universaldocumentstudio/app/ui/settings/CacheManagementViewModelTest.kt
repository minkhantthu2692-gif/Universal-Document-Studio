package com.universaldocumentstudio.app.ui.settings

import com.universaldocumentstudio.app.domain.cache.CacheCategory
import com.universaldocumentstudio.app.domain.cache.CacheCategoryUsage
import com.universaldocumentstudio.app.domain.cache.CacheClearCompleted
import com.universaldocumentstudio.app.domain.cache.CacheClearResult
import com.universaldocumentstudio.app.domain.cache.CacheFailureReason
import com.universaldocumentstudio.app.domain.cache.CacheManager
import com.universaldocumentstudio.app.domain.cache.CacheUsage
import com.universaldocumentstudio.app.domain.cache.CacheUsageResult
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
class CacheManagementViewModelTest {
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
    fun `init loads cache categories and totals`() = runTest {
        val manager = FakeCacheManager()

        val state = CacheManagementViewModel(manager).state.value

        assertEquals(1, manager.measureCalls)
        assertFalse(state.isLoading)
        assertFalse(state.usageFailed)
        assertEquals(3072L, state.usage?.totalBytes)
        assertEquals(2, state.categories.size)
        assertTrue(state.canModifySelection)
        assertFalse(state.canClear)
    }

    @Test
    fun `usage failure can be retried`() = runTest {
        val manager = FakeCacheManager(
            measureHandler = { CacheUsageResult.Failure(CacheFailureReason.UNAVAILABLE) },
        )
        val viewModel = CacheManagementViewModel(manager)

        assertTrue(viewModel.state.value.usageFailed)
        assertNull(viewModel.state.value.usage)
        assertFalse(viewModel.state.value.isLoading)

        manager.measureHandler = { CacheUsageResult.Success(usage()) }
        viewModel.refreshUsage()

        assertEquals(2, manager.measureCalls)
        assertFalse(viewModel.state.value.usageFailed)
        assertEquals(3072L, viewModel.state.value.usage?.totalBytes)
    }

    @Test
    fun `only non-empty categories can be selected and cleared`() = runTest {
        val manager = FakeCacheManager(
            usageResult = CacheUsageResult.Success(
                usage(ocrBytes = 1024L, otherBytes = 0L, otherFiles = 0),
            ),
        )
        val viewModel = CacheManagementViewModel(manager)

        viewModel.onToggleCategory(CacheCategory.OTHER_TEMPORARY_FILES, true)
        assertTrue(viewModel.state.value.selectedCategories.isEmpty())

        viewModel.onToggleCategory(CacheCategory.OCR_WORKING_FILES, true)

        assertEquals(
            setOf(CacheCategory.OCR_WORKING_FILES),
            viewModel.state.value.selectedCategories,
        )
        assertTrue(viewModel.state.value.canClear)
        assertEquals(1024L, viewModel.state.value.selectedBytes)

        viewModel.onToggleCategory(CacheCategory.OCR_WORKING_FILES, false)
        assertTrue(viewModel.state.value.selectedCategories.isEmpty())
        assertFalse(viewModel.state.value.canClear)
    }

    @Test
    fun `clear request requires selection and opens confirmation`() = runTest {
        val viewModel = CacheManagementViewModel(FakeCacheManager())

        viewModel.requestClearSelected()
        assertFalse(viewModel.state.value.showClearConfirmation)

        viewModel.onToggleCategory(CacheCategory.OCR_WORKING_FILES, true)
        viewModel.requestClearSelected()
        assertTrue(viewModel.state.value.showClearConfirmation)

        viewModel.dismissClearConfirmation()
        assertFalse(viewModel.state.value.showClearConfirmation)
    }

    @Test
    fun `confirming clears only selected categories and refreshes usage`() = runTest {
        val manager = FakeCacheManager()
        manager.clearHandler = { selected ->
            manager.usageResult = CacheUsageResult.Success(
                usage(ocrBytes = 0L, ocrFiles = 0, otherBytes = 2048L, otherFiles = 1),
            )
            CacheClearResult.Completed(
                CacheClearCompleted(
                    clearedCategories = selected,
                    failedCategories = emptySet(),
                    freedBytes = 1024L,
                ),
            )
        }
        val viewModel = CacheManagementViewModel(manager)
        viewModel.onToggleCategory(CacheCategory.OCR_WORKING_FILES, true)
        viewModel.requestClearSelected()

        viewModel.confirmClearSelected()

        assertEquals(1, manager.clearCalls)
        assertEquals(setOf(CacheCategory.OCR_WORKING_FILES), manager.lastCleared)
        assertEquals(2, manager.measureCalls)
        val state = viewModel.state.value
        assertFalse(state.isClearing)
        assertFalse(state.showClearConfirmation)
        assertTrue(state.selectedCategories.isEmpty())
        assertNull(state.message)
        assertEquals(CacheClearedNotice(1024L), state.clearedNotice)
        assertEquals(2048L, state.usage?.totalBytes)
    }

    @Test
    fun `partial clear keeps failed categories selected and reports partial failure`() = runTest {
        val manager = FakeCacheManager()
        manager.clearHandler = { selected ->
            manager.usageResult = CacheUsageResult.Success(
                usage(ocrBytes = 0L, ocrFiles = 0, otherBytes = 2048L, otherFiles = 1),
            )
            CacheClearResult.Completed(
                CacheClearCompleted(
                    clearedCategories = setOf(CacheCategory.OCR_WORKING_FILES),
                    failedCategories = setOf(CacheCategory.OTHER_TEMPORARY_FILES),
                    freedBytes = 1024L,
                ),
            )
        }
        val viewModel = CacheManagementViewModel(manager)
        viewModel.onToggleCategory(CacheCategory.OCR_WORKING_FILES, true)
        viewModel.onToggleCategory(CacheCategory.OTHER_TEMPORARY_FILES, true)

        viewModel.confirmClearSelected()

        val state = viewModel.state.value
        assertEquals(setOf(CacheCategory.OTHER_TEMPORARY_FILES), state.selectedCategories)
        assertEquals(CacheManagementMessage.CLEAR_PARTIAL, state.message)
        assertNull(state.clearedNotice)
        assertEquals(2048L, state.usage?.totalBytes)
        assertTrue(state.canClear)
    }

    @Test
    fun `failed clear keeps selection and reports failure`() = runTest {
        val manager = FakeCacheManager()
        manager.clearHandler = { selected ->
            CacheClearResult.Completed(
                CacheClearCompleted(
                    clearedCategories = emptySet(),
                    failedCategories = selected,
                    freedBytes = 0L,
                ),
            )
        }
        val viewModel = CacheManagementViewModel(manager)
        viewModel.onToggleCategory(CacheCategory.OCR_WORKING_FILES, true)

        viewModel.confirmClearSelected()

        val state = viewModel.state.value
        assertEquals(setOf(CacheCategory.OCR_WORKING_FILES), state.selectedCategories)
        assertEquals(CacheManagementMessage.CLEAR_FAILED, state.message)
        assertNull(state.clearedNotice)
        assertFalse(state.isClearing)
    }

    @Test
    fun `manager failure or exception reports clear failure`() = runTest {
        val manager = FakeCacheManager()
        manager.clearHandler = { CacheClearResult.Failure(CacheFailureReason.UNAVAILABLE) }
        val viewModel = CacheManagementViewModel(manager)
        viewModel.onToggleCategory(CacheCategory.OCR_WORKING_FILES, true)

        viewModel.confirmClearSelected()
        assertEquals(CacheManagementMessage.CLEAR_FAILED, viewModel.state.value.message)
        assertEquals(
            setOf(CacheCategory.OCR_WORKING_FILES),
            viewModel.state.value.selectedCategories,
        )

        viewModel.dismissMessage()
        assertNull(viewModel.state.value.message)

        manager.clearHandler = { error("unexpected") }
        viewModel.confirmClearSelected()

        assertEquals(CacheManagementMessage.CLEAR_FAILED, viewModel.state.value.message)
        assertFalse(viewModel.state.value.isClearing)
    }

    @Test
    fun `refresh removes categories that no longer contain cache`() = runTest {
        val manager = FakeCacheManager()
        val viewModel = CacheManagementViewModel(manager)
        viewModel.onToggleCategory(CacheCategory.OCR_WORKING_FILES, true)
        viewModel.onToggleCategory(CacheCategory.OTHER_TEMPORARY_FILES, true)

        manager.usageResult = CacheUsageResult.Success(
            usage(ocrBytes = 0L, ocrFiles = 0, otherBytes = 2048L, otherFiles = 1),
        )
        viewModel.refreshUsage()

        assertEquals(
            setOf(CacheCategory.OTHER_TEMPORARY_FILES),
            viewModel.state.value.selectedCategories,
        )
    }

    @Test
    fun `empty cache has no selection or clear action`() = runTest {
        val manager = FakeCacheManager(
            usageResult = CacheUsageResult.Success(
                usage(ocrBytes = 0L, ocrFiles = 0, otherBytes = 0L, otherFiles = 0),
            ),
        )
        val viewModel = CacheManagementViewModel(manager)

        viewModel.onToggleCategory(CacheCategory.OCR_WORKING_FILES, true)
        viewModel.requestClearSelected()

        assertTrue(viewModel.state.value.selectedCategories.isEmpty())
        assertFalse(viewModel.state.value.canClear)
        assertFalse(viewModel.state.value.showClearConfirmation)
    }

    @Test
    fun `dismissing notices clears them`() = runTest {
        val manager = FakeCacheManager()
        manager.clearHandler = { selected ->
            manager.usageResult = CacheUsageResult.Success(
                usage(ocrBytes = 0L, ocrFiles = 0, otherBytes = 2048L, otherFiles = 1),
            )
            CacheClearResult.Completed(
                CacheClearCompleted(selected, emptySet(), 1024L),
            )
        }
        val viewModel = CacheManagementViewModel(manager)
        viewModel.onToggleCategory(CacheCategory.OCR_WORKING_FILES, true)
        viewModel.confirmClearSelected()
        assertEquals(CacheClearedNotice(1024L), viewModel.state.value.clearedNotice)

        viewModel.dismissClearedNotice()

        assertNull(viewModel.state.value.clearedNotice)
    }

    private fun usage(
        ocrBytes: Long = 1024L,
        ocrFiles: Int = 1,
        otherBytes: Long = 2048L,
        otherFiles: Int = 2,
    ): CacheUsage = CacheUsage(
        listOf(
            CacheCategoryUsage(CacheCategory.OCR_WORKING_FILES, ocrBytes, ocrFiles),
            CacheCategoryUsage(CacheCategory.OTHER_TEMPORARY_FILES, otherBytes, otherFiles),
        ),
    )

    private class FakeCacheManager(
        var usageResult: CacheUsageResult = CacheUsageResult.Success(
            CacheUsage(
                listOf(
                    CacheCategoryUsage(CacheCategory.OCR_WORKING_FILES, 1024L, 1),
                    CacheCategoryUsage(CacheCategory.OTHER_TEMPORARY_FILES, 2048L, 2),
                ),
            ),
        ),
        var measureHandler: (() -> CacheUsageResult)? = null,
    ) : CacheManager {
        var measureCalls = 0
        var clearCalls = 0
        var lastCleared: Set<CacheCategory>? = null
        var clearHandler: ((Set<CacheCategory>) -> CacheClearResult)? = null

        override suspend fun measure(): CacheUsageResult {
            measureCalls++
            return measureHandler?.invoke() ?: usageResult
        }

        override suspend fun clear(categories: Set<CacheCategory>): CacheClearResult {
            clearCalls++
            lastCleared = categories
            return clearHandler?.invoke(categories)
                ?: CacheClearResult.Completed(
                    CacheClearCompleted(categories, emptySet(), 0L),
                )
        }
    }
}
