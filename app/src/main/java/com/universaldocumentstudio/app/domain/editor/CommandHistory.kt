package com.universaldocumentstudio.app.domain.editor

/**
 * One reversible editor command holding the immutable state before and after it.
 *
 * [coalesceKey] marks commands that may merge with an immediately following command (for example
 * consecutive keystrokes for one text field). [timestampMillis] lets [CommandHistory] keep a pause
 * as a separate undo step. Commands never hold Android or Compose state.
 */
data class EditorCommand<State>(
    val before: State,
    val after: State,
    val coalesceKey: String? = null,
    val timestampMillis: Long = 0L,
)

/**
 * Bounded, Compose-free command-based undo/redo history shared by all editor primitives.
 *
 * Recording a changed state pushes one [EditorCommand], clears the redo stack and drops the oldest
 * command above [limit]. Consecutive commands with the same non-null coalesce key merge when they
 * are not separated by undo/redo and fall within [coalesceWindowMillis]. Undo and redo restore the
 * exact command snapshots; a command recorded after undo or redo never merges with older commands.
 * Snapshots are in memory only; autosave persistence is provided by [EditorAutosaveSession].
 */
class CommandHistory<State>(
    initial: State,
    private val limit: Int = 100,
    private val coalesceWindowMillis: Long = DEFAULT_COALESCE_WINDOW_MILLIS,
) {
    init {
        require(limit > 0) { "history limit must be positive" }
        require(coalesceWindowMillis >= 0L) { "coalesce window must not be negative" }
    }

    private val undoStack = ArrayDeque<EditorCommand<State>>()
    private val redoStack = ArrayDeque<EditorCommand<State>>()
    private var mergeSuppressed = false

    var current: State = initial
        private set

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val undoDepth: Int get() = undoStack.size
    val redoDepth: Int get() = redoStack.size

    /**
     * Records [next] when it differs from [current]. A non-null [coalesceKey] merges the command
     * into the previous command when the key matches, no undo/redo happened since, and
     * [timestampMillis] is inside the coalesce window.
     */
    fun record(
        next: State,
        coalesceKey: String? = null,
        timestampMillis: Long = 0L,
    ): State {
        if (next == current) return current
        val last = undoStack.lastOrNull()
        val canMerge = coalesceKey != null &&
            last != null &&
            !mergeSuppressed &&
            last.coalesceKey == coalesceKey &&
            timestampMillis >= last.timestampMillis &&
            timestampMillis - last.timestampMillis <= coalesceWindowMillis
        if (canMerge) {
            val merged = last!!.copy(after = next, timestampMillis = timestampMillis)
            undoStack.removeLast()
            undoStack.addLast(merged)
        } else {
            undoStack.addLast(
                EditorCommand(
                    before = current,
                    after = next,
                    coalesceKey = coalesceKey,
                    timestampMillis = timestampMillis,
                ),
            )
            while (undoStack.size > limit) undoStack.removeFirst()
        }
        redoStack.clear()
        mergeSuppressed = false
        current = next
        return current
    }

    fun undo(): State? {
        val command = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(command)
        mergeSuppressed = true
        current = command.before
        return current
    }

    fun redo(): State? {
        val command = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(command)
        mergeSuppressed = true
        current = command.after
        return current
    }

    fun reset(state: State): State {
        undoStack.clear()
        redoStack.clear()
        mergeSuppressed = false
        current = state
        return current
    }

    companion object {
        const val DEFAULT_COALESCE_WINDOW_MILLIS: Long = 750L
    }
}
