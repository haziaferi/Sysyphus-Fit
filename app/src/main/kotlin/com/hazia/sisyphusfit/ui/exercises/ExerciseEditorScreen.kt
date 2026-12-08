package com.hazia.sisyphusfit.ui.exercises

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.hazia.sisyphusfit.R
import com.hazia.sisyphusfit.core.Module
import com.hazia.sisyphusfit.data.Category
import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.ui.modules.ModuleTexts
import com.hazia.sisyphusfit.ui.stone.BottomSheet
import com.hazia.sisyphusfit.ui.stone.BottomZone
import com.hazia.sisyphusfit.ui.stone.ChipRow
import com.hazia.sisyphusfit.ui.stone.ChoiceChip
import com.hazia.sisyphusfit.ui.stone.HeaderRow
import com.hazia.sisyphusfit.ui.stone.MainBar
import com.hazia.sisyphusfit.ui.stone.Pill
import com.hazia.sisyphusfit.ui.stone.Switch
import com.hazia.sisyphusfit.ui.stone.TextBox
import com.hazia.sisyphusfit.ui.stone.ValueRow
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens
import com.hazia.sisyphusfit.ui.theme.sisifo

/** The sheet the editor shows over its form, if any. */
sealed interface EditorSheet {
    data object Kind : EditorSheet
    data class Categories(val all: List<Category>, val query: String) : EditorSheet
    data object Rest : EditorSheet
    data object Discard : EditorSheet
    /** SPEC:R101: a logged exercise's type or per-side setting is about to change to [change]. */
    data class Confirm(val name: String, val count: Int, val change: PendingChange) : EditorSheet
}

/** SPEC:R101: the change a confirm sheet asks about, named in its question. */
sealed interface PendingChange {
    data class Kind(val kind: ExerciseKind) : PendingChange
    data class Sided(val on: Boolean) : PendingChange
}

/**
 * The editor's state (SPEC:R101-R109). [nameError] is said under the name box; with [bringBackId] it names an archived
 * exercise that "Bring it back" revives (SPEC:R102). [canArchive] is true when editing an exercise that exists.
 */
data class EditorUi(
    val title: String,
    val name: String,
    val kind: ExerciseKind,
    val sided: Boolean,
    val showPartialReps: Boolean,
    val modulesOffered: List<Module>,
    val modules: Set<Module>,
    val categories: List<Category>,
    val restSeconds: Int?,
    val note: String,
    val nameError: String? = null,
    val bringBackId: String? = null,
    val canArchive: Boolean = false,
    val sheet: EditorSheet? = null,
)

/** One call per control of the editor and its sheets. */
interface EditorEvents {
    fun name(value: String)
    fun changeKind()
    fun pickKind(kind: ExerciseKind)
    fun sided(on: Boolean)
    fun partial(on: Boolean)
    fun module(module: Module)
    fun openCategories()
    fun query(text: String)
    fun category(category: Category)
    fun createCategory(name: String)
    fun openRest()
    fun rest(seconds: Int?)
    fun note(text: String)
    fun save()
    fun archive()
    fun back()
    fun bringBack(id: String)
    fun closeSheet()
    fun discard()
    fun confirm()
}

private val secondary @Composable get() = Theme.type.label.copy(color = Tokens.Colors.inkSecondary)

@Composable
private fun FieldLabel(text: String) = StoneText(text, style = secondary)

/** A line with a switch at its end; the whole line names the switch. */
@Composable
private fun SwitchLine(text: String, on: Boolean, onChange: (Boolean) -> Unit, tag: String) {
    Row(Modifier.testTag(tag).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Theme.space.gap), verticalAlignment = Alignment.CenterVertically) {
        // The switch carries the words as its label; the visible line is not read a second time (review L1).
        Box(Modifier.weight(1f).clearAndSetSemantics {}) { StoneText(text, style = Theme.type.body) }
        Switch(on, onChange, label = text)
    }
}

/**
 * The name box and, for an archived clash, "Bring it back" (SPEC:R102). An error that appears, as when Save is refused
 * for the name, moves focus to the box, so TalkBack reads the box with its error once (SPEC:R53, review L1); one already
 * showing when the screen opens does not.
 */
@Composable
private fun NameField(ui: EditorUi, events: EditorEvents) {
    val focus = remember { FocusRequester() }
    var errorBefore by remember { mutableStateOf(ui.nameError) }
    LaunchedEffect(ui.nameError) {
        if (ui.nameError != null && errorBefore == null) focus.requestFocus()
        errorBefore = ui.nameError
    }
    Column(Modifier.testTag("field:name"), verticalArrangement = Arrangement.spacedBy(Theme.space.gap)) {
        TextBox(ui.name, events::name, label = "Name", hint = "Its name", error = ui.nameError, focus = focus)
        ui.bringBackId?.let { id -> Pill("Bring it back", onClick = { events.bringBack(id) }) }
    }
}

