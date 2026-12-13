package com.hazia.sisyphusfit.ui.exercises

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import com.hazia.sisyphusfit.ui.stone.CarvedEdge
import com.hazia.sisyphusfit.ui.stone.carvedLine
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.hazia.sisyphusfit.R
import com.hazia.sisyphusfit.data.ExerciseGroup
import com.hazia.sisyphusfit.data.GroupKey
import com.hazia.sisyphusfit.ui.modules.ModuleTexts
import com.hazia.sisyphusfit.ui.stone.Eyebrow
import com.hazia.sisyphusfit.ui.stone.FlatRow
import com.hazia.sisyphusfit.ui.stone.Pill
import com.hazia.sisyphusfit.ui.stone.StoneIcon
import com.hazia.sisyphusfit.ui.stone.UndoBar
import com.hazia.sisyphusfit.ui.stone.undoMillis
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens

/** More's exercise list (SPEC:R99): the groups from moreGroups, and the Undo line after an archive (SPEC:R129). */
data class ExerciseListUi(val groups: List<ExerciseGroup>, val undo: String?)

fun groupTitle(key: GroupKey): String = when (key) {
    is GroupKey.Of -> ModuleTexts.getValue(key.module).name
    GroupKey.Other -> "Other"
    GroupKey.Archived -> "Archived"
}

/**
 * More's exercises (SPEC:R99): "New exercise", then each group under its eyebrow, its
 * rows opening the editor; archived rows carry "Bring it back" instead. Empty, it reads "Nothing here." with "New
 * exercise" (SPEC:R51). An Undo after an archive sits in the bottom zone (SPEC:R129).
 */
@Composable
fun ExerciseListScreen(
    ui: ExerciseListUi,
    onNew: () -> Unit,
    onOpen: (id: String) -> Unit,
    onBringBack: (id: String) -> Unit,
    onUndo: () -> Unit,
    onUndoGone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        Column(
            Modifier
                .testTag("exercise-list")
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(Theme.space.gutter),
            verticalArrangement = Arrangement.spacedBy(Theme.space.gap),
        ) {
            ExerciseListContent(ui, onNew, onOpen, onBringBack)
        }
        ui.undo?.let { ListUndoBar(it, onUndo, onUndoGone) }
    }
}

/** The exercises' heading, "New exercise" and groups, inside a scroll the caller owns: More's own, or the screen's above. */
@Composable
fun ExerciseListContent(ui: ExerciseListUi, onNew: () -> Unit, onOpen: (id: String) -> Unit, onBringBack: (id: String) -> Unit) {
    StoneText("Exercises", style = Theme.type.heading)
    if (ui.groups.isEmpty()) {
        StoneText("Nothing here.", style = Theme.type.body.copy(color = Tokens.Colors.inkSecondary))
    }
    Pill("New exercise", onClick = onNew, icon = R.drawable.ic_plus)
    ui.groups.forEach { group ->
        Spacer(Modifier.height(Theme.space.section - Theme.space.gap))
        Eyebrow(groupTitle(group.key), Modifier.padding(bottom = Theme.space.eyebrow - Theme.space.gap))
        group.exercises.forEach { listed ->
            val e = listed.exercise
            if (group.key == GroupKey.Archived) {
                // No row frame: only the pill acts, so the row must not look like one you press.
                Row(
                    Modifier.testTag("archived:${e.id}").fillMaxWidth().heightIn(min = Theme.size.row).padding(start = Theme.space.pad),
                    horizontalArrangement = Arrangement.spacedBy(Theme.space.gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StoneText(e.name, Modifier.weight(1f), style = Theme.type.body.copy(color = Tokens.Colors.inkSecondary))
                    Pill("Bring it back", onClick = { onBringBack(e.id) }, description = "Bring back ${e.name}")
                }
            } else {
                FlatRow(Modifier.testTag("exercise:${e.id}"), onClick = { onOpen(e.id) }) {
                    StoneText(e.name, Modifier.weight(1f), style = Theme.type.body)
                    StoneIcon(R.drawable.ic_chevron, tint = Tokens.Colors.inkSecondary)
                }
            }
        }
    }
}

/**
 * A list's Undo line after an archive (SPEC:R129), on the page under a carved line, not the sunk bottom zone: the sunk
 * pill would vanish on a sunk bar. The tab bar below takes the navigation bar's inset.
 */
@Composable
fun ListUndoBar(text: String, onUndo: () -> Unit, onGone: () -> Unit) {
    val context = LocalContext.current
    val millis = remember(context) { undoMillis(context) }
    UndoBar(
        text,
        onUndo = onUndo,
        onGone = onGone,
        millis = millis,
        modifier = Modifier.carvedLine(CarvedEdge.Top).padding(horizontal = Theme.space.gutter, vertical = Theme.space.padY),
    )
}
