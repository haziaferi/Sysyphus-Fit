package com.hazia.sisyphusfit.ui.exercises

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.ui.gallery.ExerciseSamples
import com.hazia.sisyphusfit.ui.theme.DensityMode
import com.hazia.sisyphusfit.ui.theme.SisyphusTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The exercise screens against the gates (SPEC:R52) and the editor's own rules (SPEC:R101, SPEC:R107, SPEC:R129). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w384dp-h756dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExerciseScreensGateTest {
    @get:Rule val rule = createComposeRule()

    private fun dp(px: Float) = with(rule.density) { px.toDp() }

    private fun nameBox() = rule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("field:name")))

    // SPEC:R107: at 384 dp and font size 1.0, every field of a new form starts within 46 dp of the first screen.
    @Test
    fun everyFieldOfANewFormStartsWithin46dp() {
        rule.setContent { SisyphusTheme { ExerciseEditorScreen(ExerciseSamples.newForm, ExerciseSamples.NoEvents) } }
        val scroll = rule.onNodeWithTag("editor-scroll").getUnclippedBoundsInRoot()
        listOf("name", "kind", "sided", "partial", "modules", "categories", "rest", "notes").forEach { f ->
            val top = rule.onNodeWithTag("field:$f", useUnmergedTree = true).getUnclippedBoundsInRoot().top
            assertTrue("$f starts at $top, the first screen ends at ${scroll.bottom}", top <= scroll.bottom + 46.dp)
        }
    }

    // SPEC:R53: a Save refused for its name moves focus to the name box, where TalkBack reads its error; an error already
    // showing when the screen opens leaves focus alone.
    @Test
    fun aNameErrorThatAppearsTakesFocusToTheBox() {
        var ui by mutableStateOf(ExerciseSamples.newForm.copy(name = "plank"))
        rule.setContent { SisyphusTheme { ExerciseEditorScreen(ui, ExerciseSamples.NoEvents) } }
        nameBox().assertIsNotFocused()
        ui = ui.copy(nameError = "You already have an exercise called Plank.")
        nameBox().assertIsFocused()
    }

    @Test
    fun anErrorShowingAtOpenLeavesFocusAlone() {
        rule.setContent {
            SisyphusTheme { ExerciseEditorScreen(ExerciseSamples.newForm.copy(nameError = "You already have an exercise called Plank."), ExerciseSamples.NoEvents) }
        }
        nameBox().assertIsNotFocused()
    }

    // SPEC:R129: Archive is the form's last control, at least 16 dp from the main bar's zone.
    @Test
    fun theArchivePillIsLastAndApart() {
        rule.setContent { SisyphusTheme { ExerciseEditorScreen(ExerciseSamples.loggedForm, ExerciseSamples.NoEvents) } }
        // To the very end of the form, where the gap under Archive shows.
        rule.onNodeWithTag("editor-scroll").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        val archive = rule.onNodeWithTag("archive", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val zone = rule.onNodeWithTag("piece:bottom-zone").getUnclippedBoundsInRoot()
        assertTrue("archive ends ${zone.top - archive.bottom} above the zone", zone.top - archive.bottom >= 16.dp)
        val scroll = rule.onNodeWithTag("editor-scroll").fetchSemanticsNode().boundsInRoot
        val archiveTop = with(rule.density) { archive.top.toPx() }
        val below = targets().filter { scroll.contains(it.boundsInRoot.center) && it.boundsInRoot.top > archiveTop + 1f }
        assertTrue("controls after Archive: ${below.map { it.name() }}", below.isEmpty())
    }

    // SPEC:R101: the partial-reps switch is for Dynamic exercises only.
    @Test
    fun isometricShowsNoPartialRepsSwitch() {
        var ui by mutableStateOf(ExerciseSamples.newForm.copy(kind = ExerciseKind.DYNAMIC))
        rule.setContent { SisyphusTheme { ExerciseEditorScreen(ui, ExerciseSamples.NoEvents) } }
        rule.onNodeWithTag("field:partial", useUnmergedTree = true).assertExists()
        ui = ui.copy(kind = ExerciseKind.ISOMETRIC, showPartialReps = false)
        rule.waitForIdle()
        rule.onNodeWithTag("field:partial", useUnmergedTree = true).assertDoesNotExist()
    }

    // SPEC:R101: the question names the change it asks about, and TalkBack hears what "Change" does. TalkBack announces
    // the question as the sheet opens (its pane title) and finds it by heading.
    @Test
    fun theConfirmQuestionNamesTheChange() {
        val type = EditorSheet.Confirm("Squat", 20, PendingChange.Kind(ExerciseKind.TIMED))
        var ui by mutableStateOf(ExerciseSamples.loggedForm.copy(sheet = type))
        rule.setContent { SisyphusTheme { ExerciseEditorScreen(ui, ExerciseSamples.NoEvents) } }
        rule.mainClock.advanceTimeBy(1_000)
        val question = "Squat has 20 logged sets. Change it to Timed?"
        rule.onNode(hasText(question) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, question)).assertExists()
        rule.onNodeWithText("Logged sets keep their numbers; the comparison skips them.").assertExists()
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Change Squat to Timed"))).assertExists()
        ui = ui.copy(sheet = type.copy(change = PendingChange.Sided(true)))
        rule.onNodeWithText("Squat has 20 logged sets. Change it to counted per side?").assertExists()
        ui = ui.copy(sheet = type.copy(count = 1, change = PendingChange.Sided(false)))
        rule.onNodeWithText("Squat has 1 logged set. Change it to one count for both sides?").assertExists()
    }

    // Review L3: a rest length outside the seven, from a backup, ticks none of them.
    @Test
    fun anUnlistedRestTicksNone() {
        rule.setContent { SisyphusTheme { ExerciseEditorScreen(ExerciseSamples.loggedForm.copy(restSeconds = 45, sheet = EditorSheet.Rest), ExerciseSamples.NoEvents) } }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).fetchSemanticsNodes()
            .let { assertTrue("ticked: ${it.map { n -> n.name() }}", it.isEmpty()) }
        rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false)).fetchSemanticsNodes()
            .let { assertTrue("the seven are there: ${it.size}", it.size == 7) }
    }

    // Review L5: "Bring it back" says which exercise it brings back.
    @Test
    fun anArchivedRowSaysWhatItBringsBack() {
        rule.setContent { SisyphusTheme { ExerciseSamples.Page(ExerciseSamples.Pages.indexOf("List")) } }
        rule.onNodeWithTag("exercise-list").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Bring back Dip"))).assertExists()
    }

    /**
     * SPEC:R52 G1-G4 on every screen and sheet, at every scroll position (review M3, 2026-11-27): no two texts overlap,
     * nothing wider than the screen, targets of 42 dp, 5 dp apart, none nested.
     */
    private fun gates(density: DensityMode, scale: Float) {
        RuntimeEnvironment.setFontScale(scale)
        var page by mutableStateOf(0)
        rule.setContent { SisyphusTheme(density) { ExerciseSamples.Page(page) } }
        val width = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        var scrolled = 0
        for (p in ExerciseSamples.Pages.indices) {
            page = p
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(1_000)
            val where = "${ExerciseSamples.Pages[p]} at ${density.name} $scale"
            check("$where, top", width)
            val sheet = targets().any { it.inSheet() }
            // The sheet's own body when one is open, else the screen's; each scrolled through, then back to the top.
            scrollers().filter { it.inSheet() == sheet }.forEach { s ->
                var step = 0
                while (step < 40) {
                    val node = byId(s.id)
                    val range = node.config[SemanticsProperties.VerticalScrollAxisRange]
                    if (range.value() >= range.maxValue() - 0.5f) break
                    rule.onNode(SemanticsMatcher("id ${s.id}") { it.id == s.id }).performSemanticsAction(SemanticsActions.ScrollBy) {
                        it(0f, node.boundsInRoot.height * 0.6f)
                    }
                    rule.waitForIdle()
                    step++
                    scrolled++
                    check("$where, scrolled $step", width)
                }
                rule.onNode(SemanticsMatcher("id ${s.id}") { it.id == s.id }).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -1e7f) }
                rule.waitForIdle()
            }
        }
        // Every form outgrows the screen, so the gate must have scrolled; a run that never did checked only the tops.
        assertTrue("never scrolled", scrolled > 0)
    }

    private fun check(where: String, width: Float) {
        val all = targets()
        val inSheet = all.filter { it.inSheet() }
        val checked = if (inSheet.isNotEmpty()) inSheet else all
        assertTrue("$where: no targets", checked.isNotEmpty())
        checked.forEach { n ->
            assertTrue("$where: ${n.name()} wider than the screen", n.boundsInRoot.left >= -0.5f && n.boundsInRoot.right <= width + 0.5f)
            // Size is checked on targets whole in view; one cut by the scroll's edge is checked at another step.
            val r = n.touchBoundsInRoot
            if (n.seen() == r) {
                assertTrue("$where: ${n.name()} is ${dp(r.width)} x ${dp(r.height)}", dp(r.width) >= 42.dp && dp(r.height) >= 42.dp)
            }
        }
        val seen = checked.mapNotNull { n -> n.seen()?.let { n to it } }
        for ((a, ra) in seen) for ((b, rb) in seen) {
            if (a.id >= b.id) continue
            val gap = gap(ra, rb)
            assertTrue("$where: ${a.name()} and ${b.name()} are ${dp(gap)} apart", dp(gap) >= 5.dp - 0.5.dp)
        }
        // G1: texts in view never cross each other (an empty box's hint shares its place with the empty text only).
        val texts = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .filter { SemanticsProperties.EditableText !in it.config }
            // Words under a cleared node are never read or seen as text of their own (the chip's unseen width label).
            .filter { n -> n.ancestry().drop(1).none { it.config.isClearingSemantics } }
            .filter { if (inSheet.isNotEmpty()) it.inSheet() else true }
            .mapNotNull { n -> n.clipped(n.boundsInRoot)?.let { n to it } }
        assertTrue("$where: no text found", texts.size >= 2)
        for ((a, ra) in texts) for ((b, rb) in texts) {
            if (a.id >= b.id || a.ancestry().any { it.id == b.id } || b.ancestry().any { it.id == a.id }) continue
            val o = ra.intersect(rb)
            assertTrue("$where: \"${a.name()}\" overlaps \"${b.name()}\"", o.width <= 1f || o.height <= 1f)
        }
    }

    private fun scrollers() =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes()

    private fun byId(id: Int) = rule.onNode(SemanticsMatcher("id $id") { it.id == id }).fetchSemanticsNode()

    @Test @Config(sdk = [36], qualifiers = "w384dp-h756dp-xxhdpi") fun gatesBalanced384At1() = gates(DensityMode.Balanced, 1f)
    @Test @Config(sdk = [36], qualifiers = "w384dp-h756dp-xxhdpi") fun gatesCompact384At1() = gates(DensityMode.Compact, 1f)
    @Test @Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi") fun gatesBalanced360At2() = gates(DensityMode.Balanced, 2f)
    @Test @Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi") fun gatesCompact360At2() = gates(DensityMode.Compact, 2f)

    private fun targets(): List<SemanticsNode> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
            .filter { it.config.getOrNull(SemanticsProperties.TestTag) != "scrim" }
            // The tab bar is its own decided piece (SPEC:R82): its tabs meet edge to edge, and it is gated with it.
            .filter { !it.within("tabbar") }

    private fun SemanticsNode.inSheet(): Boolean = ancestry().any { SemanticsProperties.PaneTitle in it.config }

    /** The part of the target a finger can reach: its touch area cut to every scrolling body it sits in; null if hidden. */
    private fun SemanticsNode.seen(): Rect? = clipped(touchBoundsInRoot)

    private fun SemanticsNode.clipped(rect: Rect): Rect? {
        var r = rect
        ancestry().drop(1).filter { SemanticsProperties.VerticalScrollAxisRange in it.config }.forEach { s ->
            if (!r.overlaps(s.boundsInRoot)) return null
            r = r.intersect(s.boundsInRoot)
        }
        return r.takeIf { it.height > 1f && it.width > 1f }
    }

    private fun SemanticsNode.within(tag: String): Boolean = ancestry().any { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

    private fun SemanticsNode.ancestry(): Sequence<SemanticsNode> = generateSequence(this) { it.parent }

    private fun gap(a: Rect, b: Rect): Float {
        val dx = maxOf(0f, b.left - a.right, a.left - b.right)
        val dy = maxOf(0f, b.top - a.bottom, a.top - b.bottom)
        return maxOf(dx, dy)
    }

    private fun SemanticsNode.name(): String =
        config.getOrNull(SemanticsProperties.Text)?.joinToString()
            ?: config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            ?: config.getOrNull(SemanticsProperties.TestTag)
            ?: "node $id"
}
