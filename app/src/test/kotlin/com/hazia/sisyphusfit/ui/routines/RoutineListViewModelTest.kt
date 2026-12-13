package com.hazia.sisyphusfit.ui.routines

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hazia.sisyphusfit.AppContainer
import com.hazia.sisyphusfit.SisyphusApp
import com.hazia.sisyphusfit.data.DatabaseOpen
import com.hazia.sisyphusfit.data.Exercise
import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.data.Routine
import com.hazia.sisyphusfit.data.RoutineItem
import com.hazia.sisyphusfit.data.SisyphusDatabase
import com.hazia.sisyphusfit.data.StartResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** More's routines on real stores (SPEC:R129, SPEC:R130, SPEC:R87). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class RoutineListViewModelTest {
    private val app = ApplicationProvider.getApplicationContext<SisyphusApp>()
    private val db = Room.inMemoryDatabaseBuilder<SisyphusDatabase>(app).build()
    private val container = AppContainer({ DatabaseOpen(db, recovered = false) })
    private val routines = container.routines

    private lateinit var squat: String

    @Before fun main() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        squat = waitFor { container.exercises.create(Exercise("", "Squat", ExerciseKind.DYNAMIC, sided = false, showPartialReps = false, modules = emptySet())) }
    }

    @After fun close() {
        Dispatchers.resetMain()
        db.close()
    }

    private fun <T> waitFor(block: suspend () -> T): T = runBlocking { withTimeout(5_000) { block() } }

    private fun saved(name: String): String = waitFor {
        routines.save(Routine(null, name, 0, false, listOf(RoutineItem(null, squat, "Squat", ExerciseKind.DYNAMIC, false, 3, 10, null, null, null, null))))
    }

    private fun RoutineListViewModel.ui(until: (RoutineListUi) -> Boolean = { true }): RoutineListUi =
        waitFor { state.first { it != null && until(it) }!! }

    private val RoutineListUi.titles get() = rows.map { routineTitle(it.routine) }

    // SPEC:R130: never started, newest made first.
    @Test fun theListShowsRoutinesNewestFirst() {
        saved("Legs")
        saved("Core")
        val vm = RoutineListViewModel(routines, container.sessions)
        assertEquals(listOf("Core", "Legs"), vm.ui { it.rows.size == 2 }.titles)
        assertEquals(emptyList<Any>(), vm.ui().archived)
    }

    // SPEC:R129: "Archived Legs" with Undo, which restores it; once gone, it is in "Archived" with "Bring it back".
    @Test fun archiveThenUndoRestoresIt() {
        val id = saved("Legs")
        val vm = RoutineListViewModel(routines, container.sessions)
        vm.ui { it.rows.size == 1 }
        vm.archive(id, "Legs")
        val archived = vm.ui { it.rows.isEmpty() }
        assertEquals("Archived Legs", archived.undo)
        assertEquals(listOf(id), archived.archived.map { it.routine.id })
        vm.undo()
        val back = vm.ui { it.rows.size == 1 }
        assertNull(back.undo)
        assertEquals(false, waitFor { routines.byId(id) }!!.archived)

        vm.archive(id, "Legs")
        vm.undoGone()
        assertNull(vm.ui { it.archived.size == 1 }.undo)
        vm.bringBack(id)
        assertEquals(listOf("Legs"), vm.ui { it.rows.size == 1 }.titles)
    }

    // SPEC:R129: bringing back the routine whose Undo shows ends that Undo; bringing back another leaves it.
    @Test fun bringingBackTheJustArchivedEndsItsUndo() {
        val legs = saved("Legs")
        val core = saved("Core")
        val vm = RoutineListViewModel(routines, container.sessions)
        vm.ui { it.rows.size == 2 }
        vm.archive(legs, "Legs")
        vm.undoGone()
        vm.archive(core, "Core")
        assertEquals("Archived Core", vm.ui { it.archived.size == 2 }.undo)

        vm.bringBack(legs)
        assertEquals("Archived Core", vm.ui { it.archived.size == 1 }.undo)
        vm.bringBack(core)
        val back = vm.ui { it.rows.size == 2 }
        assertNull(back.undo)
    }

    // SPEC:R87: a session started from a routine carries its id.
    @Test fun startFromTheListOpensASessionWithItsRoutineId() {
        val id = saved("Legs")
        val vm = RoutineListViewModel(routines, container.sessions)
        vm.start(id)
        val started = waitFor { vm.started.first { it != null }!! }
        assertTrue(started is StartResult.Started)
        val open = waitFor { container.sessions.open().first() }!!
        assertEquals(started.id, open.session.id)
        assertEquals(id, open.session.routineId)
        vm.startShown()
        assertNull(vm.started.value)
    }
}
