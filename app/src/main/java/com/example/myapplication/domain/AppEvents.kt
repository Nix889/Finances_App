package com.example.myapplication.domain

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/** A reversible action the UI can offer through a snackbar ("Saved · Undo"). */
data class UndoEvent(val message: String, val undo: (() -> Unit)? = null)

/** The app-wide snackbar bus; `MainApp` collects [events] once and shows one snackbar at a time. */
class AppEvents {
    private val _events = MutableSharedFlow<UndoEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UndoEvent> = _events.asSharedFlow()

    /** Shows a plain message (no Undo). */
    fun post(message: String) {
        _events.tryEmit(UndoEvent(message))
    }

    fun post(event: UndoEvent) {
        _events.tryEmit(event)
    }
}

/**
 * Scope for work that must outlive any screen: saving then leaving the screen, and the Undo actions
 * the app-wide snackbar runs later. ViewModels are scoped to a navigation destination and are
 * cleared when it closes, so writes and Undo never run on `viewModelScope`.
 */
class AppScope(val scope: CoroutineScope) {
    fun launch(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(block = block)
}
