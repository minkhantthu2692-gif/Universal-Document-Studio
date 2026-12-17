package com.universaldocumentstudio.app.domain.editor

import com.universaldocumentstudio.app.domain.ir.DocumentIr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class EditorSaveStatus {
    IDLE,
    PENDING,
    SAVING,
    SAVED,
    FAILED,
}

/**
 * Immutable state of one autosaved editor session.
 *
 * [isDirty] is true when the current state differs from the last saved state (or from the initial
 * state before any save). [isLoading] covers recovery from a stored draft; [loadFailed] reports a
 * typed persistence or decode failure that keeps the initial state without discarding the draft.
 * [saveStatus] is separate so a save failure never hides edits already applied in memory.
 */
data class EditorSessionState<State>(
    val state: State,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isDirty: Boolean = false,
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val loadFailure: EditorDraftPersistenceReason? = null,
    val saveStatus: EditorSaveStatus = EditorSaveStatus.IDLE,
    val savedRevision: Long? = null,
    val savedAtEpochMillis: Long? = null,
)

/**
 * Compose-free editor session combining shared command history with debounced, transactional
 * autosave and process-death recovery.
 *
 * Recovery loads a stored [EditorDraft] through [repository], decodes it with [decode] and resets
 * the command history to the recovered state. A missing draft keeps [initialState]. Corrupt,
 * oversized, unsupported or unreadable drafts set [EditorSessionState.loadFailed] with a typed
 * [EditorSessionState.loadFailure] and are never deleted or overwritten silently.
 *
 * Edits record one command (optionally coalesced by key and timestamp) and schedule one save after
 * [saveDelayMillis]. A newer edit cancels the pending save and supersedes it. Saves serialize on
 * one mutex, write a draft with an increasing revision, and only mark the session saved when the
 * saved snapshot is still the current state, so stale completions cannot overwrite newer state.
 * A failed save keeps the edit in memory, sets [EditorSaveStatus.FAILED] and offers [retrySave] or
 * [flush]. The caller owns [scope]; cancelling it stops debounce/save work.
 */
