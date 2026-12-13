package com.hazia.sisyphusfit.ui.routines

import android.os.Bundle
import android.os.Parcel
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hazia.sisyphusfit.MainActivity
import com.hazia.sisyphusfit.TestContainerRule
import com.hazia.sisyphusfit.core.Module
import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.data.ExerciseStore
import com.hazia.sisyphusfit.data.Routine
import com.hazia.sisyphusfit.data.RoutineItem
import com.hazia.sisyphusfit.data.RoutineStore
import com.hazia.sisyphusfit.data.SessionStore
import com.hazia.sisyphusfit.data.WallClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** Routines made, edited, archived, brought back and started from More, through the app's own shell (SPEC:R129-R132). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w384dp-h756dp-xxhdpi")
class RoutineFlowTest {
    @get:Rule(order = 0) val container = TestContainerRule(chosen = setOf(Module.STRENGTH))
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    private val exercises by lazy { ExerciseStore({ container.db }, WallClock.System) }
    private val routines by lazy { RoutineStore({ container.db }, WallClock.System) }
    private val sessions by lazy { SessionStore({ container.db }, WallClock.System) }

    private fun until(tag: String) = rule.waitUntil(5_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun untilText(text: String) = rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) = rule.onNode(hasText(text) and hasClickAction()).performClick().also { rule.waitForIdle() }
    private fun tapInList(text: String) = rule.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick().also { rule.waitForIdle() }
    private fun nameBox() = rule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("field:name")))

    private fun openMore() {
        until("root:0")
        rule.onNode(hasText("More") and isSelectable()).performClick()
        untilText("New routine")
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun exercise(name: String, kind: ExerciseKind = ExerciseKind.DYNAMIC): String =
        runBlocking { exercises.add(name, kind, false, setOf(Module.STRENGTH)) }

    private fun routine(name: String, exerciseId: String, exerciseName: String): String = runBlocking {
        routines.save(Routine(null, name, 0, false, listOf(RoutineItem(null, exerciseId, exerciseName, ExerciseKind.DYNAMIC, false, 3, 10, null, null, null, null))))
    }

    private fun openRoutine(title: String) {
        openMore()
        rule.onNode(hasText(title) and hasClickAction()).performScrollTo().performClick()
        until("field:name")
    }

    private fun pick(vararg ids: String) {
        rule.onNodeWithTag("add-exercise").performScrollTo().performClick()
        ids.forEach { id ->
            until("pick:$id")
            rule.onNodeWithTag("pick:$id").performScrollTo().performClick()
            rule.waitForIdle()
        }
        tap("Done")
    }

    // SPEC:R130, SPEC:R132, SPEC:R133: More, "New routine", two exercises from the add sheet, "Save"; More lists it by its exercises.
    @Test fun moreMakesARoutine() {
        val squat = exercise("Squat")
        val plank = exercise("Plank", ExerciseKind.ISOMETRIC)
        openMore()
        tapInList("New routine")
        until("field:name")
        // SPEC:R82: the editor is not a tab's root, so no tab bar.
        assertTrue(rule.onAllNodes(hasText("This week") and isSelectable()).fetchSemanticsNodes().isEmpty())
        pick(squat, plank)
        until("open:1")
        tap("Save")
        untilText("Squat and Plank")
        val made = runBlocking { routines.listed().first().single().routine }
        assertEquals("", made.name)
        assertEquals(listOf(squat, plank), made.items.map { it.exerciseId })
    }

    // SPEC:R132: closing the add sheet without a pick adds nothing.
    @Test fun anEmptyPickAddsNothing() {
        exercise("Squat")
        openMore()
        tapInList("New routine")
        until("field:name")
        rule.onNodeWithTag("add-exercise").performScrollTo().performClick()
        untilText("Add exercises")
        back()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Add exercises").fetchSemanticsNodes().isEmpty() }
        assertTrue(rule.onAllNodesWithTag("open:0").fetchSemanticsNodes().isEmpty())
    }

    // SPEC:R130: an edit keeps the routine where it stood in the list.
    @Test fun editingKeepsItsPlace() {
        val squat = exercise("Squat")
        val legs = routine("Legs", squat, "Squat")
        routine("Core", squat, "Squat")
        val before = runBlocking { routines.listed().first().map { it.routine.id to it.position } }
        openRoutine("Legs")
        nameBox().performTextReplacement("Leg day")
        tap("Save")
        // Not the text alone: the name box shows "Leg day" before the save lands.
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Leg day") and hasAnyAncestor(hasTestTag("routine:$legs"))).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("Leg day", runBlocking { routines.byId(legs)!!.name })
        assertEquals(before, runBlocking { routines.listed().first().map { it.routine.id to it.position } })
    }

    // SPEC:R132.
    @Test fun discardSheetOnBackWithChanges() {
        val squat = exercise("Squat")
        val legs = routine("Legs", squat, "Squat")
        openRoutine("Legs")
        nameBox().performTextReplacement("Leg day")
        back()
        untilText("Discard your changes?")
        rule.onNodeWithTag("discard").performClick()
        until("routine:$legs")
        assertEquals("Legs", runBlocking { routines.byId(legs)!!.name })
    }

    // Process death in the editor, as Robolectric allows (AppShellTest's pattern): the draft comes back.
    @Test fun processDeathKeepsTheDraft() {
        val squat = exercise("Squat")
        openMore()
        tapInList("New routine")
        until("field:name")
        nameBox().performTextInput("Mixed")
        pick(squat)
        until("open:0")
        val scenario = rule.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)
        val saved = Bundle()
        scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(it, saved) }
        val bytes = Parcel.obtain().run { writeBundle(saved); marshall().also { recycle() } }
        val restored = Parcel.obtain().run {
            unmarshall(bytes, 0, bytes.size); setDataPosition(0)
            readBundle(MainActivity::class.java.classLoader).also { recycle() }
        }
        scenario.moveToState(Lifecycle.State.DESTROYED)

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup(restored)
        until("open:0")
        nameBox().assertTextContains("Mixed")
        rule.onNodeWithTag("open:0").assertTextContains("Squat")
        controller.pause().stop().destroy()
    }

    // SPEC:R129: the archive shows its Undo on More, and Undo restores the routine.
    @Test fun archiveShowsUndoAndUndoRestores() {
        val squat = exercise("Squat")
        val legs = routine("Legs", squat, "Squat")
        openRoutine("Legs")
        rule.onNodeWithTag("archive").performScrollTo().performClick()
        untilText("Archived Legs")
        until("archived:$legs")
        tap("Undo")
        until("routine:$legs")
        assertFalse(runBlocking { routines.byId(legs)!!.archived })
    }

    // SPEC:R129: turning the phone keeps the Undo; only leaving More ends it.
    @Test fun rotationKeepsTheUndo() {
        val squat = exercise("Squat")
        val legs = routine("Legs", squat, "Squat")
        openRoutine("Legs")
        rule.onNodeWithTag("archive").performScrollTo().performClick()
        untilText("Archived Legs")
        rule.activityRule.scenario.recreate()
        until("root:3")
        untilText("Archived Legs")
        tap("Undo")
        until("routine:$legs")
        assertFalse(runBlocking { routines.byId(legs)!!.archived })
    }

    // SPEC:R87, SPEC:R130 (provisional): "Start" opens a session from the routine and shows Start, where its resume card goes.
    @Test fun startOpensItsSessionAndSwitchesToStart() {
        val squat = exercise("Squat")
        val legs = routine("Legs", squat, "Squat")
        openMore()
        rule.onNodeWithContentDescription("Start Legs").performScrollTo().performClick()
        until("root:0")
        rule.onNode(hasText("Start") and isSelectable()).assertIsSelected()
        val open = runBlocking { sessions.open().first() }
        assertEquals(legs, open?.session?.routineId)
    }
}
