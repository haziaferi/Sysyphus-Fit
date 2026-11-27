package com.hazia.sisyphusfit.ui.stone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens
import com.hazia.sisyphusfit.ui.theme.sisifo

/**
 * A choice chip (SPEC:R105, SPEC:R112): `radius.chip`, a hairline `line.edge` when not picked; picked, `surface.card`
 * with a 2 dp `ink.primary` outline and its label at 500, never the main bar's fill (SPEC:R126). It always reserves the
 * width of its picked label, so picking never changes its size or moves a chip after it. At least `size.hit` each way
 * (SPEC:R50 step 1); its press and focus show in its shape (SPEC:R127). With [opens], a tap does not toggle it but
 * opens what [opens] says, and TalkBack reads it as a button with that action, not as a checkbox.
 */
@Composable
fun ChoiceChip(label: String, picked: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, opens: String? = null) {
    val shape = RoundedCornerShape(Tokens.Radius.chip)
    val source = remember { MutableInteractionSource() }
    val body = Theme.type.body
    val strong = body.copy(fontWeight = FontWeight(500), fontFamily = sisifo(500, Theme.type.roles.body.carve))
    Box(
        modifier
            .testTag("piece:choice-chip")
            .heightIn(min = Theme.size.hit)
            .widthIn(min = Theme.size.hit)
            .then(
                if (picked) Modifier.background(Tokens.Colors.surfaceCard, shape).border(Tokens.Stroke.selected, Tokens.Colors.inkPrimary, shape)
                else Modifier.border(Tokens.Stroke.hair, Tokens.Colors.lineEdge, shape),
            )
            .then(
                if (opens == null) {
                    Modifier.toggleable(picked, interactionSource = source, indication = StoneIndication(shape), role = Role.Checkbox, onValueChange = { onToggle() })
                } else {
                    Modifier.clickable(interactionSource = source, indication = StoneIndication(shape), role = Role.Button, onClickLabel = opens, onClick = onToggle)
                },
            )
            // pad-y keeps the label off the outline once a large font outgrows size.hit.
            .padding(horizontal = 12.dp, vertical = Theme.space.padY),
        contentAlignment = Alignment.Center,
    ) {
        // The 500 label, unseen and unread, holds the width the picked chip needs (SPEC:R105).
        Box(Modifier.alpha(0f).clearAndSetSemantics {}) { StoneText(label, style = strong, maxLines = 1) }
        StoneText(label, style = if (picked) strong else body)
    }
}

/** Choice chips that wrap onto further lines, `space.gap` apart both ways (SPEC:R105). */
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(Theme.space.gap),
        verticalArrangement = Arrangement.spacedBy(Theme.space.gap),
    ) { content() }
}
