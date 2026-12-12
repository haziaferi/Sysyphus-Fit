package com.hazia.sisyphusfit.ui.exercises

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hazia.sisyphusfit.AppContainer
import com.hazia.sisyphusfit.SisyphusApp
import com.hazia.sisyphusfit.core.Module
import com.hazia.sisyphusfit.data.DatabaseOpen
import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.data.GroupKey
import com.hazia.sisyphusfit.data.SisyphusDatabase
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** More's exercise list on real stores (SPEC:R99, SPEC:R129). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ExerciseListViewModelTest {
    private val app = ApplicationProvider.getApplicationContext<SisyphusApp>()
    private val db = Room.inMemoryDatabaseBuilder<SisyphusDatabase>(app).build()
    private val store = AppContainer({ DatabaseOpen(db, recovered = false) }).exercises

    @Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun close() {
        Dispatchers.resetMain()
        db.close()
    }

    private fun <T> waitFor(block: suspend () -> T): T = runBlocking { withTimeout(5_000) { block() } }

    private fun ExerciseListViewModel.ui(until: (ExerciseListUi) -> Boolean = { true }): ExerciseListUi =
        waitFor { state.first { it != null && until(it) }!! }

    private fun ExerciseListUi.names(key: GroupKey) = groups.firstOrNull { it.key == key }?.exercises?.map { it.exercise.name }

    @Test fun nothingIsShownUntilTheListIsRead() {
        val vm = ExerciseListViewModel(store)
        assertNull(vm.state.value)
        assertTrue(vm.ui().groups.isEmpty())
    }

    @Test fun theGroupsComeFromTheStore() {
        waitFor {
            store.add("Plank", ExerciseKind.ISOMETRIC, false, setOf(Module.STRENGTH, Module.MOBILITY_BALANCE))
            store.add("Carry", ExerciseKind.TIMED, false, emptySet())
        }
        val ui = ExerciseListViewModel(store).ui { it.groups.size == 3 }
        assertEquals(listOf("Plank"), ui.names(GroupKey.Of(Module.STRENGTH)))
        assertEquals(listOf("Plank"), ui.names(GroupKey.Of(Module.MOBILITY_BALANCE)))
        assertEquals(listOf("Carry"), ui.names(GroupKey.Other))
    }

    // SPEC:R129: archived at once, with an Undo that restores it.
    @Test fun archiveShowsUndoAndUndoRestores() {
        val id = waitFor { store.add("Plank", ExerciseKind.ISOMETRIC, false, setOf(Module.STRENGTH)) }
        val vm = ExerciseListViewModel(store)
        vm.ui { it.groups.isNotEmpty() }
        vm.archive(id, "Plank")
        val archived = vm.ui { it.names(GroupKey.Archived) == listOf("Plank") }
        assertEquals("Archived Plank", archived.undo)
        vm.undo()
        val back = vm.ui { it.names(GroupKey.Of(Module.STRENGTH)) == listOf("Plank") }
        assertNull(back.undo)
        assertFalse(waitFor { store.byId(id)!! }.archived)
    }

    // Leaving the list, or the time running out, keeps the archive.
    @Test fun undoGoneKeepsTheArchive() {
        val id = waitFor { store.add("Dip", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH)) }
        val vm = ExerciseListViewModel(store)
        vm.ui { it.groups.isNotEmpty() }
        vm.archive(id, "Dip")
        vm.ui { it.names(GroupKey.Archived) == listOf("Dip") }
        vm.undoGone()
        assertNull(vm.ui().undo)
        vm.undo()
        assertTrue(waitFor { store.byId(id)!! }.archived)
    }

    // SPEC:R99: "Bring it back" in the Archived group.
    @Test fun bringBackReturnsItToItsGroup() {
        val id = waitFor { store.add("Dip", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH)).also { store.archive(it) } }
        val vm = ExerciseListViewModel(store)
        vm.ui { it.names(GroupKey.Archived) == listOf("Dip") }
        vm.bringBack(id)
        assertEquals(listOf("Dip"), vm.ui { it.names(GroupKey.Of(Module.STRENGTH)) != null }.names(GroupKey.Of(Module.STRENGTH)))
    }
}
