package com.hazia.sisyphusfit.ui.routines

import androidx.lifecycle.SavedStateHandle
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
import com.hazia.sisyphusfit.data.SetValues
import com.hazia.sisyphusfit.data.SisyphusDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.coroutines.CoroutineContext

/** The routine editor's ViewModel on real stores (SPEC:R129, SPEC:R131-R133). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class RoutineEditorViewModelTest {
    private val app = ApplicationProvider.getApplicationContext<SisyphusApp>()
    private val db = Room.inMemoryDatabaseBuilder<SisyphusDatabase>(app).build()
    private val container = AppContainer({ DatabaseOpen(db, recovered = false) })
    private val routines = container.routines
    private val exercises = container.exercises

    private lateinit var squat: String
    private lateinit var plank: String

    @Before fun main() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        squat = waitFor { exercises.create(Exercise("", "Squat", ExerciseKind.DYNAMIC, sided = false, showPartialReps = false, modules = emptySet())) }
        plank = waitFor {
            exercises.create(Exercise("", "Plank", ExerciseKind.ISOMETRIC, sided = false, showPartialReps = false, modules = emptySet(), restSeconds = 60))
        }
    }

    @After fun close() {
        Dispatchers.resetMain()
        db.close()
    }

    private fun <T> waitFor(block: suspend () -> T): T = runBlocking { withTimeout(5_000) { block() } }

    private fun editor(id: String? = null, fromSession: String? = null, saved: SavedStateHandle = SavedStateHandle()) =
        RoutineEditorViewModel(routines, exercises, saved, id, fromSession)

    private fun RoutineEditorViewModel.ui(until: (RoutineEditorUi) -> Boolean = { true }): RoutineEditorUi =
        waitFor { state.first { it != null && until(it) }!! }

    private fun RoutineEditorViewModel.exited(): RoutineExit = waitFor { exit.first { it != null }!! }

    /** A finished session: Squat 3 × 10 at 40 kg, Plank 2 × 45 s. */
    private fun session(): String = waitFor {
        val s = container.sessions
        val id = s.start().id
        repeat(3) { s.logSet(id, squat, SetValues(reps = 10, weightGrams = 40_000)) }
        repeat(2) { s.logSet(id, plank, SetValues(seconds = 45)) }
        id
    }

    private fun saved(name: String, vararg ids: String): String = waitFor {
        val all = exercises.active().first()
        routines.save(
            Routine(null, name, weekdays = 0, archived = false, items = ids.map { id ->
                val e = all.single { it.id == id }
                RoutineItem(null, id, e.name, e.kind, e.sided, 3, 10, null, null, null, null)
            }),
        )
    }

    private val RoutineEditorUi.names get() = items.map { it.item.exerciseName }

    // SPEC:R131: the person's own numbers, once: a draft kept in the saved state is not filled again.
    @Test fun aSessionFillsTheDraft() {
        val handle = SavedStateHandle()
        val vm = editor(fromSession = session(), saved = handle)
        val ui = vm.ui { it.items.isNotEmpty() }
        assertEquals("New routine", ui.title)
        assertEquals("", ui.name)
        assertEquals(listOf("Squat", "Plank"), ui.names)
        val s = ui.items[0].item
        assertEquals(3, s.targetSets)
        assertEquals(10, s.targetReps)
        assertEquals(40_000L, s.targetWeightGrams)
        assertEquals(2 to 45, ui.items[1].item.let { it.targetSets to it.targetSeconds })
        assertEquals(false, ui.canArchive)

        // Kept before any edit: a recreated editor reads the draft, not the session again.
        assertEquals(listOf("Squat", "Plank"), editor(fromSession = "ignored", saved = handle).ui().names)

        vm.remove(0)
        val again = editor(fromSession = "ignored", saved = handle).ui()
        assertEquals(listOf("Plank"), again.names)
    }

    // SPEC:R132.
    @Test fun saveWithNoExerciseSaysWhy() {
        val vm = editor()
        vm.ui()
        vm.name("Legs")
        vm.save()
        assertEquals("Add an exercise first.", vm.ui { it.itemsError != null }.itemsError)
        assertNull(vm.exit.value)
        assertEquals(emptyList<Any>(), waitFor { routines.listed().first() })
        vm.addExercises(listOf(squat))
        assertNull(vm.ui { it.items.isNotEmpty() }.itemsError)
    }

    // SPEC:R132: case ignored; a new name clears the error.
    @Test fun aTakenNameIsRefused() {
        saved("Legs", squat)
        val vm = editor()
        vm.ui()
        vm.name("legs")
        vm.addExercises(listOf(squat))
        vm.save()
        assertEquals("You already have a routine called Legs.", vm.ui { it.nameError != null }.nameError)
        assertNull(vm.exit.value)
        vm.name("Legs day")
        assertNull(vm.ui().nameError)
        vm.save()
        assertEquals("Legs day", (vm.exited() as RoutineExit.Saved).title)
    }

    /** Runs a resumed coroutine at once, inside the call that resumed it: no queue, unlike `Dispatchers.Unconfined`. */
    private object AtOnce : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) = block.run()
    }

    // SPEC:R132: once the refusal shows, the form takes the next Save. The retry runs inside the update that shows the
    // refusal, so it lands before the refused save has finished.
    @Test fun aSaveTappedAsTheRefusalShowsGoesThrough() {
        saved("Legs", squat)
        val vm = editor()
        vm.ui()
        vm.name("legs")
        vm.addExercises(listOf(squat))
        vm.ui { it.items.isNotEmpty() }
        val retry = CoroutineScope(AtOnce).launch {
            vm.state.first { it?.nameError != null }
            vm.name("Legs day")
            vm.save()
        }
        vm.save()
        waitFor { retry.join() }
        assertEquals("Legs day", (vm.exited() as RoutineExit.Saved).title)
    }

    // SPEC:R132, SPEC:R133: added exercises come with nothing set; an unnamed routine is shown by its exercises.
    @Test fun unnamedSaves() {
        val vm = editor()
        vm.ui()
        vm.addExercises(listOf(squat, plank))
        vm.days(0b0001001)
        vm.save()
        val exit = vm.exited() as RoutineExit.Saved
        assertEquals("Squat and Plank", exit.title)
        val stored = waitFor { routines.byId(exit.id) }!!
        assertEquals("", stored.name)
        assertEquals(0b0001001, stored.weekdays)
        assertEquals(listOf("Squat", "Plank"), stored.items.map { it.exerciseName })
        assertEquals(RoutineItem(stored.items[1].id, plank, "Plank", ExerciseKind.ISOMETRIC, false, 0, null, null, null, null, null), stored.items[1])
    }

    // SPEC:R129, SPEC:R132: "Squat removed", and Undo puts it back in its place with its numbers.
    @Test fun removeThenUndoPutsItBackWithItsValues() {
        val vm = editor(fromSession = session())
        val before = vm.ui { it.items.size == 2 }.items
        vm.remove(0)
        val removed = vm.ui { it.items.size == 1 }
        assertEquals("Squat removed", removed.undo)
        vm.undoRemove()
        val back = vm.ui { it.items.size == 2 }
        assertEquals(before, back.items)
        assertNull(back.undo)

        vm.remove(1)
        vm.undoGone()
        val gone = vm.ui { it.undo == null }
        assertEquals(listOf("Squat"), gone.names)
    }

    // SPEC:R132: the order saved is the order shown.
    @Test fun moveReorders() {
        val vm = editor(fromSession = session())
        vm.ui { it.items.size == 2 }
        vm.move(0, 1)
        assertEquals(listOf("Plank", "Squat"), vm.ui().names)
        vm.save()
        val exit = vm.exited() as RoutineExit.Saved
        assertEquals(listOf("Plank", "Squat"), waitFor { routines.byId(exit.id) }!!.items.map { it.exerciseName })
    }

    // SPEC:R133: the sheet opens on the item with its exercise's own rest; a change goes in at once.
    @Test fun aRowOpensItsValues() {
        val vm = editor(fromSession = session())
        vm.ui { it.items.size == 2 }
        vm.open(1)
        assertEquals(RoutineSheet.Item(1, exerciseRest = 60), vm.ui().sheet)
        vm.chooseRest(true)
        assertEquals(RoutineSheet.Item(1, exerciseRest = 60, choosingRest = true), vm.ui().sheet)
        val plankItem = vm.ui().items[1].item
        vm.item(1, plankItem.copy(restSeconds = 90))
        vm.chooseRest(false)
        vm.item(1, plankItem.copy(restSeconds = 90, targetSets = 4))
        vm.closeSheet()
        val ui = vm.ui()
        assertNull(ui.sheet)
        assertEquals(4 to 90, ui.items[1].item.let { it.targetSets to it.restSeconds })
    }

    // SPEC:R132, SPEC:R102.
    @Test fun backWithChangesAsks() {
        val id = saved("Legs", squat)
        val vm = editor(id = id)
        assertEquals("Legs", vm.ui().title)
        vm.name("Leg day")
        vm.back()
        assertEquals(RoutineSheet.Discard, vm.ui().sheet)
        assertNull(vm.exit.value)
        vm.discard()
        assertEquals(RoutineExit.Left, vm.exited())
        assertEquals("Legs", waitFor { routines.byId(id) }!!.name)
    }

    @Test fun backWithoutChangesLeaves() {
        val vm = editor(id = saved("Legs", squat))
        vm.ui()
        vm.back()
        assertEquals(RoutineExit.Left, vm.exited())
    }

    // A routine made from a session is unsaved work: Back asks.
    @Test fun backOnASessionDraftAsks() {
        val vm = editor(fromSession = session())
        vm.ui { it.items.isNotEmpty() }
        vm.back()
        assertEquals(RoutineSheet.Discard, vm.ui().sheet)
    }

    // SPEC:R129: the list archives and owns the Undo; the editor leaves with what to archive.
    @Test fun archiveLeavesForTheList() {
        val id = saved("", squat, plank)
        val vm = editor(id = id)
        assertEquals(true, vm.ui().canArchive)
        vm.archive()
        assertEquals(RoutineExit.Archived(id, "Squat and Plank"), vm.exited())
    }

    // Process death: the draft, its order and values come back from the saved state.
    @Test fun theDraftSurvivesInTheSavedState() {
        val handle = SavedStateHandle()
        val vm = editor(fromSession = session(), saved = handle)
        vm.ui { it.items.size == 2 }
        vm.name("Mixed")
        vm.days(0b1000000)
        vm.move(1, 0)
        vm.item(1, vm.ui().items[1].item.copy(targetReps = 12))
        val before = vm.ui()
        val after = editor(fromSession = null, saved = handle).ui()
        assertEquals(before.name, after.name)
        assertEquals(before.weekdays, after.weekdays)
        assertEquals(before.items.map { it.item }, after.items.map { it.item })
        after.let { assertEquals(listOf("Plank", "Squat"), it.names) }
    }
}
