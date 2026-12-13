package com.hazia.sisyphusfit.ui.routines

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import com.hazia.sisyphusfit.data.Exercise
import com.hazia.sisyphusfit.ui.exercises.SheetAction
import com.hazia.sisyphusfit.ui.exercises.SheetTitle
import com.hazia.sisyphusfit.ui.stone.BottomSheet
import com.hazia.sisyphusfit.ui.stone.CheckMark
import com.hazia.sisyphusfit.ui.stone.StoneIndication
import com.hazia.sisyphusfit.ui.stone.stoneSource
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens

private const val TITLE = "Add exercises"

/**
 * "Add an exercise" (SPEC:R132), provisional until R100's sheet is built: every exercise in use as a checkbox row, as
 * the categories sheet has them, and "Done", which adds the ticked ones in the order they were ticked. Back, or a tap
 * outside, closes it without adding.
 */
@Composable
fun AddExercisesSheet(
    visible: Boolean,
    choices: List<Exercise>,
    picked: List<String>,
    onToggle: (id: String) -> Unit,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
) {
    BottomSheet(visible, title = TITLE, onDismiss = onDismiss) {
        SheetTitle(TITLE)
        if (choices.isEmpty()) {
            StoneText("Nothing here.", style = Theme.type.body.copy(color = Tokens.Colors.inkSecondary))
        }
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Theme.space.gap),
        ) {
            choices.forEach { e ->
                val on = e.id in picked
                Row(
                    Modifier
                        .testTag("pick:${e.id}")
                        .fillMaxWidth()
                        .heightIn(min = Theme.size.row)
                        .toggleable(on, interactionSource = stoneSource(), indication = StoneIndication(RectangleShape), role = Role.Checkbox) { onToggle(e.id) },
                    horizontalArrangement = Arrangement.spacedBy(Theme.space.gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CheckMark(on)
                    StoneText(e.name, Modifier.weight(1f), style = Theme.type.body)
                }
            }
        }
        SheetAction("Done", onDone)
    }
}
