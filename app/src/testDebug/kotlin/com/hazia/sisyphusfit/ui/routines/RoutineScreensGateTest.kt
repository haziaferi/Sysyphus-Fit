package com.hazia.sisyphusfit.ui.routines

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hazia.sisyphusfit.data.RoutineItem
import com.hazia.sisyphusfit.ui.ScreenGates
import com.hazia.sisyphusfit.ui.gallery.RoutineSamples
import com.hazia.sisyphusfit.ui.theme.DensityMode
import com.hazia.sisyphusfit.ui.theme.SisyphusTheme
import com.hazia.sisyphusfit.ui.theme.Tokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The routine screens against the gates (SPEC:R52) and their own rules (SPEC:R129, SPEC:R130, SPEC:R132, SPEC:R133). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w384dp-h756dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RoutineScreensGateTest {
    @get:Rule val rule = createComposeRule()
    private val gates by lazy { ScreenGates(rule) }

    private fun page(name: String) {
        rule.setContent { SisyphusTheme { RoutineSamples.Page(RoutineSamples.Pages.indexOf(name)) } }
        rule.mainClock.advanceTimeBy(1_000)
    }

    private fun editor(ui: RoutineEditorUi, events: RoutineEditorEvents = RoutineSamples.NoEvents) {
        rule.setContent { SisyphusTheme { RoutineEditorScreen(ui, events) } }
        rule.mainClock.advanceTimeBy(1_000)
    }

    /** Every event the editor sends, as one line each. */
    private class Heard : RoutineEditorEvents by RoutineSamples.NoEvents {
        val said = mutableListOf<String>()
        var last: RoutineItem? = null
        override fun open(index: Int) { said += "open $index" }
        override fun remove(index: Int) { said += "remove $index" }
        override fun item(index: Int, item: RoutineItem) { said += "item $index"; last = item }
        override fun chooseRest(on: Boolean) { said += "rest $on" }
        override fun addExercise() { said += "add" }
    }

    // SPEC:R132: the seven toggles sit on one line at 360 dp and font size 2.0.
    @Test @Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi")
    fun theDaysSitOnOneLine() {
        RuntimeEnvironment.setFontScale(2f)
        page("Legs")
        val tops = (0..6).map { rule.onNodeWithTag("day:$it").getUnclippedBoundsInRoot().top }
        assertTrue("tops $tops", tops.all { (it - tops[0]).value in -1f..1f })
        rule.onNodeWithText("On these days it shows on Start.").assertExists()
    }

    // SPEC:R129: Archive is the form's last control, at least 16 dp from the main bar's zone.
    @Test
    fun theArchivePillIsLastAndApart() {
        page("Legs")
        rule.onNodeWithTag("routine-editor").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        val archive = rule.onNodeWithTag("archive", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val zone = rule.onNodeWithTag("piece:bottom-zone").getUnclippedBoundsInRoot()
        assertTrue("archive ends ${zone.top - archive.bottom} above the zone", zone.top - archive.bottom >= 16.dp)
        val scroll = rule.onNodeWithTag("routine-editor").fetchSemanticsNode().boundsInRoot
        val archiveTop = with(rule.density) { archive.top.toPx() }
        val below = gates.targets().filter { scroll.contains(it.boundsInRoot.center) && it.boundsInRoot.top > archiveTop + 1f }
        assertTrue("controls after Archive: ${below.size}", below.isEmpty())
    }

    @Test
    fun aNewRoutineHasNoArchive() {
        page("From session")
        rule.onNodeWithTag("archive", useUnmergedTree = true).assertDoesNotExist()
    }

    // A row is as tall as what it holds and its padding, or the row height when that is more (R65).
    @Test
    fun noRowTallerThanItsContent() {
        var name by mutableStateOf("List")
        rule.setContent { SisyphusTheme { RoutineSamples.Page(RoutineSamples.Pages.indexOf(name)) } }
        val padY = Tokens.Space.Balanced.padY
        val row = Tokens.Size.Balanced.row
        fun checkRows(prefix: String) {
            val rows = rule.onAllNodes(SemanticsMatcher("tag $prefix") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true }, useUnmergedTree = true)
                .fetchSemanticsNodes()
            assertTrue("no $prefix rows", rows.isNotEmpty())
            rows.forEach { r ->
                val texts = r.descendants().filter { SemanticsProperties.Text in it.config }.map { it.boundsInRoot }
                val content = texts.reduce { a, b -> a.union(b) }
                val height = gates.dp(r.boundsInRoot.height)
                val allowed = maxOf(row, gates.dp(content.height) + padY * 2) + 1.dp
                assertTrue("${r.config.getOrNull(SemanticsProperties.TestTag)} is $height, allowed $allowed", height <= allowed)
            }
        }
        checkRows("routine:")
        name = "Legs"
        rule.waitForIdle()
        checkRows("item:")
    }

    // SPEC:R132: an unnamed routine's title, its first two exercises and how many more, keeps to two lines at 360 dp
    // and font size 2.0, on More and as the editor's title.
    @Test @Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi")
    fun anUnnamedTitleTakesOneOrTwoLines() {
        RuntimeEnvironment.setFontScale(2f)
        var name by mutableStateOf("List")
        rule.setContent { SisyphusTheme { RoutineSamples.Page(RoutineSamples.Pages.indexOf(name)) } }
        fun lines() = rule.onAllNodes(hasText("Squat, Plank and 1 more"), useUnmergedTree = true).fetchSemanticsNodes().map { n ->
            val results = mutableListOf<TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            results.first().lineCount
        }
        assertTrue("on More: ${lines()}", lines().isNotEmpty() && lines().all { it <= 2 })
        name = "Unnamed"
        rule.waitForIdle()
        assertTrue("as the title: ${lines()}", lines().isNotEmpty() && lines().all { it <= 2 })
    }

    // SPEC:R130: empty, the section says so above "New routine" (R51).
    @Test
    fun anEmptyListSaysSo() {
        page("Empty")
        val nothing = rule.onNodeWithText("Nothing here.").getUnclippedBoundsInRoot()
        val new = rule.onNodeWithText("New routine").getUnclippedBoundsInRoot()
        assertTrue(nothing.bottom <= new.top)
    }

    // SPEC:R130: each row starts its routine by "Start", named for TalkBack; archived ones offer "Bring it back".
    @Test
    fun rowsSayWhatTheyStartAndBringBack() {
        page("Archived")
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Start Legs"))).assertExists()
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Start Squat, Plank and 1 more"))).assertExists()
        rule.onNodeWithTag("more-scroll").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Bring back Upper body"))).assertExists()
        rule.onNodeWithText("3 exercises · Mon · Thu", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("1 exercise · Tue", useUnmergedTree = true).assertExists()
    }

    // SPEC:R132: the name is optional, and says so.
    @Test
    fun theNameSaysItIsOptional() {
        page("New")
        rule.onNodeWithText("Name (optional; else its exercises)", useUnmergedTree = true).assertExists()
    }

    // SPEC:R53: a Save refused for its name moves focus to the name box; one showing at open leaves focus alone.
    @Test
    fun aNameErrorThatAppearsTakesFocusToTheBox() {
        var ui by mutableStateOf(RoutineSamples.fromSession.copy(name = "legs"))
        rule.setContent { SisyphusTheme { RoutineEditorScreen(ui, RoutineSamples.NoEvents) } }
        val box = rule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("field:name")))
        box.assertIsNotFocused()
        ui = ui.copy(nameError = "You already have a routine called Legs.")
        box.assertIsFocused()
    }

    // SPEC:R132: saved with no exercise, the form says why, read by TalkBack as it appears.
    @Test
    fun noExerciseSaysWhy() {
        page("No exercise")
        rule.onNode(hasText("Add an exercise first.") and SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertExists()
    }

    // SPEC:R132: a row opens its values; "×" takes it out; the handle moves it; the foot row adds one.
    @Test
    fun theRowsDoWhatTheySay() {
        val heard = Heard()
        editor(RoutineSamples.legs, heard)
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Remove Lunge"))).performClick()
        rule.onNodeWithTag("open:1").performClick()
        rule.onNodeWithText("Add an exercise").performClick()
        assertEquals(listOf("remove 1", "open 1", "add"), heard.said)
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Move Squat"))).assertExists()
    }

    // SPEC:R133: Dynamic asks reps and weight; sets unset reads "—"; the rest row names the exercise's own length.
    @Test
    fun theDynamicSheetAsksRepsAndWeight() {
        val unset = RoutineSamples.fromSession.copy(
            items = RoutineSamples.fromSession.items.mapIndexed { i, e -> if (i == 0) e.copy(item = e.item.copy(targetSets = 0)) else e },
            sheet = RoutineSheet.Item(0, RoutineSamples.OWN_REST),
        )
        editor(unset)
        rule.onNode(hasText("Squat") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
        rule.onNodeWithText("—", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Reps", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Weight (kg)", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Seconds", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("Exercise's own (60 s)", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("60 s", useUnmergedTree = true).assertExists()
    }

    @Test
    fun theIsometricSheetAsksSeconds() {
        page("Sheet Isometric")
        rule.onNodeWithText("Seconds", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Reps", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("Exercise's own (60 s)", useUnmergedTree = true).assertExists()
    }

    // R133: a sided exercise's measure is per side, as its line reads.
    @Test
    fun aSidedSheetSaysPerSide() {
        page("Sheet sided")
        rule.onNodeWithText("Reps per side", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Exercise's own", useUnmergedTree = true).assertExists()
    }

    // SPEC:R133: the sets stepper never goes under unset, and the typed values reach the item.
    @Test
    fun theSheetChangesTheItem() {
        val heard = Heard()
        editor(RoutineSamples.fromSession.copy(sheet = RoutineSheet.Item(0, RoutineSamples.OWN_REST)), heard)
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Increase sets"))).performClick()
        assertEquals(4, heard.last?.targetSets)
        val weight = rule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("field:weight")))
        weight.performTextReplacement("42.5")
        assertEquals(42_500L, heard.last?.targetWeightGrams)
        // What R68 does not take is refused, and the value stays.
        weight.performTextReplacement("42.555")
        assertEquals(42_500L, heard.last?.targetWeightGrams)
        weight.performTextReplacement("")
        assertEquals(null, heard.last?.targetWeightGrams)
        rule.onNodeWithTag("field:rest").performClick()
        assertEquals("rest true", heard.said.last())
    }

    @Test
    fun setsStopAtUnset() {
        val heard = Heard()
        val zero = RoutineSamples.fromSession.items.mapIndexed { i, e -> if (i == 0) e.copy(item = e.item.copy(targetSets = 0)) else e }
        editor(RoutineSamples.fromSession.copy(items = zero, sheet = RoutineSheet.Item(0, null)), heard)
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Decrease sets"))).performClick()
        assertEquals(0, heard.last?.targetSets ?: 0)
    }

    // SPEC:R133 and SPEC:R108: the rest list's seven choices, the item's own ticked; a pick sets it and goes back.
    @Test
    fun theRestListHasItsSevenChoices() {
        val heard = Heard()
        editor(RoutineSamples.fromSession.copy(sheet = RoutineSheet.Item(0, RoutineSamples.OWN_REST, choosingRest = true)), heard)
        val options = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).fetchSemanticsNodes()
        assertEquals(7, options.size)
        listOf("Exercise's own", "None", "30 s", "60 s", "90 s", "2 min", "3 min").forEach { rule.onNodeWithText(it, useUnmergedTree = true).assertExists() }
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true) and hasText("60 s")).assertExists()
        rule.onNodeWithText("None").performClick()
        assertEquals(0, heard.last?.restSeconds)
        assertEquals("rest false", heard.said.last())
    }

    private fun gates(density: DensityMode, scale: Float) {
        RuntimeEnvironment.setFontScale(scale)
        var page by mutableIntStateOf(0)
        rule.setContent { SisyphusTheme(density) { RoutineSamples.Page(page) } }
        gates.walk(RoutineSamples.Pages, { page = it }, "${density.name} $scale")
    }

    @Test @Config(sdk = [36], qualifiers = "w384dp-h756dp-xxhdpi") fun gatesBalanced384At1() = gates(DensityMode.Balanced, 1f)
    @Test @Config(sdk = [36], qualifiers = "w384dp-h756dp-xxhdpi") fun gatesCompact384At1() = gates(DensityMode.Compact, 1f)
    @Test @Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi") fun gatesBalanced360At2() = gates(DensityMode.Balanced, 2f)
    @Test @Config(sdk = [36], qualifiers = "w360dp-h740dp-xxhdpi") fun gatesCompact360At2() = gates(DensityMode.Compact, 2f)

    private fun SemanticsNode.descendants(): Sequence<SemanticsNode> = children.asSequence().flatMap { sequenceOf(it) + it.descendants() }

    private fun Rect.union(o: Rect) = Rect(minOf(left, o.left), minOf(top, o.top), maxOf(right, o.right), maxOf(bottom, o.bottom))
}
