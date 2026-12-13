package com.hazia.sisyphusfit.ui.stone

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens

/**
 * A routine on Start (SPEC:R130): its [title] (SPEC:R132) and [line] ("3 exercises") on a module card's worn surface
 * (SPEC:R49). The whole card is one target, at the card's height (SPEC:R50 step 3, above the step 2 R130 asks), and
 * starts it; the pill is its label, drawn, not a target of its own. No done, missed or due mark (SPEC:R51).
 */
@Composable
fun RoutineCard(title: String, line: String, onStart: () -> Unit, modifier: Modifier = Modifier) {
    WornCard(modifier, onClick = onStart, clickLabel = "Start") {
        Column(Modifier.weight(1f)) {
            StoneText(title, style = Theme.type.rowTitle)
            StoneText(line, style = Theme.type.label.copy(color = Tokens.Colors.inkSecondary))
        }
        PillFace("Start")
    }
}
