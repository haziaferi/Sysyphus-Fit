package com.hazia.sisyphusfit.ui.exercises

import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hazia.sisyphusfit.AppContainer
import com.hazia.sisyphusfit.SisyphusApp
import com.hazia.sisyphusfit.core.Module
import com.hazia.sisyphusfit.data.DatabaseOpen
import com.hazia.sisyphusfit.data.ExerciseKind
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.coroutines.CoroutineContext

/** The editor's ViewModel on real stores (SPEC:R101-R109). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ExerciseEditorViewModelTest {
    private val app = ApplicationProvider.getApplicationContext<SisyphusApp>()
    private val db = Room.inMemoryDatabaseBuilder<SisyphusDatabase>(app).build()
    private val container = AppContainer({ DatabaseOpen(db, recovered = false) })
    private val store = container.exercises

    @Before fun main() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        waitFor { container.settings.chooseModules(setOf(Module.STRENGTH, Module.MOBILITY_BALANCE)) }
    }

    @After fun close() {
        Dispatchers.resetMain()
        db.close()
    }

    private fun <T> waitFor(block: suspend () -> T): T = runBlocking { withTimeout(5_000) { block() } }

    private fun editor(id: String? = null, saved: SavedStateHandle = SavedStateHandle()) =
        ExerciseEditorViewModel(store, container.settings, saved, id)

    private fun ExerciseEditorViewModel.ui(until: (EditorUi) -> Boolean = { true }): EditorUi =
        waitFor { state.first { it != null && until(it) }!! }

    private fun ExerciseEditorViewModel.exited(): EditorExit = waitFor { exit.first { it != null }!! }

    private fun logOneSet(exerciseId: String) = waitFor {
        container.sessions.logSet(container.sessions.start().id, exerciseId, SetValues(reps = 5))
    }

    // SPEC:R104.
    @Test fun aNewExerciseOpensOnTheTypeSheet() {
        val ui = editor().ui()
        assertEquals("New exercise", ui.title)
        assertEquals(EditorSheet.Kind, ui.sheet)
        assertEquals(listOf(Module.STRENGTH, Module.MOBILITY_BALANCE), ui.modulesOffered)
        assertFalse(ui.canArchive)
    }

    // SPEC:R103: Plank with 60 s rest, a note and the category "core".
    @Test fun saveMakesTheExerciseWithEveryField() {
        val vm = editor()
        vm.ui()
        vm.pickKind(ExerciseKind.ISOMETRIC)
        vm.name("Plank")
        vm.module(Module.STRENGTH)
        vm.openCategories()
        vm.createCategory("core")
        vm.ui { it.categories.isNotEmpty() }
        vm.closeSheet()
        vm.rest(60)
        vm.note("Elbows under shoulders")
        vm.save()
        assertEquals(EditorExit.Saved, vm.exited())
        val made = waitFor { store.active().first().single() }
        assertEquals("Plank", made.name)
        assertEquals(ExerciseKind.ISOMETRIC, made.kind)
        assertEquals(setOf(Module.STRENGTH), made.modules)
        assertEquals(listOf("core"), made.categories.map { it.name })
        assertEquals(60, made.restSeconds)
        assertEquals("Elbows under shoulders", made.note)
    }

    // SPEC:R102.
    @Test fun noNameIsNotSaved() {
        val vm = editor()
        vm.ui()
        vm.name("   ")
        vm.save()
        assertEquals("Give it a name.", vm.ui { it.nameError != null }.nameError)
        assertNull(vm.exit.value)
        assertTrue(waitFor { store.active().first() }.isEmpty())
    }

    @Test fun aTakenNameIsRefusedWithTheSavedOne() {
        waitFor { store.add("Plank", ExerciseKind.ISOMETRIC, false, emptySet()) }
        val vm = editor()
        vm.ui()
        vm.name("plank")
        vm.save()
        assertEquals("You already have an exercise called Plank.", vm.ui { it.nameError != null }.nameError)
        assertNull(vm.exit.value)
    }

    /** Runs a resumed coroutine at once, inside the call that resumed it: no queue, unlike `Dispatchers.Unconfined`. */
    private object AtOnce : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) = block.run()
    }

    // SPEC:R102: once the refusal shows, the form takes the next Save. The retry runs inside the update that shows the
    // refusal, so it lands before the refused save has finished.
    @Test fun aSaveTappedAsTheRefusalShowsGoesThrough() {
        waitFor { store.add("Plank", ExerciseKind.ISOMETRIC, false, emptySet()) }
        val vm = editor()
        vm.ui()
        vm.pickKind(ExerciseKind.ISOMETRIC)
        vm.name("plank")
        val retry = CoroutineScope(AtOnce).launch {
            vm.state.first { it?.nameError != null }
            vm.name("Side plank")
            vm.save()
        }
        vm.save()
        waitFor { retry.join() }
        assertEquals(EditorExit.Saved, vm.exited())
    }

    // SPEC:R102: "Bring it back" drops the form and opens the revived exercise.
    @Test fun anArchivedNameIsBroughtBackIntoTheEditor() {
        val id = waitFor { store.add("Plank", ExerciseKind.ISOMETRIC, false, setOf(Module.STRENGTH)).also { store.archive(it) } }
        val vm = editor()
        vm.ui()
        vm.name("plank")
        vm.save()
        val refused = vm.ui { it.bringBackId != null }
        assertEquals("You have an archived exercise called Plank.", refused.nameError)
        vm.bringBack(refused.bringBackId!!)
        val revived = vm.ui { it.title == "Plank" }
        assertEquals(ExerciseKind.ISOMETRIC, revived.kind)
        assertTrue(revived.canArchive)
        assertNull(revived.nameError)
        assertFalse(waitFor { store.byId(id)!! }.archived)
    }

    // SPEC:R101.
    @Test fun aLoggedExerciseAsksBeforeItsTypeChanges() {
        val id = waitFor { store.add("Squat", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH)) }
        waitFor { store.update(store.byId(id)!!.copy(showPartialReps = true)) }
        logOneSet(id)
        val vm = editor(id)
        vm.ui()
        vm.pickKind(ExerciseKind.TIMED)
        assertEquals(EditorSheet.Confirm("Squat", 1, PendingChange.Kind(ExerciseKind.TIMED)), vm.ui().sheet)
        assertEquals(ExerciseKind.DYNAMIC, vm.ui().kind)
        vm.confirm()
        val changed = vm.ui()
        assertEquals(ExerciseKind.TIMED, changed.kind)
        assertFalse(changed.showPartialReps)
        assertNull(changed.sheet)
    }

    @Test fun aLoggedExerciseAsksBeforeItsPerSideChanges() {
        val id = waitFor { store.add("Lunge", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH)) }
        logOneSet(id)
        val vm = editor(id)
        vm.ui()
        vm.sided(true)
        assertEquals(EditorSheet.Confirm("Lunge", 1, PendingChange.Sided(true)), vm.ui().sheet)
        vm.closeSheet()
        assertFalse(vm.ui().sided)
    }

    @Test fun withNoLoggedSetsTheTypeChangesAtOnce() {
        val id = waitFor { store.add("Squat", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH)) }
        val vm = editor(id)
        vm.ui()
        vm.pickKind(ExerciseKind.TIMED)
        assertEquals(ExerciseKind.TIMED, vm.ui().kind)
        assertNull(vm.ui().sheet)
    }

    // SPEC:R102: Back asks only when something changed.
    @Test fun backAsksOnlyWithUnsavedChanges() {
        val id = waitFor { store.add("Squat", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH)) }
        val vm = editor(id)
        vm.ui()
        vm.note("Heels down")
        vm.back()
        assertEquals(EditorSheet.Discard, vm.ui().sheet)
        vm.closeSheet()
        vm.note("")
        vm.back()
        assertEquals(EditorExit.Left, vm.exited())
    }

    @Test fun discardLeavesWithoutSaving() {
        val id = waitFor { store.add("Squat", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH)) }
        val vm = editor(id)
        vm.ui()
        vm.name("Back squat")
        vm.back()
        vm.discard()
        assertEquals(EditorExit.Left, vm.exited())
        assertEquals("Squat", waitFor { store.byId(id)!! }.name)
    }

    // SPEC:R102: a module the exercise carries stays offered after it was unchosen.
    @Test fun theExercisesOwnModulesAreOffered() {
        val id = waitFor { store.add("Run", ExerciseKind.DISTANCE, false, setOf(Module.STAMINA)) }
        assertEquals(listOf(Module.STRENGTH, Module.STAMINA, Module.MOBILITY_BALANCE), editor(id).ui().modulesOffered)
    }

    @Test fun archiveLeavesForTheListToArchive() {
        val id = waitFor { store.add("Dip", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH)) }
        val vm = editor(id)
        vm.ui()
        vm.archive()
        assertEquals(EditorExit.Archived(id, "Dip"), vm.exited())
    }

    // A category made just before Done is still picked, and the closed sheet stays closed.
    @Test fun aCategoryMadeAsTheSheetClosesStaysClosedAndPicked() {
        val vm = editor()
        vm.ui()
        vm.closeSheet()
        vm.openCategories()
        vm.createCategory("cardio")
        vm.closeSheet()
        val ui = vm.ui { it.categories.isNotEmpty() }
        assertEquals(listOf("cardio"), ui.categories.map { it.name })
        assertNull(ui.sheet)
    }

    // Save waits for a category still being made, so the exercise carries it.
    @Test fun saveRightAfterCreatingACategoryKeepsIt() {
        val vm = editor()
        vm.ui()
        vm.name("Row")
        vm.openCategories()
        vm.createCategory("back")
        vm.closeSheet()
        vm.save()
        assertEquals(EditorExit.Saved, vm.exited())
        assertEquals(listOf("back"), waitFor { store.active().first().single() }.categories.map { it.name })
    }

    // A second Save tapped while the saved editor leaves does not report its own name as taken.
    @Test fun aSecondSaveAfterSavingSaysNothing() {
        val vm = editor()
        vm.ui()
        vm.name("Plank")
        vm.save()
        assertEquals(EditorExit.Saved, vm.exited())
        vm.save()
        waitFor { kotlinx.coroutines.delay(500) }
        assertNull(vm.ui().nameError)
        assertEquals(1, waitFor { store.active().first() }.size)
    }

    // Process death: a new ViewModel on the same saved state shows the draft, without reopening the type sheet.
    @Test fun processDeathKeepsTheDraft() {
        val saved = SavedStateHandle()
        val first = editor(saved = saved)
        first.ui()
        first.pickKind(ExerciseKind.ISOMETRIC)
        first.name("Pla")
        first.module(Module.MOBILITY_BALANCE)
        first.rest(90)
        val restored = SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) })
        val ui = editor(saved = restored).ui()
        assertEquals("Pla", ui.name)
        assertEquals(ExerciseKind.ISOMETRIC, ui.kind)
        assertEquals(setOf(Module.MOBILITY_BALANCE), ui.modules)
        assertEquals(90, ui.restSeconds)
        assertNull(ui.sheet)
    }
}
