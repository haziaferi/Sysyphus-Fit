package com.hazia.sisyphusfit.ui.exercises

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hazia.sisyphusfit.data.ExerciseStore
import com.hazia.sisyphusfit.data.moreGroups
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
private data class PendingUndo(val id: String, val name: String)

/**
 * More's exercise list (SPEC:R99). [state] is null until the list is first read, so "Nothing here." never flashes before
 * the exercises. An archive from the editor comes here, as Undo belongs to the list (SPEC:R129).
 */
class ExerciseListViewModel(private val exercises: ExerciseStore) : ViewModel() {
    private val pending = MutableStateFlow<PendingUndo?>(null)

    // One write at a time, in the order asked: an Undo tapped at once must not land before its archive.
    private val writes = Mutex()
    private fun write(block: suspend () -> Unit) {
        viewModelScope.launch { writes.withLock { block() } }
    }

    val state: StateFlow<ExerciseListUi?> = combine(exercises.listed(), pending) { listed, undo ->
        ExerciseListUi(moreGroups(listed), undo?.let { "Archived ${it.name}" })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun archive(id: String, name: String) {
        pending.value = PendingUndo(id, name)
        write { exercises.archive(id) }
    }

    /** Restores the exercise as it was: only the archived flag changed. */
    fun undo() {
        val undo = pending.value ?: return
        pending.value = null
        write { exercises.unarchive(undo.id) }
    }

    /** The time ran out, or the list was left: the archive stays (SPEC:R129). */
    fun undoGone() {
        pending.value = null
    }

    fun bringBack(id: String) {
        write { exercises.unarchive(id) }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { ExerciseListViewModel(container.exercises) }
        }
    }
}
