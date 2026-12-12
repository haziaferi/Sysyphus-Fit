package com.hazia.sisyphusfit.ui.routines

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.hazia.sisyphusfit.R
import com.hazia.sisyphusfit.data.ListedRoutine
import com.hazia.sisyphusfit.ui.stone.Eyebrow
import com.hazia.sisyphusfit.ui.stone.Pill
import com.hazia.sisyphusfit.ui.stone.StoneIcon
import com.hazia.sisyphusfit.ui.stone.StoneIndication
import com.hazia.sisyphusfit.ui.stone.WornShape
import com.hazia.sisyphusfit.ui.stone.elevation
import com.hazia.sisyphusfit.ui.stone.stoneSource
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens

/**
 * More's routines (SPEC:R130): [rows] in use, in `routineOrder`, and [archived] in `archivedRoutines`. [undo] is the
 * Undo line after an archive, which More shows in its bottom zone (SPEC:R129).
 */
data class RoutineListUi(val rows: List<ListedRoutine>, val archived: List<ListedRoutine>, val undo: String?)

/**
 * The "Routines" section of More, below the exercises and in their scroll (SPEC:R130): "New routine" above the rows,
 * each row opening its editor with "Start" at its right end, then the "Archived" group with "Bring it back". With no
 * routine at all it reads "Nothing here." above "New routine" (SPEC:R51).
 */
@Composable
fun RoutineListSection(
    ui: RoutineListUi,
    onNew: () -> Unit,
    onOpen: (id: String) -> Unit,
    onStart: (id: String) -> Unit,
    onBringBack: (id: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // One form for every row (as SPEC:R88's cards): kept until the font size or the width changes, so the shorter titles
    // cannot flip it back.
    var stacked by remember(LocalDensity.current.fontScale, LocalWindowInfo.current.containerSize.width) { mutableStateOf(false) }
    Column(modifier.testTag("routine-list").fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Theme.space.gap)) {
        StoneText("Routines", Modifier.semantics { heading() }, style = Theme.type.heading)
        if (ui.rows.isEmpty() && ui.archived.isEmpty()) {
            StoneText("Nothing here.", style = Theme.type.body.copy(color = Tokens.Colors.inkSecondary))
        }
        Pill("New routine", onClick = onNew, icon = R.drawable.ic_plus)
        ui.rows.forEach { listed -> RoutineRow(listed, onOpen, onStart, stacked, onWraps = { stacked = true }) }
        if (ui.archived.isNotEmpty()) {
            Spacer(Modifier.height(Theme.space.section - Theme.space.gap))
            Eyebrow("Archived", Modifier.padding(bottom = Theme.space.eyebrow - Theme.space.gap))
            ui.archived.forEach { listed ->
                val r = listed.routine
                val title = routineTitle(r)
                // No row frame: only the pill acts, as on the exercises' archived rows.
                Row(
                    Modifier.testTag("archived:${r.id}").fillMaxWidth().heightIn(min = Theme.size.row).padding(start = Theme.space.pad, end = Theme.space.gap),
                    horizontalArrangement = Arrangement.spacedBy(Theme.space.gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StoneText(title, Modifier.weight(1f), style = Theme.type.body.copy(color = Tokens.Colors.inkSecondary))
                    Pill("Bring it back", onClick = { onBringBack(checkNotNull(r.id)) }, description = "Bring back $title")
                }
            }
        }
    }
}

/**
 * A routine's row: its title and line open the editor, with the chevron the exercises' rows have; "Start" is a target of
 * its own beside them, never inside them (SPEC:R52 G4). [stacked] puts "Start" under the words, still at the right
 * end, for every row at once; [onWraps] asks for it when a title would take more than two lines beside "Start".
 */
@Composable
private fun RoutineRow(listed: ListedRoutine, onOpen: (String) -> Unit, onStart: (String) -> Unit, stacked: Boolean, onWraps: () -> Unit) {
    val r = listed.routine
    val id = checkNotNull(r.id)
    val title = routineTitle(r)
    val style = Theme.type.rowTitle
    val twoLines = with(LocalDensity.current) { 2 * style.fontSize.toPx() * style.lineHeight.value / style.fontSize.value }
    val words = @Composable { m: Modifier ->
        Row(
            m.clickable(interactionSource = stoneSource(), indication = StoneIndication(WornShape), onClickLabel = "Edit") { onOpen(id) }
                .padding(start = Theme.space.pad, top = Theme.space.padY, bottom = if (stacked) 0.dp else Theme.space.padY),
            horizontalArrangement = Arrangement.spacedBy(Theme.space.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                StoneText(title, Modifier.onSizeChanged { if (!stacked && it.height > twoLines + 1f) onWraps() }, style = style)
                StoneText(rowLine(r), style = Theme.type.label.copy(color = Tokens.Colors.inkSecondary))
            }
            StoneIcon(R.drawable.ic_chevron, tint = Tokens.Colors.inkSecondary)
        }
    }
    val start = @Composable { m: Modifier -> Pill("Start", onClick = { onStart(id) }, modifier = m, description = "Start $title") }
    val frame = Modifier
        .testTag("routine:$id")
        .fillMaxWidth()
        .heightIn(min = Theme.size.row)
        .elevation(Tokens.Elevation.edgeInset, WornShape)
        .padding(end = Theme.space.gap)
    if (stacked) {
        Column(frame, verticalArrangement = Arrangement.spacedBy(Theme.space.gap)) {
            words(Modifier.fillMaxWidth())
            start(Modifier.align(Alignment.End).padding(bottom = Theme.space.padY))
        }
    } else {
        Row(frame, horizontalArrangement = Arrangement.spacedBy(Theme.space.gap), verticalAlignment = Alignment.CenterVertically) {
            // The words set the height, at least a row's, so their press fills the row beside "Start". Not
            // IntrinsicSize.Min: StoneText's line boxes answer it with one line, and wrapped words would overrun.
            words(Modifier.weight(1f).heightIn(min = Theme.size.row))
            start(Modifier)
        }
    }
}
