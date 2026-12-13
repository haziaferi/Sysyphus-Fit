package com.hazia.sisyphusfit.ui.routines

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hazia.sisyphusfit.TestContainerRule
import com.hazia.sisyphusfit.core.Module
import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.data.ExerciseStore
import com.hazia.sisyphusfit.data.RoutineStore
import com.hazia.sisyphusfit.data.SessionStore
import com.hazia.sisyphusfit.data.SetValues
import com.hazia.sisyphusfit.data.WallClock
import com.hazia.sisyphusfit.ui.theme.SisyphusTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The editor's route as a session's "Save as a routine" will open it (SPEC:R131): `RoutineEdit(fromSession = id)`.
 * Nothing in the app opens it yet (the plan's Question 3), so the route runs on its own here, on the app's stores.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w384dp-h756dp-xxhdpi")
class RoutineFromSessionTest {
    @get:Rule(order = 0) val container = TestContainerRule(chosen = setOf(Module.STRENGTH))
    @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()

    private val exercises by lazy { ExerciseStore({ container.db }, WallClock.System) }
    private val routines by lazy { RoutineStore({ container.db }, WallClock.System) }
    private val sessions by lazy { SessionStore({ container.db }, WallClock.System) }

    @Test fun aRoutineFromASessionKeepsItsNumbers() {
        val session = runBlocking {
            val squat = exercises.add("Squat", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH))
            val id = sessions.start().id
            repeat(3) { sessions.logSet(id, squat, SetValues(reps = 10, weightGrams = 40_000)) }
            id
        }
        var left = false
        rule.setContent {
            SisyphusTheme {
                RoutineEditorRoute(
                    viewModel(factory = RoutineEditorViewModel.factory(id = null, fromSession = session)),
                    viewModel(factory = RoutineListViewModel.Factory),
                    onLeave = { left = true },
                )
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("open:0").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("open:0").assertTextContains("3 × 10 · 40 kg")
        rule.onNode(hasText("Save") and hasClickAction()).performClick()
        // A plain flag lets no frame run while it is polled: wait for the write, then let the exit reach the route.
        rule.waitUntil(5_000) { runBlocking { routines.listed().first().isNotEmpty() } }
        rule.waitForIdle()
        assertTrue(left)
        val item = runBlocking { routines.listed().first().single().routine.items.single() }
        assertEquals(3, item.targetSets)
        assertEquals(10, item.targetReps)
        assertEquals(40_000L, item.targetWeightGrams)
    }
}
