package com.hazia.sisyphusfit.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue

/**
 * SPEC:R52 G1-G4 on every page of a screen, at every scroll position (review M3, 2026-11-27): no two texts overlap,
 * nothing wider than the screen, targets of 42 dp, 5 dp apart, none nested. The screens' gate tests share it.
 */
class ScreenGates(private val rule: ComposeContentTestRule) {
    fun dp(px: Float): Dp = with(rule.density) { px.toDp() }

    /** Shows each of [pages] with [show], checks it at the top, then scrolls each body through and checks every step. */
    fun walk(pages: List<String>, show: (Int) -> Unit, label: String) {
        val width = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        var scrolled = 0
        for (p in pages.indices) {
            show(p)
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(1_000)
            val where = "${pages[p]} at $label"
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
        // Every set of pages outgrows the screen somewhere, so the gate must have scrolled; a run that never did checked
        // only the tops.
        assertTrue("never scrolled", scrolled > 0)
    }

    private fun check(where: String, width: Float) {
        val all = targets()
        val inSheet = all.filter { it.inSheet() }
        val checked = if (inSheet.isNotEmpty()) inSheet else all
        assertTrue("$where: no targets", checked.isNotEmpty())
        checked.forEach { n ->
            assertTrue("$where: ${n.name()} wider than the screen", n.boundsInRoot.left >= -0.5f && n.boundsInRoot.right <= width + 0.5f)
            // Size is what a finger can hit, Android's widening included (a pill is drawn ~29 dp tall); checked on targets
            // whole in view, as one cut by the scroll's edge is checked at another step.
            val r = n.touchBoundsInRoot
            if (n.clipped(r) == r) {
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
            .mapNotNull { n -> n.clipped(n.lineBox())?.let { n to it } }
        assertTrue("$where: no text found", texts.size >= 2)
        for ((a, ra) in texts) for ((b, rb) in texts) {
            if (a.id >= b.id || a.ancestry().any { it.id == b.id } || b.ancestry().any { it.id == a.id }) continue
            val o = ra.intersect(rb)
            assertTrue("$where: \"${a.name()}\" $ra overlaps \"${b.name()}\" $rb", o.width <= 1f || o.height <= 1f)
        }
    }

    /**
     * Where a text's lines are drawn: StoneText sets each line in a CSS line box centred on the text (its row-title's
     * 19 sp glyphs in a 24 sp line), while the semantics bounds keep the font's full height, which overruns the box.
     * The glyphs lie within both, so the gate takes the part they share.
     */
    private fun SemanticsNode.lineBox(): Rect {
        // Not boundsInRoot, which the scroll has already cut, moving the centre of a text half out of view.
        val c = layoutInfo.coordinates
        val bounds = Rect(c.positionInRoot(), c.size.toSize())
        val results = mutableListOf<TextLayoutResult>()
        config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val layout = results.firstOrNull() ?: return bounds
        val style = layout.layoutInput.style
        if (!style.fontSize.isSp || !style.lineHeight.isSp) return bounds
        val line = with(layout.layoutInput.density) { style.fontSize.toPx() } * style.lineHeight.value / style.fontSize.value
        val half = layout.lineCount * line / 2f
        val box = Rect(bounds.left, bounds.center.y - half, bounds.right, bounds.center.y + half)
        return bounds.intersect(box)
    }

    private fun scrollers() =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes()

    private fun byId(id: Int) = rule.onNode(SemanticsMatcher("id $id") { it.id == id }).fetchSemanticsNode()

    /** Every touch target but the scrim, and not the tab bar's, gated as its own decided piece (SPEC:R82). */
    fun targets(): List<SemanticsNode> =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
            .filter { it.config.getOrNull(SemanticsProperties.TestTag) != "scrim" }
            .filter { !it.within("tabbar") }

    fun SemanticsNode.inSheet(): Boolean = ancestry().any { SemanticsProperties.PaneTitle in it.config }

    /**
     * The target in view, for G3's spacing: as the app sizes it, cut to every scrolling body it sits in; null if hidden.
     * Not `touchBoundsInRoot`, which adds Android's widening of targets under 48 dp: that widening gives a tap between
     * two targets to the nearer one, and the pieces' gates space the targets as drawn (the day toggles, R52 G3).
     */
    private fun SemanticsNode.seen(): Rect? = clipped(boundsInRoot)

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

    fun SemanticsNode.name(): String =
        config.getOrNull(SemanticsProperties.Text)?.joinToString()
            ?: config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            ?: config.getOrNull(SemanticsProperties.TestTag)
            ?: "node $id"
}
