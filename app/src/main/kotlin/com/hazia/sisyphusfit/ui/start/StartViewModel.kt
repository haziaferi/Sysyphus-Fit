package com.hazia.sisyphusfit.ui.start

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hazia.sisyphusfit.core.Module
import com.hazia.sisyphusfit.core.countingDay
import com.hazia.sisyphusfit.data.ListedRoutine
import com.hazia.sisyphusfit.data.OpenSession
import com.hazia.sisyphusfit.data.RoutineStore
import com.hazia.sisyphusfit.data.SessionStore
import com.hazia.sisyphusfit.data.Settings
import com.hazia.sisyphusfit.data.WallClock
import com.hazia.sisyphusfit.data.todayRoutines
import com.hazia.sisyphusfit.ui.container
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

/**
 * What "Start or log" (SPEC:R83) shows: a session to resume (GL1, SPEC:R34), the modules the person chose, and the
 * routines set for today (SPEC:R94), none while a session is open (SPEC:R96); [failed] when the database could not be
 * read, for the screen to say so.
 */
data class StartState(
    val loading: Boolean = true,
    val resume: OpenSession? = null,
    val modules: Set<Module> = emptySet(),
    val today: List<ListedRoutine> = emptyList(),
    val failed: Boolean = false,
)

class StartViewModel(sessions: SessionStore, settings: Settings, routines: RoutineStore, clock: WallClock) : ViewModel() {
    // Whenever Start's state starts being collected (it opens, or returns after more than 5 s away), a session idle over
    // 3 h is closed or dropped first (SPEC:R96), so it is not offered for resume. replayExpirationMillis = 0: back after
    // more than 5 s, Start shows loading, never the last session it held, until that has run.
    // Today is the counting day in the phone's zone (SPEC:R30), read at each emission, so a return after midnight
    // shows the new day's routines.
    val state: StateFlow<StartState> = flow {
        sessions.closeIfIdle()
        emitAll(combine(sessions.open(), settings.modules(), routines.listed()) { open, modules, listed ->
            val day = countingDay(clock.now(), clock.zone()).dayOfWeek
            StartState(
                loading = false,
                resume = open,
                modules = modules.orEmpty(),
                today = if (open != null) emptyList() else todayRoutines(listed, day),
            )
        })
    }.catch { emit(StartState(loading = false, failed = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), StartState())

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { StartViewModel(container.sessions, container.settings, container.routines, container.clock) }
        }
    }
}
