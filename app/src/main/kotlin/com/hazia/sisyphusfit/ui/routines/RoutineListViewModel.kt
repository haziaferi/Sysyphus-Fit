package com.hazia.sisyphusfit.ui.routines

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hazia.sisyphusfit.data.RoutineStore
import com.hazia.sisyphusfit.data.SessionStore
import com.hazia.sisyphusfit.data.StartResult
import com.hazia.sisyphusfit.data.archivedRoutines
import com.hazia.sisyphusfit.data.routineOrder
import com.hazia.sisyphusfit.ui.container
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** An archive that Undo can still take back (SPEC:R129). */
private data class PendingUndo(val id: String, val title: String)

/**
 * More's routines (SPEC:R130). [state] is null until the list is first read. An archive from the editor comes here, as
 * Undo belongs to the list (SPEC:R129). [started] holds a session started from a row until the screen has acted on it.
 */
class RoutineListViewModel(private val routines: RoutineStore, private val sessions: SessionStore) : ViewModel() {
    private val pending = MutableStateFlow<PendingUndo?>(null)

    // One write at a time, in the order asked: an Undo tapped at once must not land before its archive.
    private val writes = Mutex()
    private fun write(block: suspend () -> Unit) {
        viewModelScope.launch { writes.withLock { block() } }
    }

    val state: StateFlow<RoutineListUi?> = combine(routines.listed(), pending) { listed, undo ->
        RoutineListUi(routineOrder(listed), archivedRoutines(listed), undo?.let { "Archived ${it.title}" })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _started = MutableStateFlow<StartResult?>(null)
    val started: StateFlow<StartResult?> = _started

    fun archive(id: String, title: String) {
        pending.value = PendingUndo(id, title)
        write { routines.archive(id) }
    }

    fun undo() {
        val undo = pending.value ?: return
        pending.value = null
        write { routines.unarchive(undo.id) }
    }

    /** The time ran out, or the list was left: the archive stays (SPEC:R129). */
    fun undoGone() {
        pending.value = null
    }

    /** Bringing back the routine whose Undo shows leaves nothing to undo (SPEC:R129). */
    fun bringBack(id: String) {
        if (pending.value?.id == id) pending.value = null
        write { routines.unarchive(id) }
    }

    /**
     * SPEC:R87: a session from the routine [id]. Written in the ViewModel's scope, so leaving More at once does not cancel
     * it; an open session is resumed instead, or asks for its end time (R96), as [StartResult] says.
     */
    fun start(id: String) {
        write { _started.value = sessions.start(routineId = id) }
    }

    fun startShown() {
        _started.value = null
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { RoutineListViewModel(container.routines, container.sessions) }
        }
    }
}
