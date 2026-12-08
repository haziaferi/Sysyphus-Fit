package com.hazia.sisyphusfit.ui.gallery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.hazia.sisyphusfit.core.Module
import com.hazia.sisyphusfit.data.Category
import com.hazia.sisyphusfit.data.Exercise
import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.data.ListedExercise
import com.hazia.sisyphusfit.data.moreGroups
import com.hazia.sisyphusfit.ui.AppTabs
import com.hazia.sisyphusfit.ui.exercises.EditorEvents
import com.hazia.sisyphusfit.ui.exercises.EditorSheet
import com.hazia.sisyphusfit.ui.exercises.EditorUi
import com.hazia.sisyphusfit.ui.exercises.PendingChange
import com.hazia.sisyphusfit.ui.exercises.ExerciseEditorScreen
import com.hazia.sisyphusfit.ui.exercises.ExerciseListScreen
import com.hazia.sisyphusfit.ui.exercises.ExerciseListUi
import com.hazia.sisyphusfit.ui.stone.ChoiceChip
import com.hazia.sisyphusfit.ui.stone.Segmented
import com.hazia.sisyphusfit.ui.stone.TabBar
import com.hazia.sisyphusfit.ui.theme.DensityMode
import com.hazia.sisyphusfit.ui.theme.SisyphusTheme
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens
import com.hazia.sisyphusfit.ui.theme.stoneEdgeToEdge

/** Sample data for the exercise screens: the gallery, the goldens and the gate tests show the same pages. */
object ExerciseSamples {
    private val legs = Category("c1", "legs")
    private val freeWeights = Category("c2", "free weights")
    private val core = Category("c3", "core")
    val categories = listOf(core, freeWeights, legs, Category("c4", "push"))

    private fun ex(id: String, name: String, vararg m: Module, used: Long? = null, archived: Boolean = false, kind: ExerciseKind = ExerciseKind.DYNAMIC) =
        ListedExercise(Exercise(id, name, kind, false, false, m.toSet(), archived = archived), used)

    val list = ExerciseListUi(
        moreGroups(
            listOf(
                ex("e1", "Squat", Module.STRENGTH, used = 30),
                ex("e2", "Bench press", Module.STRENGTH, used = 20),
                ex("e3", "Turkish get-up", Module.STRENGTH, Module.MOBILITY_BALANCE, used = 10),
                ex("e4", "Plank", Module.STRENGTH, kind = ExerciseKind.ISOMETRIC),
                ex("e5", "Farmer carry", kind = ExerciseKind.TIMED),
                ex("e6", "Dip", Module.STRENGTH, used = 5, archived = true),
            ),
        ),
        undo = null,
    )
    val empty = ExerciseListUi(emptyList(), undo = null)

    // The modules the person chose (SPEC:R102): Strength, Mobility and balance.
    private val chosen = listOf(Module.STRENGTH, Module.MOBILITY_BALANCE)

    val newForm = EditorUi(
        title = "New exercise", name = "", kind = ExerciseKind.DYNAMIC, sided = false, showPartialReps = false,
        modulesOffered = chosen, modules = emptySet(), categories = emptyList(), restSeconds = null, note = "",
    )
    val loggedForm = EditorUi(
        title = "Squat", name = "Squat", kind = ExerciseKind.DYNAMIC, sided = false, showPartialReps = true,
        modulesOffered = chosen, modules = setOf(Module.STRENGTH), categories = listOf(freeWeights, legs), restSeconds = 120,
        note = "Brace before each rep.\nHeels down, knees out.", canArchive = true,
    )

    val Pages = listOf(
        "List", "Empty", "Undo", "New", "Logged", "Name taken", "Archived name", "Type", "Categories", "Rest", "Discard", "Confirm", "Confirm sides",
    )

