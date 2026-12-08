package com.hazia.sisyphusfit.ui.exercises

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.hazia.sisyphusfit.R
import com.hazia.sisyphusfit.data.Category
import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.data.matchesWordStart
import com.hazia.sisyphusfit.ui.stone.CheckMark
import com.hazia.sisyphusfit.ui.stone.MainBar
import com.hazia.sisyphusfit.ui.stone.OptionList
import com.hazia.sisyphusfit.ui.stone.Pill
import com.hazia.sisyphusfit.ui.stone.StoneIcon
import com.hazia.sisyphusfit.ui.stone.StoneIndication
import com.hazia.sisyphusfit.ui.stone.TextBox
import com.hazia.sisyphusfit.ui.stone.stoneSource
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens
import com.hazia.sisyphusfit.ui.theme.sisifo

/** A type as the person reads it (provisional wording, plan Question 2): its name and one plain line (SPEC:R104). */
data class KindText(val name: String, val line: String)

val KindTexts: Map<ExerciseKind, KindText> = mapOf(
    ExerciseKind.DYNAMIC to KindText("Dynamic", "Reps and weight"),
    ExerciseKind.ISOMETRIC to KindText("Isometric hold", "Held for a time"),
    ExerciseKind.TIMED to KindText("Timed", "Done for a time"),
    ExerciseKind.DISTANCE to KindText("Distance", "Covered a distance"),
)

/** SPEC:R103: the default rest's seven choices; null is Settings' length, 0 is none. */
val RestChoices: List<Int?> = listOf(null, 0, 30, 60, 90, 120, 180)

fun restLabel(seconds: Int?): String = when {
    seconds == null -> "Default"
    seconds == 0 -> "None"
    seconds % 60 == 0 && seconds >= 120 -> "${seconds / 60} min"
    else -> "$seconds s"
}

/** SPEC:R101: the new state, as the question and the "Change" button's spoken name say it. */
private fun PendingChange.target(): String = when (this) {
    is PendingChange.Kind -> KindTexts.getValue(kind).name
    is PendingChange.Sided -> if (on) "counted per side" else "one count for both sides"
}

/** A sheet's heading, which TalkBack also announces as the sheet opens. */
fun EditorSheet.title(): String = when (this) {
    EditorSheet.Kind -> "What kind of exercise?"
    is EditorSheet.Categories -> "Categories"
    EditorSheet.Rest -> "Default rest"
    EditorSheet.Discard -> "Discard your changes?"
    // SPEC:R101: the question before a logged exercise's type or per-side setting changes.
    is EditorSheet.Confirm -> "$name has $count logged ${if (count == 1) "set" else "sets"}. Change it to ${change.target()}?"
}

/** The heading drawn at the top of every editor sheet; a heading for TalkBack's heading navigation too. */
@Composable
fun SheetTitle(text: String) {
    StoneText(text, Modifier.padding(bottom = Theme.space.gap).semantics { heading() }, style = Theme.type.heading)
}

/**
 * A sheet's main action: the main bar straight on the sheet, as wide as the form's own (the sheet already holds the
 * gutter, so a bottom zone inside it would inset the bar twice; design review, 2026-11-27).
 */
@Composable
private fun SheetAction(label: String, onClick: () -> Unit) {
    Spacer(Modifier.height(Theme.space.gap))
    MainBar(label, onClick = onClick, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(Theme.space.foot))
}

private val strong @Composable get() = Theme.type.body.copy(fontWeight = FontWeight(500), fontFamily = sisifo(500, Theme.type.roles.body.carve))

/** SPEC:R104: "What kind of exercise?", the four types, a tap picks. */
@Composable
fun ColumnScope.KindSheet(picked: ExerciseKind?, onPick: (ExerciseKind) -> Unit) {
    // Scrolls when the sheet is taller than the screen (landscape, font size 2.0).
    Column(
        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(Theme.space.gap),
    ) {
        ExerciseKind.entries.forEach { kind ->
            val text = KindTexts.getValue(kind)
            Row(
                Modifier
                    .testTag("kind:${kind.name}")
                    .fillMaxWidth()
                    .heightIn(min = Theme.size.row)
                    .selectable(kind == picked, interactionSource = stoneSource(), indication = StoneIndication(RectangleShape), role = Role.RadioButton) { onPick(kind) },
                horizontalArrangement = Arrangement.spacedBy(Theme.space.gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    StoneText(text.name, style = strong)
                    StoneText(text.line, style = Theme.type.label.copy(color = Tokens.Colors.inkSecondary))
                }
                if (kind == picked) StoneIcon(R.drawable.ic_check)
            }
        }
    }
}

