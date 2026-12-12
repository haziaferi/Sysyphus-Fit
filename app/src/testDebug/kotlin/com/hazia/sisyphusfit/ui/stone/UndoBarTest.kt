package com.hazia.sisyphusfit.ui.stone

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hazia.sisyphusfit.ui.theme.SisyphusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** SPEC:R129: an archive offers Undo for 10 s, longer when Android's "Time to take action" asks. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w384dp-h756dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UndoBarTest {
    @get:Rule val rule = createComposeRule()

    private var undone by mutableIntStateOf(0)
    private var gone by mutableIntStateOf(0)
    private var shown by mutableStateOf(true)

    private fun show(millis: Long) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SisyphusTheme {
                if (shown) UndoBar("Archived Plank", onUndo = { undone++; shown = false }, onGone = { gone++; shown = false }, millis = millis)
            }
        }
        rule.mainClock.advanceTimeByFrame()
    }

    private fun barShown() = rule.onAllNodes(androidx.compose.ui.test.hasText("Archived Plank"), useUnmergedTree = true)
        .fetchSemanticsNodes().isNotEmpty()

    @Test
    fun undoLastsTenSecondsByDefault() {
        show(10_000)
        rule.mainClock.advanceTimeBy(9_900, ignoreFrameDuration = true)
        assertTrue("shown at 9.9 s", barShown())
        rule.mainClock.advanceTimeBy(200)
        assertTrue("gone after 10 s", !barShown())
        assertEquals(1, gone)
    }

    @Test
    fun undoFollowsALongerTimeToTakeAction() {
        show(30_000)
        rule.mainClock.advanceTimeBy(29_900, ignoreFrameDuration = true)
        assertTrue("shown at 29.9 s", barShown())
        rule.mainClock.advanceTimeBy(200)
        assertTrue("gone after 30 s", !barShown())
    }

    @Test
    fun undoCallsBackOnce() {
        show(10_000)
        rule.onNodeWithText("Undo").performClick()
        rule.mainClock.advanceTimeBy(20_000)
        assertEquals(1, undone)
        assertEquals(0, gone)
        assertTrue(!barShown())
    }

    // Review L2: a second archive with the same words gets its full time again.
    @Test
    fun aNewKeyStartsTheTimeAgain() {
        var key by mutableIntStateOf(1)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SisyphusTheme { if (shown) UndoBar("Archived Plank", onUndo = {}, onGone = { gone++; shown = false }, millis = 10_000, key = key) }
        }
        rule.mainClock.advanceTimeBy(9_000, ignoreFrameDuration = true)
        assertTrue("shown at 9 s", barShown())
        key = 2
        // With the clock held, a write from the test thread reaches the composition only once it is sent.
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        rule.mainClock.advanceTimeByFrame()
        assertEquals("gone calls right after the second archive", 0, gone)
        rule.mainClock.advanceTimeBy(9_000, ignoreFrameDuration = true)
        assertTrue("shown 9 s after the second archive (gone called $gone times)", barShown())
        rule.mainClock.advanceTimeBy(1_200)
        assertEquals(1, gone)
    }

    // TalkBack reads the message as it appears, without taking the focus.
    @Test
    fun theMessageIsAPoliteLiveRegion() {
        show(10_000)
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)).assertExists()
    }

    @Test
    fun theTimeIsNeverUnderTenSeconds() {
        assertTrue(undoMillis(ApplicationProvider.getApplicationContext()) >= 10_000)
    }
}