    private fun formFor(page: String): EditorUi = when (page) {
        "New" -> newForm
        "Logged" -> loggedForm
        "Name taken" -> newForm.copy(name = "plank", nameError = "You already have an exercise called Plank.")
        "Archived name" -> newForm.copy(name = "Dip", nameError = "You have an archived exercise called Dip.", bringBackId = "e6")
        "Type" -> newForm.copy(sheet = EditorSheet.Kind)
        "Categories" -> loggedForm.copy(sheet = EditorSheet.Categories(categories, "co"))
        "Rest" -> loggedForm.copy(sheet = EditorSheet.Rest)
        "Discard" -> loggedForm.copy(sheet = EditorSheet.Discard)
        "Confirm" -> loggedForm.copy(sheet = EditorSheet.Confirm("Squat", 20, PendingChange.Kind(ExerciseKind.TIMED)))
        "Confirm sides" -> loggedForm.copy(sheet = EditorSheet.Confirm("Squat", 20, PendingChange.Sided(false)))
        else -> error(page)
    }

    /** One page, as the tests show it: the list with the tab bar, or the editor in place of it. */
    @Composable
    fun Page(index: Int) {
        val page = Pages[index]
        Column(Modifier.fillMaxSize().background(Tokens.Colors.surfacePage)) {
            when (page) {
                "List", "Empty", "Undo" -> {
                    val ui = when (page) { "List" -> list; "Empty" -> empty; else -> list.copy(undo = "Archived Dip") }
                    ExerciseListScreen(ui, {}, {}, {}, {}, {}, Modifier.weight(1f))
                    TabBar(AppTabs, 3, {})
                }
                // Keyed so each page opens fresh: focus the name box took on "Name taken" stays behind otherwise.
                else -> key(page) { ExerciseEditorScreen(formFor(page), NoEvents) }
            }
        }
    }

    object NoEvents : EditorEvents {
        override fun name(value: String) = Unit
        override fun changeKind() = Unit
        override fun pickKind(kind: ExerciseKind) = Unit
        override fun sided(on: Boolean) = Unit
        override fun partial(on: Boolean) = Unit
        override fun module(module: Module) = Unit
        override fun openCategories() = Unit
        override fun query(text: String) = Unit
        override fun category(category: Category) = Unit
        override fun createCategory(name: String) = Unit
        override fun openRest() = Unit
        override fun rest(seconds: Int?) = Unit
        override fun note(text: String) = Unit
        override fun save() = Unit
        override fun archive() = Unit
        override fun back() = Unit
        override fun bringBack(id: String) = Unit
        override fun closeSheet() = Unit
        override fun discard() = Unit
        override fun confirm() = Unit
    }
}

/** Debug only: the exercise screens with sample data, to judge and try on the phone at true size (SPEC:R55). */
class ExerciseGalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        stoneEdgeToEdge()
        setContent { ExerciseGallery() }
    }
}

private val FONT_SCALES = listOf(1f, 1.3f, 2f)

/** An editor that answers its own events, so every control can be tried; nothing is saved. */
private class TryEditor(start: EditorUi, private val leave: () -> Unit, private val archived: () -> Unit) : EditorEvents {
    var ui by mutableStateOf(start)
    private val initial = start
    private var all = ExerciseSamples.categories
    private val logged = start.canArchive