/**
 * SPEC:R106: a search box, every category as a checkbox row A-Z (those whose words start with the search, SPEC:R103),
 * a "Create x" row when no category has that name, and Done.
 */
@Composable
fun ColumnScope.CategoriesSheet(
    all: List<Category>,
    picked: List<Category>,
    query: String,
    onQuery: (String) -> Unit,
    onToggle: (Category) -> Unit,
    onCreate: (String) -> Unit,
    onDone: () -> Unit,
) {
    TextBox(query, onQuery, label = "Search", hint = "Search or create")
    Spacer(Modifier.height(Theme.space.gap))
    val shown = all.filter { matchesWordStart(it.name, query) }
    val name = query.trim()
    Column(
        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Theme.space.gap),
    ) {
        shown.forEach { c ->
            val on = picked.any { it.id == c.id }
            Row(
                Modifier
                    .testTag("category:${c.name}")
                    .fillMaxWidth()
                    .heightIn(min = Theme.size.row)
                    .toggleable(on, interactionSource = stoneSource(), indication = StoneIndication(RectangleShape), role = Role.Checkbox) { onToggle(c) },
                horizontalArrangement = Arrangement.spacedBy(Theme.space.gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CheckMark(on)
                StoneText(c.name, Modifier.weight(1f), style = Theme.type.body)
            }
        }
        if (name.isNotEmpty() && all.none { it.name.equals(name, ignoreCase = true) }) {
            Row(
                Modifier
                    .testTag("category-create")
                    .fillMaxWidth()
                    .heightIn(min = Theme.size.row)
                    .clickable(interactionSource = stoneSource(), indication = StoneIndication(RectangleShape), role = Role.Button) { onCreate(name) },
                horizontalArrangement = Arrangement.spacedBy(Theme.space.gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StoneIcon(R.drawable.ic_plus)
                StoneText("Create $name", Modifier.weight(1f), style = Theme.type.body)
            }
        }
    }
    SheetAction("Done", onDone)
}

/** SPEC:R108: R103's seven choices; a tap picks and closes. */
@Composable
fun ColumnScope.RestSheet(seconds: Int?, onPick: (Int?) -> Unit) {
    // A length outside the seven (one a backup brought) ticks none, rather than a wrong one (review L3).
    OptionList(
        RestChoices.map(::restLabel),
        RestChoices.indexOf(seconds),
        onPick = { onPick(RestChoices[it]) },
        // Seven rows: in landscape they are taller than the screen.
        modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
    )
    Spacer(Modifier.height(Theme.space.section))
}

/** SPEC:R102: Back with unsaved changes; keeping is the main action, Discard sits apart before it (SPEC:R129). */
@Composable
fun ColumnScope.DiscardSheet(onDiscard: () -> Unit, onKeep: () -> Unit) {
    Pill("Discard", onClick = onDiscard, modifier = Modifier.testTag("discard"))
    Spacer(Modifier.height(Theme.space.section))
    SheetAction("Keep editing", onKeep)
}

/** SPEC:R101: asked before a logged exercise's type or per-side setting changes; keeping is the main action. */
@Composable
fun ColumnScope.ConfirmSheet(sheet: EditorSheet.Confirm, onChange: () -> Unit, onKeep: () -> Unit) {
    StoneText(
        "Logged sets keep their numbers; the comparison skips them.",
        style = Theme.type.body.copy(color = Tokens.Colors.inkSecondary),
    )
    Spacer(Modifier.height(Theme.space.gap))
    Pill(
        "Change",
        onClick = onChange,
        modifier = Modifier.testTag("confirm-change"),
        description = "Change ${sheet.name} to ${sheet.change.target()}",
    )
    Spacer(Modifier.height(Theme.space.section))
    SheetAction("Keep", onKeep)
}
