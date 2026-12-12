package com.hazia.sisyphusfit.ui.stone

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hazia.sisyphusfit.ui.gallery.PieceSamples
import com.hazia.sisyphusfit.ui.theme.DensityMode
import com.hazia.sisyphusfit.ui.theme.SisyphusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
// Tall enough to hold every sample: a piece past the screen's bottom has its touch area clipped, which reads as nested.
@Config(sdk = [36], qualifiers = "w384dp-h2400dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PiecesTest {
    @get:Rule val rule = createComposeRule()

    private fun DpRect.h() = bottom - top
    private fun DpRect.w() = right - left

    private fun SemanticsNode.name(): String =
        config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString()
            ?: config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.joinToString()
            ?: "node $id"

    // SPEC:R50: touch areas at least 42 dp; the pieces use size.hit (48 / 44).
    @Test
    fun everyPressableIsAtLeast42dp() {
        rule.setContent { SisyphusTheme { PieceSamples() } }
        val pressable = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
        assertTrue("pieces found: ${pressable.size}", pressable.size >= 10)
        pressable.forEach { n: SemanticsNode ->
            val r: Rect = n.touchBoundsInRoot
            val (w, h) = with(rule.density) { r.width.toDp() to r.height.toDp() }
            assertTrue("${n.config.getOrNull(SemanticsActions.OnClick)?.label ?: n.id} is $w x $h", w >= 42.dp && h >= 42.dp)
        }
    }

    // SPEC:R50 step 1: segmented choices take size.hit (48 / 44), not the mockups' 44 at both densities.
    @Test
    fun segmentsTakeTheTouchTarget() {
        rule.setContent { SisyphusTheme { Segmented(listOf("Balanced", "Compact"), 0, {}) } }
        rule.onAllNodes(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.TestTag, "piece:segment"))
            .fetchSemanticsNodes().forEach {
                val h = with(rule.density) { it.boundsInRoot.height.toDp() }
                assertTrue("segment $h", h >= 48.dp - 0.5.dp)
            }
    }

    // SPEC:R52 G3: touch targets at least 5 dp apart, none inside another; SPEC:R127: each one can take the focus.
    @Test
    fun noTouchTargetInsideAnother() {
        rule.setContent { SisyphusTheme { PieceSamples() } }
        val targets = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
        targets.forEach { n -> assertTrue("node ${n.id} takes the focus", n.config.getOrNull(SemanticsActions.RequestFocus) != null) }
        for (a in targets) for (b in targets) {
            if (a.id == b.id) continue
            val inside = a.touchBoundsInRoot.let { r -> b.touchBoundsInRoot.let { r.left <= it.left && r.top <= it.top && r.right >= it.right && r.bottom >= it.bottom } }
            assertTrue("${b.name()} ${b.touchBoundsInRoot} lies inside ${a.name()} ${a.touchBoundsInRoot}", !inside)
        }
    }

    @Test
    fun compactPressablesAreAtLeast42dp() {
        rule.setContent { SisyphusTheme(DensityMode.Compact) { PieceSamples() } }
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes().forEach { n ->
            val (w, h) = with(rule.density) { n.touchBoundsInRoot.width.toDp() to n.touchBoundsInRoot.height.toDp() }
            assertTrue("node ${n.id} is $w x $h", w >= 42.dp && h >= 42.dp)
        }
    }

    // SPEC:R56: the main bar may wrap to two lines; it never cuts its label.
    @Test
    fun mainBarWrapsAtFontScale2() {
        RuntimeEnvironment.setFontScale(2f)
        rule.setContent { SisyphusTheme { MainBar("Done · set 2 of 3, then rest", onClick = {}, modifier = Modifier.width(300.dp)) } }
        val text = rule.onNodeWithText("Done · set 2 of 3, then rest", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("two lines: ${text.h()}", text.h() > 40.dp)
    }

    // SPEC:R73, SPEC:R56: the title may end in "…"; the clock and Finish never shorten.
    @Test
    fun headerKeepsClockAndFinishAtFontScale2() {
        RuntimeEnvironment.setFontScale(2f)
        rule.setContent {
            SisyphusTheme { HeaderRow("Tuesday morning, upper body and a long walk", clock = "12:40", onBack = {}, onFinish = {}) }
        }
        val clock = rule.onNodeWithText("12:40", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val finish = rule.onNodeWithText("Finish", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val root = rule.onNodeWithTag("header").getUnclippedBoundsInRoot()
        assertTrue("clock fully inside", clock.right <= finish.left && clock.w() > 30.dp)
        assertTrue("finish inside the header", finish.right <= root.right)
    }

    @Test
    fun headerTitleShowsInFullOnATap() {
        RuntimeEnvironment.setFontScale(2f)
        rule.setContent { SisyphusTheme { HeaderRow("Tuesday morning, upper body and a long walk", clock = "12:40", onBack = {}, onFinish = {}) } }
        val before = rule.onNodeWithTag("header-title", useUnmergedTree = true).getUnclippedBoundsInRoot().h()
        rule.onNodeWithTag("header-title", useUnmergedTree = true).performClick()
        val after = rule.onNodeWithTag("header-title", useUnmergedTree = true).getUnclippedBoundsInRoot().h()
        assertTrue("$before -> $after", after > before)
    }

    // SPEC:R56: the value shrinks to fit between the steppers, not below its role's compact size (35 sp), then its unit moves under it.
    @Test
    fun stepperValueShrinksThenUnitMovesUnder() {
        RuntimeEnvironment.setFontScale(2f)
        rule.setContent {
            SisyphusTheme { Stepper("142.25", "kg", onMinus = {}, onPlus = {}, onTapValue = {}, modifier = Modifier.width(300.dp)) }
        }
        val value = rule.onNodeWithTag("stepper-value", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val unit = rule.onNodeWithTag("stepper-unit", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("unit under the value: unit.top ${unit.top} >= value.bottom ${value.bottom}", unit.top >= value.bottom - 1.dp)
    }

    // Found by compose_check.py: the decided chip is SPEC:R78's (".cmp .chipv": 28 high, a 13 dp icon), not the older 32.
    @Test
    fun chipIsTheDecidedChip() {
        rule.setContent { SisyphusTheme { Chip("Training frequency", onClick = {}) } }
        val chip = rule.onNodeWithTag("piece:chip", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(28f, chip.h().value, 0.5f)
    }

    // SPEC:R60: the eyebrow role is set in capitals, tracked 0.08 em, in ink.secondary (".eyebrow" in the mockups).
    @Test
    fun eyebrowIsInCapitals() {
        rule.setContent { SisyphusTheme { Eyebrow("Modules") } }
        rule.onNodeWithText("MODULES").assertExists()
    }

    // Found in the 2.0 golden: "partials" broke inside the word ("partial / s") beside a narrow value in its 48 dp box.
    @Test
    @Config(sdk = [36], qualifiers = "w384dp-h2400dp-xhdpi")
    fun stepperUnitNeverBreaksInsideAWord() {
        RuntimeEnvironment.setFontScale(2f)
        rule.setContent {
            SisyphusTheme { Stepper("0", "partials", onMinus = {}, onPlus = {}, onTapValue = {}, small = true, modifier = Modifier.width(352.dp)) }
        }
        val unit = rule.onNodeWithTag("stepper-unit", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("one line: ${unit.h()}", unit.h() < 50.dp)
    }

    private fun chipKeepsItsWidth(scale: Float) {
        RuntimeEnvironment.setFontScale(scale)
        var picked by mutableStateOf(false)
        rule.setContent { SisyphusTheme { ChoiceChip("Mobility and balance", picked, onToggle = { picked = !picked }) } }
        val before = rule.onNodeWithTag("piece:choice-chip", useUnmergedTree = true).getUnclippedBoundsInRoot()
        rule.onNodeWithText("Mobility and balance").performClick()
        rule.waitForIdle()
        assertTrue("picked", picked)
        val after = rule.onNodeWithTag("piece:choice-chip", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals("width at $scale", before.w().value, after.w().value, 0.5f)
        assertEquals("height at $scale", before.h().value, after.h().value, 0.5f)
    }

    // SPEC:R105: a chip reserves the width of its picked (500) label, so picking changes no size.
    @Test fun aChipKeepsItsWidthWhenPicked() = chipKeepsItsWidth(1f)

    @Test fun aChipKeepsItsWidthWhenPickedAtFontSize2() = chipKeepsItsWidth(2f)

    // SPEC:R105: picking or unpicking a module chip at 360 dp and font size 2.0 moves no chip.
    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h2400dp-xhdpi")
    fun pickingAChipMovesNoOtherChip() {
        RuntimeEnvironment.setFontScale(2f)
        val names = listOf("Daily movement", "Strength", "Stamina", "Mobility and balance", "Body measures")
        val picked = mutableStateListOf<String>()
        rule.setContent {
            SisyphusTheme {
                ChipRow(Modifier.width(328.dp)) {
                    names.forEach { n -> ChoiceChip(n, n in picked, onToggle = { if (n in picked) picked.remove(n) else picked.add(n) }) }
                }
            }
        }
        fun bounds() = rule.onAllNodes(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.TestTag, "piece:choice-chip"), useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot }
        val start = bounds()
        assertEquals(5, start.size)
        names.forEach { n ->
            rule.onNodeWithText(n).performClick()
            rule.waitForIdle()
            assertEquals("after picking $n", start, bounds())
        }
        names.forEach { n ->
            rule.onNodeWithText(n).performClick()
            rule.waitForIdle()
            assertEquals("after unpicking $n", start, bounds())
        }
    }

    // SPEC:R109: a five-line note shows whole, no scrolling inside the box.
    @Test
    @Config(sdk = [36], qualifiers = "w384dp-h2400dp-xhdpi")
    fun aGrowingBoxShowsFiveLinesWhole() {
        rule.setContent {
            SisyphusTheme { TextBox("One\nTwo\nThree\nFour\nFive", {}, label = "Notes", hint = "Cues", singleLine = false) }
        }
        val box = rule.onNodeWithTag("piece:text-box", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("five lines of 24 dp: ${box.h()}", box.h() >= (5 * 24).dp)
    }

    // SPEC:R53: an error has a cue besides colour, and is read with the box.
    @Test
    fun aTextBoxErrorShowsUnderIt() {
        rule.setContent { SisyphusTheme { TextBox("", {}, label = "Name", hint = "Its name", error = "Give it a name.") } }
        val box = rule.onNodeWithTag("piece:text-box", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val error = rule.onNodeWithTag("piece:text-box-error", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("under the box", error.top >= box.bottom)
        // Read once, with the box (review L1): the field carries the error and its label; the visible words are not read again.
        rule.onNode(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Error, "Give it a name.")).assertExists()
        // The merged tree is what TalkBack reads; the unmerged one still lists words under a cleared node.
        rule.onAllNodes(androidx.compose.ui.test.hasText("Give it a name.") or androidx.compose.ui.test.hasText("Name"))
            .fetchSemanticsNodes().let { assertEquals("read twice: ${it.map { n -> n.config }}", 0, it.size) }
    }

    // Review M4: a chip that opens a sheet is read as a button with its action, not as a ticked checkbox.
    @Test
    fun aChipThatOpensIsReadAsAButton() {
        rule.setContent { SisyphusTheme { ChoiceChip("legs", picked = true, onToggle = {}, opens = "edit categories") } }
        val chip = rule.onNodeWithText("legs").fetchSemanticsNode().config
        assertEquals(androidx.compose.ui.semantics.Role.Button, chip.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Role))
        assertEquals(null, chip.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ToggleableState))
        assertEquals("edit categories", chip.getOrNull(SemanticsActions.OnClick)?.label)
        // The unseen label that holds the picked width is never read.
        assertEquals(listOf("legs"), chip.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.map { it.text })
    }

    // SPEC:R108: a value row reads its label and value; the option list picks with a tap.
    @Test
    fun aValueRowAndAnOptionListPick() {
        var picked by mutableStateOf(0)
        rule.setContent {
            SisyphusTheme {
                androidx.compose.foundation.layout.Column {
                    ValueRow("Default rest", listOf("Default", "None", "60 s")[picked], onClick = {})
                    OptionList(listOf("Default", "None", "60 s"), picked, onPick = { picked = it })
                }
            }
        }
        rule.onNodeWithText("60 s").performClick()
        rule.waitForIdle()
        assertEquals(2, picked)
        rule.onNode(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Selected, true)).assertExists()
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes().forEach { n ->
            val h = with(rule.density) { n.touchBoundsInRoot.height.toDp() }
            assertTrue("row $h", h >= 42.dp)
        }
    }

    @Test
    fun stepperUnitBesideValueWhenItFits() {
        rule.setContent { SisyphusTheme { Stepper("60", "kg", onMinus = {}, onPlus = {}, onTapValue = {}) } }
        val value = rule.onNodeWithTag("stepper-value", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val unit = rule.onNodeWithTag("stepper-unit", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("unit beside", unit.left >= value.right)
        assertEquals("value at its full size: 44 dp line", 44f, value.h().value, 1f)
    }
}
