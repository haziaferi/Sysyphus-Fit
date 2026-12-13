package com.hazia.sisyphusfit.ui.stone

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens

// Gap and end padding of cards and rows as in the decided mockups.
private val GAP = 12.dp
private val END = 8.dp

/**
 * A worn surface (SPEC:R65, SPEC:R126): module cards, week sections, the resume card and rows (rows pass [minHeight]
 * `size.row`). One you press ([pressable], or with [onClick]) stands on the light pebbles' step shadow (SPEC:R126) and
 * shows its press and focus in its shape (SPEC:R127). [clickLabel] is the action TalkBack names ("Start").
 */
@Composable
fun WornCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    minHeight: Dp = Theme.size.card,
    pressable: Boolean = onClick != null,
    clickLabel: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier
            .testTag("piece:worn-card")
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .then(if (pressable) Modifier.elevation(Tokens.Elevation.step, WornShape) else Modifier)
            .worn()
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = stoneSource(), indication = StoneIndication(WornShape), onClickLabel = clickLabel, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(start = Theme.space.pad, top = Theme.space.padY, end = END, bottom = Theme.space.padY),
        horizontalArrangement = Arrangement.spacedBy(GAP),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** A flat row (SPEC:R65). */
@Composable
fun FlatRow(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier
            .testTag("piece:flat-row")
            .fillMaxWidth()
            .heightIn(min = Theme.size.row)
            .elevation(Tokens.Elevation.edgeInset, WornShape)
            .then(
                if (onClick != null) Modifier.clickable(interactionSource = stoneSource(), indication = StoneIndication(WornShape), onClick = onClick)
                else Modifier,
            )
            .padding(start = Theme.space.pad, end = GAP),
        horizontalArrangement = Arrangement.spacedBy(GAP),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
