package com.hazia.sisyphusfit.ui.stone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainWidth
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens
import com.hazia.sisyphusfit.ui.theme.sisifo

private val LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")
private val DAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

/**
 * A routine's days (SPEC:R132): seven round toggles, Monday first, bit 0 of [weekdays] being Monday (SPEC:R28). Picked
 * by outline and weight, never the main bar's fill (SPEC:R126), so picking changes no size. They keep one line: a disc
 * takes `size.hit` where seven fit, shrinks to fit the width, and never goes under `size.hit-min` (SPEC:R50).
 */
@Composable
fun DayToggles(weekdays: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val gap = Theme.space.gap
    val most = Theme.size.hit
    val least = Theme.size.hitMin
    Layout(
        content = {
            DAYS.indices.forEach { i ->
                val bit = 1 shl i
                Disc(i, weekdays and bit != 0) { onChange(weekdays xor bit) }
            }
        },
        modifier = modifier.fillMaxWidth(),
    ) { discs, c ->
        val width = c.maxWidth
        val g = gap.roundToPx()
        val d = ((width - (DAYS.size - 1) * g) / DAYS.size).coerceIn(least.roundToPx(), most.roundToPx())
        // At the floor the gaps give way first; SPEC:R52 G3 still holds down to 324 dp (7 x 42 + 6 x 5).
        val space = ((width - DAYS.size * d) / (DAYS.size - 1)).coerceIn(0, g)
        val placed = discs.map { it.measure(Constraints.fixed(d, d)) }
        layout(c.constrainWidth(DAYS.size * d + (DAYS.size - 1) * space), d) {
            placed.forEachIndexed { i, p -> p.place(i * (d + space), 0) }
        }
    }
}

@Composable
private fun Disc(day: Int, on: Boolean, onToggle: () -> Unit) {
    val label = Theme.type.label
    val strong = label.copy(fontWeight = FontWeight(500), fontFamily = sisifo(500, Theme.type.roles.label.carve))
    Box(
        Modifier
            .testTag("day:$day")
            .then(
                if (on) Modifier.background(Tokens.Colors.surfaceCard, CircleShape).border(Tokens.Stroke.selected, Tokens.Colors.inkPrimary, CircleShape)
                else Modifier.border(Tokens.Stroke.hair, Tokens.Colors.lineEdge, CircleShape),
            )
            .toggleable(on, interactionSource = stoneSource(), indication = StoneIndication(CircleShape), role = Role.Checkbox, onValueChange = { onToggle() })
            // Read "Monday, on": the letter alone would leave Tuesday and Thursday alike.
            .semantics {
                contentDescription = DAYS[day]
                stateDescription = if (on) "on" else "off"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.clearAndSetSemantics {}) { StoneText(LETTERS[day], style = if (on) strong else label, maxLines = 1) }
    }
}