    private fun ask(change: PendingChange) { ui = ui.copy(sheet = EditorSheet.Confirm(initial.name, 20, change)) }
    override fun name(value: String) { ui = ui.copy(name = value, nameError = null, bringBackId = null) }
    override fun changeKind() { ui = ui.copy(sheet = EditorSheet.Kind) }
    override fun pickKind(kind: ExerciseKind) {
        if (logged && kind != initial.kind) ask(PendingChange.Kind(kind))
        else ui = ui.copy(kind = kind, showPartialReps = ui.showPartialReps && kind == ExerciseKind.DYNAMIC, sheet = null)
    }
    override fun sided(on: Boolean) { if (logged) ask(PendingChange.Sided(on)) else ui = ui.copy(sided = on) }
    override fun partial(on: Boolean) { ui = ui.copy(showPartialReps = on) }
    override fun module(module: Module) { ui = ui.copy(modules = if (module in ui.modules) ui.modules - module else ui.modules + module) }
    override fun openCategories() { ui = ui.copy(sheet = EditorSheet.Categories(all, "")) }
    override fun query(text: String) { ui = ui.copy(sheet = EditorSheet.Categories(all, text)) }
    override fun category(category: Category) {
        val picked = if (ui.categories.any { it.id == category.id }) ui.categories.filter { it.id != category.id } else ui.categories + category
        ui = ui.copy(categories = picked.sortedBy { it.name.lowercase() })
    }
    override fun createCategory(name: String) {
        val c = Category("new-$name", name)
        all = (all + c).sortedBy { it.name.lowercase() }
        ui = ui.copy(categories = (ui.categories + c).sortedBy { it.name.lowercase() }, sheet = EditorSheet.Categories(all, ""))
    }
    override fun openRest() { ui = ui.copy(sheet = EditorSheet.Rest) }
    override fun rest(seconds: Int?) { ui = ui.copy(restSeconds = seconds, sheet = null) }
    override fun note(text: String) { ui = ui.copy(note = text) }
    override fun save() { ui = if (ui.name.isBlank()) ui.copy(nameError = "Give it a name.") else ui.copy(title = ui.name.trim()) }
    override fun archive() = archived()
    override fun back() { if (ui.copy(sheet = null) != initial.copy(sheet = null)) ui = ui.copy(sheet = EditorSheet.Discard) else leave() }
    override fun bringBack(id: String) = leave()
    override fun closeSheet() { ui = ui.copy(sheet = null) }
    override fun discard() = leave()
    override fun confirm() {
        when (val c = (ui.sheet as? EditorSheet.Confirm)?.change) {
            is PendingChange.Kind -> ui = ui.copy(kind = c.kind, showPartialReps = ui.showPartialReps && c.kind == ExerciseKind.DYNAMIC)
            is PendingChange.Sided -> ui = ui.copy(sided = c.on)
            null -> Unit
        }
        closeSheet()
    }
}

@Composable
private fun ExerciseGallery() {
    var density by remember { mutableStateOf(DensityMode.Balanced) }
    var scale by remember { mutableIntStateOf(-1) }
    var page by remember { mutableIntStateOf(0) }
    var undo by remember { mutableStateOf<String?>(null) }
    var editor by remember { mutableStateOf<TryEditor?>(null) }
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val scaled = if (scale < 0) LocalDensity.current else remember(scale, config) {
        Density(context.createConfigurationContext(android.content.res.Configuration(config).apply { fontScale = FONT_SCALES[scale] }))
    }
    fun open(ui: EditorUi) { editor = TryEditor(ui, leave = { editor = null }, archived = { editor = null; undo = "Archived ${ui.name}" }) }
    CompositionLocalProvider(LocalDensity provides scaled) {
        SisyphusTheme(density) {
            Box(Modifier.fillMaxSize().background(Tokens.Colors.surfacePage)) {
                val e = editor
                if (e != null) {
                    BackHandler { e.back() }
                    ExerciseEditorScreen(e.ui, e)
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Column(Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = Theme.space.gutter)) {
                            Segmented(listOf("Balanced", "Compact"), density.ordinal, { density = DensityMode.entries[it] })
                            Segmented(listOf("Phone", "1.0", "1.3", "2.0"), scale + 1, { scale = it - 1 })
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Theme.space.gap)) {
                                listOf("List", "Empty").forEachIndexed { i, name -> ChoiceChip(name, page == i, onToggle = { page = i }) }
                            }
                        }
                        val ui = if (page == 0) ExerciseSamples.list.copy(undo = undo) else ExerciseSamples.empty
                        ExerciseListScreen(
                            ui,
                            onNew = { open(ExerciseSamples.newForm.copy(sheet = EditorSheet.Kind)) },
                            onOpen = { id ->
                                val name = ui.groups.flatMap { it.exercises }.first { it.exercise.id == id }.exercise.name
                                open(ExerciseSamples.loggedForm.copy(title = name, name = name))
                            },
                            onBringBack = {},
                            onUndo = { undo = null },
                            onUndoGone = { undo = null },
                            modifier = Modifier.weight(1f),
                        )
                        TabBar(AppTabs, 3, {})
                    }
                }
            }
        }
    }
}
