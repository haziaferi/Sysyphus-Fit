package com.hazia.sisyphusfit.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hazia.sisyphusfit.ui.exercises.ExerciseListContent
import com.hazia.sisyphusfit.ui.exercises.ExerciseListUi
import com.hazia.sisyphusfit.ui.exercises.ExerciseListViewModel
import com.hazia.sisyphusfit.ui.exercises.ListUndoBar
import com.hazia.sisyphusfit.ui.routines.RoutineListSection
import com.hazia.sisyphusfit.ui.routines.RoutineListUi
import com.hazia.sisyphusfit.ui.routines.RoutineListViewModel
import com.hazia.sisyphusfit.ui.theme.Theme

/** What More's controls do. */
interface MoreEvents {
    fun newExercise()
    fun openExercise(id: String)
    fun bringBackExercise(id: String)
    fun undoExercise()
    fun exerciseUndoGone()
    fun newRoutine()
    fun openRoutine(id: String)
    fun startRoutine(id: String)
    fun bringBackRoutine(id: String)
    fun undoRoutine()
    fun routineUndoGone()
}

/**
 * More's root: the exercises (SPEC:R99), then the routines (SPEC:R130), in one scroll. One Undo line at a time, below
 * the scroll (SPEC:R129); the route makes an older archive final when a newer one comes.
 */
@Composable
fun MoreScreen(exercises: ExerciseListUi, routines: RoutineListUi, events: MoreEvents, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        Column(
            Modifier
                .testTag("more-list")
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(Theme.space.gutter),
            verticalArrangement = Arrangement.spacedBy(Theme.space.gap),
        ) {
            ExerciseListContent(exercises, events::newExercise, events::openExercise, events::bringBackExercise)
            Spacer(Modifier.height(Theme.space.section))
            RoutineListSection(
                routines,
                onNew = events::newRoutine,
                onOpen = events::openRoutine,
                onStart = events::startRoutine,
                onBringBack = events::bringBackRoutine,
            )
        }
        when {
            routines.undo != null -> ListUndoBar(routines.undo, events::undoRoutine, events::routineUndoGone)
            exercises.undo != null -> ListUndoBar(exercises.undo, events::undoExercise, events::exerciseUndoGone)
        }
    }
}

/**
 * More as the app shows it. Leaving More ends both lists' Undo and keeps the archive (SPEC:R129); turning the phone also
 * disposes the screen, and the Undo stays then. A session started from a routine (SPEC:R87) goes to [onStarted].
 */
@Composable
fun MoreRoute(
    exerciseList: ExerciseListViewModel,
    routineList: RoutineListViewModel,
    onNewExercise: () -> Unit,
    onOpenExercise: (id: String) -> Unit,
    onNewRoutine: () -> Unit,
    onOpenRoutine: (id: String) -> Unit,
    onStarted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val exercises by exerciseList.state.collectAsStateWithLifecycle()
    val routines by routineList.state.collectAsStateWithLifecycle()
    val started by routineList.started.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    DisposableEffect(exerciseList, routineList) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                exerciseList.undoGone()
                routineList.undoGone()
            }
        }
    }
    // A newer archive makes the older one final.
    LaunchedEffect(routines?.undo) { if (routines?.undo != null) exerciseList.undoGone() }
    LaunchedEffect(exercises?.undo) { if (exercises?.undo != null) routineList.undoGone() }
    LaunchedEffect(started) {
        if (started != null) {
            routineList.startShown()
            onStarted()
        }
    }
    val events = remember(exerciseList, routineList) {
        object : MoreEvents {
            override fun newExercise() = onNewExercise()
            override fun openExercise(id: String) = onOpenExercise(id)
            override fun bringBackExercise(id: String) = exerciseList.bringBack(id)
            override fun undoExercise() = exerciseList.undo()
            override fun exerciseUndoGone() = exerciseList.undoGone()
            override fun newRoutine() = onNewRoutine()
            override fun openRoutine(id: String) = onOpenRoutine(id)
            override fun startRoutine(id: String) = routineList.start(id)
            override fun bringBackRoutine(id: String) = routineList.bringBack(id)
            override fun undoRoutine() = routineList.undo()
            override fun routineUndoGone() = routineList.undoGone()
        }
    }
    val e = exercises
    val r = routines
    if (e == null || r == null) Box(modifier.fillMaxSize()) else MoreScreen(e, r, events, modifier)
}