class EditorAutosaveSession<State>(
    val draftId: String,
    private val initialState: State,
    private val repository: EditorDraftRepository,
    private val scope: CoroutineScope,
    private val encode: (State) -> DocumentIr,
    private val decode: (DocumentIr) -> State,
    private val clock: () -> Long = System::currentTimeMillis,
    historyLimit: Int = 100,
    coalesceWindowMillis: Long = CommandHistory.DEFAULT_COALESCE_WINDOW_MILLIS,
    private val saveDelayMillis: Long = DEFAULT_SAVE_DELAY_MILLIS,
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    init {
        require(saveDelayMillis >= 0L) { "save delay must not be negative" }
    }

    private val history = CommandHistory(initialState, historyLimit, coalesceWindowMillis)
    private var lastSavedState: State = initialState
    private var lastSavedRevision: Long? = null
    private var lastSavedAtEpochMillis: Long? = null
    private var pendingJob: Job? = null
    private var loadJob: Job? = null
    private val saveMutex = Mutex()

    private val _state = MutableStateFlow(
        EditorSessionState(
            state = initialState,
            isLoading = true,
        ),
    )
    val state: StateFlow<EditorSessionState<State>> = _state.asStateFlow()

    init {
        recover()
    }

    /** Loads a stored draft again. Used for initial recovery and after a load failure. */
    fun recover() {
        loadJob?.cancel()
        pendingJob?.cancel()
        pendingJob = null
        loadJob = scope.launch {
            _state.update { it.copy(isLoading = true, loadFailed = false, loadFailure = null) }
            val draft = try {
                repository.load(draftId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: EditorDraftPersistenceException) {
                markLoadFailed(error.reason)
                return@launch
            } catch (error: Exception) {
                markLoadFailed(EditorDraftPersistenceReason.IO)
                return@launch
            }
            if (draft == null) {
                history.reset(initialState)
                lastSavedState = initialState
                lastSavedRevision = null
                lastSavedAtEpochMillis = null
                _state.value = EditorSessionState(
                    state = initialState,
                    isLoading = false,
                    saveStatus = EditorSaveStatus.IDLE,
                )
                return@launch
            }
            val restored = try {
                withContext(workDispatcher) { decode(draft.document) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                markLoadFailed(EditorDraftPersistenceReason.CORRUPT)
                return@launch
            }
            history.reset(restored)
            lastSavedState = restored
            lastSavedRevision = draft.revision
            lastSavedAtEpochMillis = draft.savedAtEpochMillis
            _state.value = EditorSessionState(
                state = restored,
                canUndo = false,
                canRedo = false,
                isDirty = false,
                isLoading = false,
                loadFailed = false,
                loadFailure = null,
                saveStatus = EditorSaveStatus.SAVED,
                savedRevision = draft.revision,
                savedAtEpochMillis = draft.savedAtEpochMillis,
            )
        }
    }

    fun retryRecovery() {
        recover()
    }

    /**
     * Applies [next] as a command and schedules autosave. Returns false when recovery is still in
     * progress or [next] equals the current state.
     */
    fun update(
        next: State,
        coalesceKey: String? = null,
        timestampMillis: Long = clock(),
    ): Boolean {
        if (_state.value.isLoading) return false
        if (next == history.current) return false
        history.record(next, coalesceKey, timestampMillis)
        publish()
        scheduleSave()
        return true
    }

    fun undo(): Boolean {
        if (_state.value.isLoading) return false
        if (history.undo() == null) return false
        publish()
        scheduleSave()
        return true
    }

    fun redo(): Boolean {
        if (_state.value.isLoading) return false
        if (history.redo() == null) return false
        publish()
        scheduleSave()
        return true
    }

    /** Replaces the state without an undo step (for example load-sample or clear). */
    fun reset(next: State): Boolean {
        if (_state.value.isLoading) return false
        val changed = next != history.current
        history.reset(next)
        publish()
        scheduleSave()
        return changed
    }

    /** Retries the pending save immediately after a failure or while a debounce is pending. */
    fun retrySave() {
        if (_state.value.isLoading) return
        val current = history.current
        if (current == lastSavedState) return
        pendingJob?.cancel()
        pendingJob = null
        _state.update { it.copy(isDirty = true, saveStatus = EditorSaveStatus.SAVING) }
        pendingJob = scope.launch { saveSnapshot(current) }
    }

    /** Cancels the debounce and saves the current state before returning. */
    suspend fun flush() {
        if (_state.value.isLoading) return
        pendingJob?.cancel()
        pendingJob = null
        val current = history.current
        if (current == lastSavedState) {
            _state.update {
                if (it.state == current) {
                    it.copy(
                        isDirty = false,
                        saveStatus = if (lastSavedRevision != null) {
                            EditorSaveStatus.SAVED
                        } else {
                            EditorSaveStatus.IDLE
                        },
                        savedRevision = lastSavedRevision,
                        savedAtEpochMillis = lastSavedAtEpochMillis,
                    )
                } else {
                    it
                }
            }
            return
        }
        saveSnapshot(current)
    }

    private fun publish() {
        val current = history.current
        _state.update {
            it.copy(
                state = current,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                isDirty = current != lastSavedState,
            )
        }
    }

    private fun scheduleSave() {
        pendingJob?.cancel()
        pendingJob = null
        val current = history.current
        if (current == lastSavedState) {
            _state.update {
                if (it.state == current) {
                    it.copy(
                        isDirty = false,
                        saveStatus = if (lastSavedRevision != null) {
                            EditorSaveStatus.SAVED
                        } else {
                            EditorSaveStatus.IDLE
                        },
                        savedRevision = lastSavedRevision,
                        savedAtEpochMillis = lastSavedAtEpochMillis,
                    )
                } else {
                    it
                }
            }
            return
        }
        _state.update { it.copy(isDirty = true, saveStatus = EditorSaveStatus.PENDING) }
        val snapshot = current
        pendingJob = scope.launch {
            delay(saveDelayMillis)
            saveSnapshot(snapshot)
        }
    }

    private suspend fun saveSnapshot(snapshot: State) {
        val saved = try {
            saveMutex.withLock {
                if (snapshot == lastSavedState) {
                    return@withLock lastSavedRevision?.let { revision ->
                        SavedMeta(revision, lastSavedAtEpochMillis ?: clock())
                    }
                }
                _state.update { current ->
                    if (current.state == snapshot) {
                        current.copy(saveStatus = EditorSaveStatus.SAVING)
                    } else {
                        current
                    }
                }
                val revision = (lastSavedRevision ?: 0L) + 1L
                val savedAt = clock()
                val document = withContext(workDispatcher) { encode(snapshot) }
                repository.save(
                    EditorDraft(
                        draftId = draftId,
                        revision = revision,
                        savedAtEpochMillis = savedAt,
                        document = document,
                    ),
                )
                lastSavedState = snapshot
                lastSavedRevision = revision
                lastSavedAtEpochMillis = savedAt
                SavedMeta(revision, savedAt)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _state.update { current ->
                if (current.state == snapshot) {
                    current.copy(isDirty = true, saveStatus = EditorSaveStatus.FAILED)
                } else {
                    current
                }
            }
            return
        }
        if (saved == null) return
        if (history.current == snapshot) {
            _state.update {
                it.copy(
                    state = snapshot,
                    canUndo = history.canUndo,
                    canRedo = history.canRedo,
                    isDirty = false,
                    saveStatus = EditorSaveStatus.SAVED,
                    savedRevision = saved.revision,
                    savedAtEpochMillis = saved.savedAt,
                )
            }
        }
    }

    private fun markLoadFailed(reason: EditorDraftPersistenceReason) {
        _state.update {
            it.copy(
                state = history.current,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                isDirty = history.current != lastSavedState,
                isLoading = false,
                loadFailed = true,
                loadFailure = reason,
            )
        }
    }

    private data class SavedMeta(
        val revision: Long,
        val savedAt: Long,
    )

    companion object {
        const val DEFAULT_SAVE_DELAY_MILLIS: Long = 500L
    }
}
