package com.vynex.core.history

/** Bounded undo/redo stack over immutable snapshots. */
class EditHistory<T>(private val limit: Int = 100) {
    private val undo = ArrayDeque<T>()
    private val redo = ArrayDeque<T>()

    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()

    /** Records [previous] as the state to return to; clears the redo branch. */
    fun push(previous: T) {
        undo.addLast(previous)
        if (undo.size > limit) undo.removeFirst()
        redo.clear()
    }

    fun undo(current: T): T? {
        val prev = undo.removeLastOrNull() ?: return null
        redo.addLast(current)
        return prev
    }

    fun redo(current: T): T? {
        val next = redo.removeLastOrNull() ?: return null
        undo.addLast(current)
        return next
    }

    fun clear() { undo.clear(); redo.clear() }
}
