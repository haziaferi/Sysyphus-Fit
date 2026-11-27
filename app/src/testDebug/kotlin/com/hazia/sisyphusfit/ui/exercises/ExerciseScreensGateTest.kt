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
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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

    // SPEC:R52 G2-G4 on every screen and sheet: nothing wider than the screen, targets of 42 dp, 5 dp apart, none nested.
    private fun gates(density: DensityMode, scale: Float) {
        RuntimeEnvironment.setFontScale(scale)
        var page by mutableStateOf(0)
        rule.setContent { SisyphusTheme(density) { ExerciseSamples.Page(page) } }
        val width = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        for (p in ExerciseSamples.Pages.indices) {
            page = p
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(1_000)
            val where = "${ExerciseSamples.Pages[p]} at ${density.name} $scale"
            val all = targets()
            val inSheet = all.filter { it.inSheet() }
            val checked = if (inSheet.isNotEmpty()) inSheet else all
            assertTrue("$where: no targets", checked.isNotEmpty())
            checked.forEach { n ->
                assertTrue("$where: ${n.name()} wider than the screen", n.boundsInRoot.left >= -0.5f && n.boundsInRoot.right <= width + 0.5f)
                // Size is checked on targets whole in view; one cut by the scroll's edge is checked when scrolled to.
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
        }
    }

    @Test @Config(sdk = [36], qualifiers = "w384dp-h756dp-xxhdpi") fun gatesBalanced384At1() = gates(DensityMode.Balanced, 1f)
    @Test @Config(sdk = [36], qualifiers = "w384dp-h756dp-xxhdpi") fun gatesCompact384At1() = gates(DensityMode.Compact, 1f)
    @Test @Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi") fun gatesBalanced360At2() = gates(DensityMode.Balanced, 2f)
    @Test @Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi") fun gatesCompact360At2() = gates(DensityMode.Compact, 2f)

    private fun targets(): List<SemanticsNode> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
            .filter { it.config.getOrNull(SemanticsProperties.TestTag) != "scrim" }
            // The tab bar is its own decided piece (SPEC:R82): its tabs meet edge to edge, and it is gated with it.
            .filter { !it.within("tabbar") }

    private fun SemanticsNode.inSheet(): Boolean = ancestry().any { it.config.getOrNull(SemanticsProperties.PaneTitle) == "Sheet" }

    /** The part of the target a finger can reach: its touch area cut to every scrolling body it sits in; null if hidden. */
    private fun SemanticsNode.seen(): Rect? {
        var r = touchBoundsInRoot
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