/**
 * The exercise editor (SPEC:R102-R109), top to bottom: name, the type as a plain line with "Change" (SPEC:R104), per
 * side, partial reps on Dynamic only (SPEC:R101), modules as chips (SPEC:R105), categories (SPEC:R106), the default
 * rest (SPEC:R108), notes (SPEC:R109), then "Archive" last and apart (SPEC:R129); "Save" is the main bar. The body
 * scrolls between the header and the bar (SPEC:R56).
 */
@Composable
fun ExerciseEditorScreen(ui: EditorUi, events: EditorEvents, modifier: Modifier = Modifier) {
    // System Back asks like the header's arrow (SPEC:R102); an open sheet's own Back, registered later, comes first.
    BackHandler(onBack = events::back)
    Box(modifier.fillMaxSize().background(Tokens.Colors.surfacePage)) {
        // The keyboard lifts the form and Save above it; TalkBack cannot leave an open sheet for the form behind it.
        Column(Modifier.fillMaxSize().imePadding().semantics { if (ui.sheet != null) hideFromAccessibility() }) {
            HeaderRow(ui.title, clock = null, onBack = events::back, onFinish = null, modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars))
            Column(
                Modifier
                    .testTag("editor-scroll")
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Theme.space.gutter),
                verticalArrangement = Arrangement.spacedBy(Theme.space.section),
            ) {
                NameField(ui, events)
                Row(
                    Modifier.testTag("field:kind").fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Theme.space.gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val text = KindTexts.getValue(ui.kind)
                    Column(Modifier.weight(1f)) {
                        StoneText(text.name, style = Theme.type.body.copy(fontWeight = FontWeight(500), fontFamily = sisifo(500, Theme.type.roles.body.carve)))
                        StoneText(text.line, style = secondary)
                    }
                    Pill("Change", onClick = events::changeKind, quiet = true)
                }
                // The switches belong together, closer than the fields (design review, 2026-11-27); `space.pad` keeps
                // their touch areas 5 dp apart in compact too, where `space.gap` left 4 (SPEC:R52 G3).
                Column(verticalArrangement = Arrangement.spacedBy(Theme.space.pad)) {
                    SwitchLine("Counted per side (left and right)", ui.sided, events::sided, "field:sided")
                    if (ui.kind == ExerciseKind.DYNAMIC) SwitchLine("Show partial reps", ui.showPartialReps, events::partial, "field:partial")
                }
                Column(Modifier.testTag("field:modules"), verticalArrangement = Arrangement.spacedBy(Theme.space.eyebrow)) {
                    FieldLabel("Modules")
                    ChipRow {
                        ui.modulesOffered.forEach { m -> ChoiceChip(ModuleTexts.getValue(m).name, m in ui.modules, onToggle = { events.module(m) }) }
                    }
                }
                Column(Modifier.testTag("field:categories"), verticalArrangement = Arrangement.spacedBy(Theme.space.eyebrow)) {
                    FieldLabel("Categories")
                    ChipRow {
                        // A picked category opens the sheet, where it is unticked: a tap never drops one unseen.
                        ui.categories.forEach { c -> ChoiceChip(c.name, picked = true, onToggle = events::openCategories, opens = "edit categories") }
                        Pill("Add", onClick = events::openCategories, icon = R.drawable.ic_plus)
                    }
                }
                ValueRow("Default rest", restLabel(ui.restSeconds), onClick = events::openRest, modifier = Modifier.testTag("field:rest"))
                TextBox(
                    ui.note,
                    events::note,
                    label = "Notes",
                    hint = "Cues, equipment, anything to remember",
                    singleLine = false,
                    modifier = Modifier.testTag("field:notes"),
                )
                if (ui.canArchive) {
                    Pill("Archive", onClick = events::archive, quiet = true, modifier = Modifier.testTag("archive"))
                }
                Spacer(Modifier.height(Theme.space.gap))
            }
            BottomZone { MainBar("Save", onClick = events::save) }
        }
        // The sheet keeps its content while it slides away after ui.sheet is cleared.
        val shown = remember { mutableStateOf<EditorSheet?>(null) }
        if (ui.sheet != null) shown.value = ui.sheet
        BottomSheet(ui.sheet != null, title = shown.value?.title().orEmpty(), onDismiss = events::closeSheet) {
            val sheet = shown.value
            if (sheet != null) SheetTitle(sheet.title())
            when (sheet) {
                EditorSheet.Kind -> KindSheet(ui.kind, events::pickKind)
                is EditorSheet.Categories -> CategoriesSheet(
                    sheet.all, ui.categories, sheet.query, events::query, events::category, events::createCategory, events::closeSheet,
                )
                EditorSheet.Rest -> RestSheet(ui.restSeconds, events::rest)
                EditorSheet.Discard -> DiscardSheet(events::discard, events::closeSheet)
                is EditorSheet.Confirm -> ConfirmSheet(sheet, events::confirm, events::closeSheet)
                null -> Spacer(Modifier.heightIn(min = Theme.size.hit))
            }
        }
    }
}
