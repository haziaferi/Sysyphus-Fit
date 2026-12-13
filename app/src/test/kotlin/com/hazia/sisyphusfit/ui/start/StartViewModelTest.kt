package com.hazia.sisyphusfit.ui.start

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hazia.sisyphusfit.AppContainer
import com.hazia.sisyphusfit.SisyphusApp
import com.hazia.sisyphusfit.core.Module
import com.hazia.sisyphusfit.data.DatabaseOpen
import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.data.ListedRoutine
import com.hazia.sisyphusfit.data.Routine
import com.hazia.sisyphusfit.data.RoutineItem
import com.hazia.sisyphusfit.data.SetValues
import com.hazia.sisyphusfit.data.SisyphusDatabase
import com.hazia.sisyphusfit.data.WallClock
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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The pattern every screen copies (SPEC:R84): a ViewModel per screen, its stores from the app's container. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class StartViewModelTest {
    private val app = ApplicationProvider.getApplicationContext<SisyphusApp>()
    private val db = Room.inMemoryDatabaseBuilder<SisyphusDatabase>(app).build()
    private val container = AppContainer({ DatabaseOpen(db, recovered = false) })

    @Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun close() {
        Dispatchers.resetMain()
        db.close()
    }

    private fun viewModel(c: AppContainer = container) = StartViewModel(c.sessions, c.settings, c.routines, c.clock)

    private fun <T> waitFor(block: suspend () -> T): T = runBlocking { withTimeout(5_000) { block() } }

    private fun at(now: Long, zone: String) = AppContainer({ DatabaseOpen(db, recovered = false) }, WallClock({ now }, { zone }))

    private suspend fun AppContainer.routine(name: String, weekdays: Int): String {
        val ex = exercises.add("Squat for $name", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH))
        val item = RoutineItem(null, ex, "", ExerciseKind.DYNAMIC, false, 3, 10, null, null, null, null)
        return routines.save(Routine(null, name, weekdays, false, listOf(item)))
    }

    private fun todayIn(c: AppContainer): List<String> =
        waitFor { viewModel(c).state.first { !it.loading } }.today.map { it.routine.name }

    @Test fun startsLoadingThenShowsNoResume() {
        val vm = viewModel()
        assertEquals(StartState(), vm.state.value)
        assertEquals(StartState(loading = false), waitFor { vm.state.first { !it.loading } })
    }

    @Test fun anOpenSessionIsOfferedForResume() {
        val vm = viewModel()
        waitFor {
            val ex = container.exercises.add("Squat", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH))
            val s = container.sessions.start().id
            container.sessions.logSet(s, ex, SetValues(reps = 5))
        }
        assertEquals(1, waitFor { vm.state.first { it.resume?.sets?.size == 1 } }.resume!!.sets.size)
    }

    // SPEC:R96: opening Start the next morning closes last night's session, idle over 3 h, so the module cards show again.
    @Test fun openingStartClosesAnIdleSessionFromAnEarlierDay() {
        var now = 1_761_678_000_000L // Tuesday 2025-10-28 19:00 UTC
        val timed = AppContainer({ DatabaseOpen(db, recovered = false) }, WallClock({ now }, { "UTC" }))
        waitFor {
            val ex = timed.exercises.add("Squat", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH))
            timed.sessions.logSet(timed.sessions.start().id, ex, SetValues(reps = 5))
        }
        now += 14 * 3_600_000L
        val vm = viewModel(timed)
        val shown = waitFor { vm.state.first { !it.loading } }
        assertEquals(false, shown.failed)
        assertEquals(null, shown.resume)
        assertEquals(null, waitFor { timed.sessions.open().first() })
    }

    @Test fun chosenModulesFlowThrough() {
        val vm = viewModel()
        waitFor { container.settings.chooseModules(setOf(Module.STRENGTH)) }
        assertEquals(setOf(Module.STRENGTH), waitFor { vm.state.first { it.modules.isNotEmpty() } }.modules)
    }

    // SPEC:R94, SPEC:R28: Monday is bit 0. Legs is on Monday and Thursday, Core on no day.
    @Test fun todaysRoutinesShowOnTheirDay() {
        val monday = at(MONDAY_NOON_UTC, "UTC")
        waitFor {
            monday.routine("Legs", 0b0001001)
            monday.routine("Core", 0)
        }
        assertEquals(listOf("Legs"), todayIn(monday))
        assertEquals(emptyList<String>(), todayIn(at(MONDAY_NOON_UTC + DAY, "UTC")))
    }

    // SPEC:R135: an archived routine is never offered, even on its day.
    @Test fun anArchivedRoutineIsNotShown() {
        val monday = at(MONDAY_NOON_UTC, "UTC")
        waitFor {
            monday.routine("Legs", 0b0000001)
            monday.routines.archive(monday.routine("Arms", 0b0000001))
        }
        assertEquals(listOf("Legs"), todayIn(monday))
    }

    // SPEC:R96: while a session is open, Start offers it for resume and no routine.
    @Test fun anOpenSessionHidesThem() {
        val monday = at(MONDAY_NOON_UTC, "UTC")
        waitFor {
            monday.routine("Legs", 0b0000001)
            monday.sessions.start()
        }
        val shown = waitFor { viewModel(monday).state.first { !it.loading } }
        assertEquals(true, shown.resume != null)
        assertEquals(emptyList<ListedRoutine>(), shown.today)
    }

    // SPEC:R30: the day is the counting day in the phone's zone. 23:30 UTC on Monday is 00:30 on Tuesday in Rome.
    @Test fun justAfterMidnightCountsAsTheNewDay() {
        val lateMonday = MONDAY_NOON_UTC + 11 * HOUR + 30 * MINUTE
        val rome = at(lateMonday, "Europe/Rome")
        waitFor {
            rome.routine("Legs", 0b0000001)
            rome.routine("Push", 0b0000010)
        }
        assertEquals(listOf("Push"), todayIn(rome))
        assertEquals(listOf("Legs"), todayIn(at(lateMonday, "UTC")))
    }

    // Review I3: a database that will not open (a full disk, a file that cannot be set aside) gives a state the
    // screen can show, not a crash at every launch.
    @Test fun aFailedOpenIsAStateNotACrash() {
        val broken = AppContainer({ throw IllegalStateException("could not set aside") })
        val vm = viewModel(broken)
        assertEquals(StartState(loading = false, failed = true), waitFor { vm.state.first { !it.loading } })
    }

    @Test fun factoryTakesTheStoresFromTheApp() {
        app.container = container
        waitFor { container.sessions.start().id }
        val extras = MutableCreationExtras().apply { set(APPLICATION_KEY, app) }
        val vm = ViewModelProvider.create(ViewModelStore(), StartViewModel.Factory, extras)[StartViewModel::class]
        waitFor { vm.state.first { it.resume != null } }
    }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
        const val MONDAY_NOON_UTC = 1_761_566_400_000L // Monday 2025-10-27 12:00 UTC
    }
}
