package com.hazia.sisyphusfit.ui.exercises

import android.os.Bundle
import android.os.Parcel
import androidx.compose.ui.test.assertIsDisplayed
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

/** Exercises made, edited, archived and brought back from More, through the app's own shell (SPEC:R99, SPEC:R102). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w384dp-h756dp-xxhdpi")
class ExerciseFlowTest {
    @get:Rule(order = 0) val container = TestContainerRule(chosen = setOf(Module.STRENGTH, Module.MOBILITY_BALANCE))
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()

    private val store by lazy { ExerciseStore({ container.db }, WallClock.System) }

    private fun until(tag: String) = rule.waitUntil(5_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun untilText(text: String) = rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) = rule.onNode(hasText(text) and hasClickAction()).performClick().also { rule.waitForIdle() }
    private fun nameBox() = rule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("field:name")))
    private fun notesBox() = rule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("field:notes")))

    private fun openMore() {
        until("root:0")
        rule.onNode(hasText("More") and isSelectable()).performClick()
        // root:3 tags the page while the list loads too; "New exercise" shows once it is read.
        untilText("New exercise")
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun squat(): String = runBlocking { store.add("Squat", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH)) }

    private fun openSquat(id: String) {
        openMore()
        until("exercise:$id")
        rule.onNodeWithTag("exercise:$id").performClick()
        until("field:name")
    }

    // SPEC:R99, SPEC:R104: More, "New exercise", the type first, then the form.
    @Test fun moreMakesAnExercise() {
        openMore()
        tap("New exercise")
        until("kind:ISOMETRIC")
        rule.onNodeWithTag("kind:ISOMETRIC").performClick()
        rule.waitForIdle()
        nameBox().performTextInput("Plank")
        tap("Strength")
        tap("Mobility and balance")
        tap("Save")
        until("root:3")
        // SPEC:R99: under each of its modules.
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Plank").fetchSemanticsNodes().size == 2 }
        val made = runBlocking { store.active().first().single() }
        assertEquals(ExerciseKind.ISOMETRIC, made.kind)
        assertEquals(setOf(Module.STRENGTH, Module.MOBILITY_BALANCE), made.modules)
    }

    // SPEC:R82: the editor is not a tab's root, so no tab bar.
    @Test fun theEditorHasNoTabBar() {
        openMore()
        tap("New exercise")
        until("kind:DYNAMIC")
        assertTrue(rule.onAllNodes(hasText("This week") and isSelectable()).fetchSemanticsNodes().isEmpty())
    }

    @Test fun editingKeepsItsPlace() {
        val id = squat()
        openSquat(id)
        notesBox().performTextInput("Heels down")
        tap("Save")
        until("exercise:$id")
        assertEquals("Heels down", runBlocking { store.byId(id)!!.note })
    }

    // SPEC:R102.
    @Test fun backWithChangesAsksAndDiscardLeaves() {
        val id = squat()
        openSquat(id)
        nameBox().performTextReplacement("Back squat")
        back()
        untilText("Discard your changes?")
        rule.onNodeWithTag("discard").performClick()
        until("exercise:$id")
        assertEquals("Squat", runBlocking { store.byId(id)!!.name })
    }

    @Test fun backWithNoChangesLeavesAtOnce() {
        val id = squat()
        openSquat(id)
        back()
        until("exercise:$id")
    }

    // SPEC:R129: the archive shows its Undo on the list, and Undo restores the exercise.
    @Test fun archiveShowsUndoAndUndoRestores() {
        val id = squat()
        openSquat(id)
        rule.onNodeWithTag("archive").performScrollTo().performClick()
        untilText("Archived Squat")
        until("archived:$id")
        tap("Undo")
        until("exercise:$id")
        assertFalse(runBlocking { store.byId(id)!!.archived })
    }

    // SPEC:R129: turning the phone keeps the Undo; only leaving the list ends it.
    @Test fun rotationKeepsTheUndo() {
        val id = squat()
        openSquat(id)
        rule.onNodeWithTag("archive").performScrollTo().performClick()
        untilText("Archived Squat")
        rule.activityRule.scenario.recreate()
        until("root:3")
        untilText("Archived Squat")
        tap("Undo")
        until("exercise:$id")
        assertFalse(runBlocking { store.byId(id)!!.archived })
    }

    // Process death in the editor, as Robolectric allows (AppShellTest's pattern): the draft comes back.
    @Test fun processDeathKeepsTheDraft() {
        openMore()
        tap("New exercise")
        until("kind:TIMED")
        rule.onNodeWithTag("kind:TIMED").performClick()
        rule.waitForIdle()
        nameBox().performTextInput("Farmer carry")
        rule.waitForIdle()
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
        until("field:name")
        nameBox().assertTextContains("Farmer carry")
        rule.onNode(hasText("Timed") and hasAnyAncestor(hasTestTag("field:kind"))).assertIsDisplayed()
        controller.pause().stop().destroy()
    }
}
