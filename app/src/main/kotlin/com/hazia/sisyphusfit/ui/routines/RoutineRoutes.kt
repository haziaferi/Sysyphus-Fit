package com.hazia.sisyphusfit.ui.routines

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * The routine editor as a screen of the app (SPEC:R132): [onLeave] returns to where it was opened from. An archive goes
 * to [list], which shows its Undo (SPEC:R129). The add sheet's ticks are kept across a turn of the phone.
 */
@Composable
fun RoutineEditorRoute(vm: RoutineEditorViewModel, list: RoutineListViewModel, onLeave: () -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val exit by vm.exit.collectAsStateWithLifecycle()
    val adding by vm.adding.collectAsStateWithLifecycle()
    val choices by vm.choices.collectAsStateWithLifecycle()
    var picked by rememberSaveable(saver = listSaver<MutableState<List<String>>, String>({ it.value }, { mutableStateOf(it) })) {
        mutableStateOf(emptyList())
    }
    LaunchedEffect(exit) {
        when (val e = exit) {
            null -> return@LaunchedEffect
            is RoutineExit.Archived -> list.archive(e.id, e.title)
            is RoutineExit.Saved, RoutineExit.Left -> Unit
        }
        onLeave()
    }
    val shown = ui
    if (shown == null) {
        Box(Modifier.fillMaxSize())
        return
    }
    Box(Modifier.fillMaxSize()) {
        // TalkBack cannot leave the open add sheet for the form behind it.
        RoutineEditorScreen(shown, vm, Modifier.semantics { if (adding) hideFromAccessibility() })
        AddExercisesSheet(
            adding,
            choices,
            picked,
            onToggle = { id -> picked = if (id in picked) picked - id else picked + id },
            onDone = {
                vm.addExercises(picked)
                picked = emptyList()
            },
            onDismiss = {
                vm.addExercises(emptyList())
                picked = emptyList()
            },
        )
    }
}
