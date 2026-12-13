package com.hazia.sisyphusfit.ui.exercises

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** The editor, opened from More (SPEC:R99): [onLeave] returns to the list, which takes an archive (SPEC:R129). */
@Composable
fun ExerciseEditorRoute(vm: ExerciseEditorViewModel, list: ExerciseListViewModel, onLeave: () -> Unit) {
    val ui by vm.state.collectAsStateWithLifecycle()
    val exit by vm.exit.collectAsStateWithLifecycle()
    LaunchedEffect(exit) {
        when (val e = exit) {
            null -> return@LaunchedEffect
            is EditorExit.Archived -> list.archive(e.id, e.name)
            EditorExit.Saved, EditorExit.Left -> Unit
        }
        onLeave()
    }
    val shown = ui
    if (shown == null) Box(Modifier.fillMaxSize()) else ExerciseEditorScreen(shown, vm)
}
