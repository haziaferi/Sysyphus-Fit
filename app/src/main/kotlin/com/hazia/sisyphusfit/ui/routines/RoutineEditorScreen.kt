package com.hazia.sisyphusfit.ui.routines

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.hazia.sisyphusfit.R
import com.hazia.sisyphusfit.data.RoutineItem
import com.hazia.sisyphusfit.ui.exercises.DiscardSheet
import com.hazia.sisyphusfit.ui.exercises.SheetTitle
import com.hazia.sisyphusfit.ui.stone.BottomSheet
import com.hazia.sisyphusfit.ui.stone.BottomZone
import com.hazia.sisyphusfit.ui.stone.CarvedEdge
import com.hazia.sisyphusfit.ui.stone.DayToggles
import com.hazia.sisyphusfit.ui.stone.DragHandle
import com.hazia.sisyphusfit.ui.stone.FlatRow
import com.hazia.sisyphusfit.ui.stone.HeaderRow
import com.hazia.sisyphusfit.ui.stone.MainBar
import com.hazia.sisyphusfit.ui.stone.Pill
import com.hazia.sisyphusfit.ui.stone.ReorderList
import com.hazia.sisyphusfit.ui.stone.StoneIcon
import com.hazia.sisyphusfit.ui.stone.StoneIndication
import com.hazia.sisyphusfit.ui.stone.TextBox
import com.hazia.sisyphusfit.ui.stone.UndoBar
import com.hazia.sisyphusfit.ui.stone.WornShape
import com.hazia.sisyphusfit.ui.stone.carvedLine
import com.hazia.sisyphusfit.ui.stone.elevation
import com.hazia.sisyphusfit.ui.stone.minHit
import com.hazia.sisyphusfit.ui.stone.press
import com.hazia.sisyphusfit.ui.stone.stoneSource
import com.hazia.sisyphusfit.ui.stone.undoMillis
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens
import com.hazia.sisyphusfit.ui.theme.sisifo

/** One exercise of the draft, with a [key] that stays with it as the list is reordered. */
data class EditorItem(val key: Long, val item: RoutineItem)

sealed interface RoutineSheet {
    /** SPEC:R133: the values of the item at [index]; [exerciseRest] is its exercise's own rest, null for Settings'. */
    data class Item(val index: Int, val exerciseRest: Int?, val choosingRest: Boolean = false) : RoutineSheet
    data object Discard : RoutineSheet
}

/**
 * The routine editor's state (SPEC:R132). [nameError] shows under the name box; [itemsError] above "Add an exercise".
 * [canArchive] is true when editing a routine that exists; [undo] is the line after an exercise was taken out (R129).
 */
data class RoutineEditorUi(
    val title: String,
    val name: String,
    val weekdays: Int,
    val items: List<EditorItem>,
    val nameError: String? = null,
    val itemsError: String? = null,
    val canArchive: Boolean = false,
    val sheet: RoutineSheet? = null,
    val undo: String? = null,
)

interface RoutineEditorEvents {
    fun name(value: String)
    fun days(weekdays: Int)
    fun move(from: Int, to: Int)
    fun remove(index: Int)
    fun undoRemove()
    fun undoGone()
    fun open(index: Int)
    fun item(index: Int, item: RoutineItem)
    fun chooseRest(on: Boolean)
    fun addExercise()
    fun save()
    fun archive()
    fun back()
    fun closeSheet()
    fun discard()
}

private val secondary @Composable get() = Theme.type.label.copy(color = Tokens.Colors.inkSecondary)

/** A field's label: the words above its control, as on the exercise editor. */
@Composable
private fun FieldLabel(text: String) = StoneText(text, style = secondary)

/**
 * The name box (SPEC:R132). An error that appears, as when Save is refused for the name, moves focus to the box, so
 * TalkBack reads it with its error once (SPEC:R53); one already showing when the screen opens does not.
 */
@Composable
private fun NameField(ui: RoutineEditorUi, events: RoutineEditorEvents) {
    val focus = remember { FocusRequester() }
    var errorBefore by remember { mutableStateOf(ui.nameError) }
    LaunchedEffect(ui.nameError) {
        if (ui.nameError != null && errorBefore == null) focus.requestFocus()
        errorBefore = ui.nameError
    }
    TextBox(
        ui.name,
        events::name,
        label = "Name",
        hint = "Name (optional; else its exercises)",
        error = ui.nameError,
        focus = focus,
        modifier = Modifier.testTag("field:name"),
    )
}

/**
 * An exercise's row (SPEC:R132): the drag handle at its left edge, its name and values opening the values sheet, and
 * "×" at its right end. Three targets side by side, none inside another (SPEC:R52 G4).
 */
@Composable
private fun ItemRow(e: EditorItem, index: Int, events: RoutineEditorEvents, handle: @Composable () -> Unit) {
    val name = e.item.exerciseName
    Row(
        Modifier
            .testTag("item:${e.key}")
            .fillMaxWidth()
            .elevation(Tokens.Elevation.edgeInset, WornShape)
            .padding(horizontal = Theme.space.eyebrow),
        horizontalArrangement = Arrangement.spacedBy(Theme.space.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        handle()
        // The words set the row's height, at least a row's: the handle and "×" are shorter, so the press fills the row.
        // Not IntrinsicSize.Min: StoneText's line boxes answer it with one line, and wrapped words would overrun.
        // The chevron says the words open something, as on the routine rows and the sheet's Rest row.
        Row(
            Modifier
                .testTag("open:$index")
                .weight(1f)
                .heightIn(min = Theme.size.row)
                .clickable(interactionSource = stoneSource(), indication = StoneIndication(WornShape), onClickLabel = "Set values") { events.open(index) },
            horizontalArrangement = Arrangement.spacedBy(Theme.space.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = Theme.space.padY)) {
                StoneText(name, style = Theme.type.rowTitle)
                itemLine(e.item)?.let { StoneText(it, style = secondary) }
            }
            StoneIcon(R.drawable.ic_chevron, tint = Tokens.Colors.inkSecondary)
        }
        Box(Modifier.minHit().press({ events.remove(index) }, description = "Remove $name", shape = CircleShape), contentAlignment = Alignment.Center) {
            StoneIcon(R.drawable.ic_close)
        }
    }
}

