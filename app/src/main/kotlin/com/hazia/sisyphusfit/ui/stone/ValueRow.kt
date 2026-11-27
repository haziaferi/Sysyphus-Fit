package com.hazia.sisyphusfit.ui.stone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import com.hazia.sisyphusfit.R
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens

/**
 * A value row (SPEC:R107, SPEC:R108): a flat row with [label], its [value] in `ink.secondary` and a chevron; it opens
 * a sheet or a list. At least `size.row` high.
 */
@Composable
fun ValueRow(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FlatRow(modifier.testTag("piece:value-row"), onClick = onClick) {
        StoneText(label, Modifier.weight(1f), style = Theme.type.body)
        StoneText(value, style = Theme.type.body.copy(color = Tokens.Colors.inkSecondary))
        StoneIcon(R.drawable.ic_chevron, tint = Tokens.Colors.inkSecondary)
    }
}

/**
 * A list of choices for a sheet (SPEC:R108): one row each, at least `size.row` high, `space.gap` apart so targets keep
 * SPEC:R52 G3's 5 dp, a check on the picked one; a tap picks. TalkBack reads them as one group of radio buttons.
 */
@Composable
fun OptionList(options: List<String>, picked: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(Theme.space.gap)) {
        options.forEachIndexed { i, option -> OptionRow(option, i == picked) { onPick(i) } }
    }
}

@Composable
private fun OptionRow(text: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .testTag("piece:option")
            .fillMaxWidth()
            .heightIn(min = Theme.size.row)
            .selectable(on, interactionSource = stoneSource(), indication = StoneIndication(RectangleShape), role = Role.RadioButton, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(Theme.space.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StoneText(text, Modifier.weight(1f), style = Theme.type.body)
        if (on) StoneIcon(R.drawable.ic_check)
    }
}