/** An error line under a part of the form: the info mark and weight 500 besides colour, read as it appears (SPEC:R53). */
@Composable
private fun ErrorLine(text: String) {
    val body = Theme.type.body.copy(color = Tokens.Colors.inkPrimary)
    Row(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(Theme.space.eyebrow),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StoneIcon(R.drawable.ic_info, tint = Tokens.Colors.inkPrimary)
        StoneText(text, style = body.copy(fontWeight = FontWeight(500), fontFamily = sisifo(500, Theme.type.roles.body.carve)))
    }
}

/**
 * The routine editor (SPEC:R132), top to bottom: name, days with their line, the exercises with their handles and
 * "Add an exercise" at the foot, then "Archive" last and apart when editing (SPEC:R129); "Save" is the main bar, with
 * the Undo line above it after an exercise is taken out. The body scrolls between the header and the bar (SPEC:R56).
 */
@Composable
fun RoutineEditorScreen(ui: RoutineEditorUi, events: RoutineEditorEvents, modifier: Modifier = Modifier) {
    // System Back asks like the header's arrow (SPEC:R132); an open sheet's own Back, registered later, comes first.
    BackHandler(onBack = events::back)
    val context = LocalContext.current
    val millis = remember(context) { undoMillis(context) }
    Box(modifier.fillMaxSize().background(Tokens.Colors.surfacePage)) {
        // The keyboard lifts the form and Save above it; TalkBack cannot leave an open sheet for the form behind it.
        Column(Modifier.fillMaxSize().imePadding().semantics { if (ui.sheet != null) hideFromAccessibility() }) {
            HeaderRow(ui.title, clock = null, onBack = events::back, onFinish = null, modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars))
            Column(
                Modifier
                    .testTag("routine-editor")
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Theme.space.gutter),
                verticalArrangement = Arrangement.spacedBy(Theme.space.section),
            ) {
                NameField(ui, events)
                Column(Modifier.testTag("field:days"), verticalArrangement = Arrangement.spacedBy(Theme.space.eyebrow)) {
                    FieldLabel("Days")
                    DayToggles(ui.weekdays, events::days)
                    StoneText("On these days it shows on Start.", style = secondary)
                }
                Column(Modifier.testTag("field:items"), verticalArrangement = Arrangement.spacedBy(Theme.space.eyebrow)) {
                    FieldLabel("Exercises")
                    ReorderList(ui.items, key = { it.key }, onMove = events::move) { e, handle ->
                        ItemRow(e, ui.items.indexOf(e), events) { DragHandle("Move ${e.item.exerciseName}", handle) }
                    }
                    ui.itemsError?.let { ErrorLine(it) }
                    FlatRow(Modifier.testTag("add-exercise"), onClick = events::addExercise) {
                        StoneIcon(R.drawable.ic_plus)
                        StoneText("Add an exercise", Modifier.weight(1f), style = Theme.type.body)
                    }
                }
                if (ui.canArchive) {
                    Pill("Archive", onClick = events::archive, quiet = true, modifier = Modifier.testTag("archive"))
                }
                Spacer(Modifier.height(Theme.space.gap))
            }
            if (ui.undo != null) {
                UndoBar(
                    ui.undo,
                    onUndo = events::undoRemove,
                    onGone = events::undoGone,
                    millis = millis,
                    modifier = Modifier.carvedLine(CarvedEdge.Top).padding(horizontal = Theme.space.gutter, vertical = Theme.space.padY),
                )
            }
            BottomZone { MainBar("Save", onClick = events::save) }
        }
        // The sheet keeps its content while it slides away after ui.sheet is cleared.
        val shown = remember { mutableStateOf<RoutineSheet?>(null) }
        if (ui.sheet != null) shown.value = ui.sheet
        val sheet = shown.value
        val item = (sheet as? RoutineSheet.Item)?.let { ui.items.getOrNull(it.index)?.item }
        val title = when (sheet) {
            is RoutineSheet.Item -> item?.exerciseName.orEmpty()
            RoutineSheet.Discard -> "Discard your changes?"
            null -> ""
        }
        val choosing = (ui.sheet as? RoutineSheet.Item)?.choosingRest == true
        // Back from the rest list goes back to the values; from the values, it closes them.
        BottomSheet(ui.sheet != null, title = title, onDismiss = { if (choosing) events.chooseRest(false) else events.closeSheet() }) {
            when (sheet) {
                is RoutineSheet.Item -> if (item != null) {
                    RoutineItemSheet(
                        item,
                        sheet.exerciseRest,
                        onChange = { events.item(sheet.index, it) },
                        onDone = events::closeSheet,
                        choosingRest = sheet.choosingRest,
                        onChooseRest = events::chooseRest,
                    )
                }
                RoutineSheet.Discard -> {
                    SheetTitle(title)
                    DiscardSheet(events::discard, events::closeSheet)
                }
                null -> Spacer(Modifier.heightIn(min = Theme.size.hit))
            }
        }
    }
}
