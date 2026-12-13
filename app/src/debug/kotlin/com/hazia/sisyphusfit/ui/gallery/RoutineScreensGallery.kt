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
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import com.hazia.sisyphusfit.data.Exercise
import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.data.ListedRoutine
import com.hazia.sisyphusfit.data.Routine
import com.hazia.sisyphusfit.data.RoutineItem
import com.hazia.sisyphusfit.ui.AppTabs
import com.hazia.sisyphusfit.ui.MoreEvents
import com.hazia.sisyphusfit.ui.MoreScreen
import com.hazia.sisyphusfit.ui.routines.AddExercisesSheet
import com.hazia.sisyphusfit.ui.routines.EditorItem
import com.hazia.sisyphusfit.ui.routines.RoutineEditorEvents
import com.hazia.sisyphusfit.ui.routines.RoutineEditorScreen
import com.hazia.sisyphusfit.ui.routines.RoutineEditorUi
import com.hazia.sisyphusfit.ui.routines.RoutineListSection
import com.hazia.sisyphusfit.ui.routines.RoutineListUi
import com.hazia.sisyphusfit.ui.routines.RoutineSheet
import com.hazia.sisyphusfit.ui.routines.routineTitle
import com.hazia.sisyphusfit.ui.stone.ChoiceChip
import com.hazia.sisyphusfit.ui.stone.Segmented
import com.hazia.sisyphusfit.ui.stone.TabBar
import com.hazia.sisyphusfit.ui.theme.DensityMode
import com.hazia.sisyphusfit.ui.theme.SisyphusTheme
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens
import com.hazia.sisyphusfit.ui.theme.stoneEdgeToEdge

/** Sample data for the routine screens: the gallery, the goldens and the gate tests show the same pages. */
object RoutineSamples {
    private fun item(
        name: String,
        kind: ExerciseKind = ExerciseKind.DYNAMIC,
        sets: Int = 0,
        reps: Int? = null,
        grams: Long? = null,
        seconds: Int? = null,
        sided: Boolean = false,
        rest: Int? = null,
    ) = RoutineItem(null, "e-$name", name, kind, sided, sets, reps, grams, seconds, null, rest)

    val squat = item("Squat", sets = 3, reps = 10, grams = 40_000, rest = 60)
    val plank = item("Plank", ExerciseKind.ISOMETRIC, sets = 3, seconds = 45)
    val lunge = item("Lunge", sets = 3, reps = 8, sided = true)
    private val calf = item("Calf raise", sets = 4, reps = 15)
    private val press = item("Bench press", sets = 3, reps = 8, grams = 60_000, rest = 120)
    private val row = item("Bent-over row", sets = 3, reps = 10)

    private fun listed(id: String, name: String, days: Int, position: Int, started: Long?, archived: Boolean = false, vararg items: RoutineItem) =
        ListedRoutine(Routine(id, name, days, archived, items.toList()), position, started)

    // Days as `routine.weekdays`: bit 0 Monday ... bit 6 Sunday (SPEC:R28).
    val list = RoutineListUi(
        rows = listOf(
            listed("r1", "Legs", 0b0001001, 3, started = 200, items = arrayOf(squat, lunge, calf)),
            listed("r2", "", 0, 2, started = 100, items = arrayOf(squat, plank, lunge)),
            listed("r3", "Core", 0b0000010, 1, started = null, items = arrayOf(plank)),
        ),
        archived = emptyList(),
        undo = null,
    )
    val withArchived = list.copy(archived = listOf(listed("r4", "Upper body", 0b0010010, 0, started = 50, archived = true, items = arrayOf(press, row))))
    val empty = RoutineListUi(emptyList(), emptyList(), undo = null)

    private fun rows(vararg items: RoutineItem) = items.mapIndexed { i, it -> EditorItem(i.toLong(), it) }

    val newForm = RoutineEditorUi(title = "New routine", name = "", weekdays = 0, items = emptyList())

    /** "Save as a routine" (SPEC:R131): the session's exercises with their logged numbers, no name, no days. */
    val fromSession = newForm.copy(items = rows(squat, plank, lunge))

    val legs = RoutineEditorUi(
        title = "Legs", name = "Legs", weekdays = 0b0001001, items = rows(squat, lunge, calf), canArchive = true,
    )
    private val unnamed = Routine("r2", "", 0, false, listOf(squat, plank, lunge))
    val unnamedForm = RoutineEditorUi(title = routineTitle(unnamed), name = "", weekdays = 0, items = rows(squat, plank, lunge), canArchive = true)

    /** A routine longer than the screen: the list scrolls under the handles. */
    val long = legs.copy(
        title = "Full body", name = "Full body",
        items = rows(squat, plank, lunge, calf, press, row, squat.copy(exerciseId = "e-Squat2"), plank.copy(exerciseId = "e-Plank2")),
    )

    /** The exercise's own rest, as the values sheet names it (SPEC:R133). */
    const val OWN_REST = 60

    val Pages = listOf(
        "List", "Empty", "Archived", "New", "From session", "Legs", "Unnamed", "Long", "Name taken", "No exercise", "Removed",
        "Discard", "Sheet Dynamic", "Sheet Isometric", "Sheet sided", "Sheet rest", "More", "More undo", "Add",
    )

    private fun exercise(name: String, kind: ExerciseKind = ExerciseKind.DYNAMIC) =
        Exercise("e-$name", name, kind, sided = false, showPartialReps = false, modules = emptySet())

    /** The add sheet's rows (provisional, SPEC:R132): every exercise in use, Squat ticked. */
    val choices = listOf(exercise("Bench press"), exercise("Lunge"), exercise("Plank", ExerciseKind.ISOMETRIC), exercise("Squat"))

    object NoMore : MoreEvents {
        override fun newExercise() = Unit
        override fun openExercise(id: String) = Unit
        override fun bringBackExercise(id: String) = Unit
        override fun undoExercise() = Unit
        override fun exerciseUndoGone() = Unit
        override fun newRoutine() = Unit
        override fun openRoutine(id: String) = Unit
        override fun startRoutine(id: String) = Unit
        override fun bringBackRoutine(id: String) = Unit
        override fun undoRoutine() = Unit
        override fun routineUndoGone() = Unit
    }

    fun formFor(page: String): RoutineEditorUi = when (page) {
        "New" -> newForm
        "From session" -> fromSession
        "Legs" -> legs
        "Unnamed" -> unnamedForm
        "Long" -> long
        "Name taken" -> fromSession.copy(name = "legs", nameError = "You already have a routine called Legs.")
        "No exercise" -> newForm.copy(name = "Push", itemsError = "Add an exercise first.")
        "Removed" -> legs.copy(items = legs.items.drop(1), undo = "Squat removed")
        "Discard" -> legs.copy(sheet = RoutineSheet.Discard)
        "Sheet Dynamic" -> fromSession.copy(sheet = RoutineSheet.Item(0, OWN_REST))
        "Sheet Isometric" -> fromSession.copy(sheet = RoutineSheet.Item(1, OWN_REST))
        "Sheet sided" -> fromSession.copy(sheet = RoutineSheet.Item(2, null))
        "Sheet rest" -> fromSession.copy(sheet = RoutineSheet.Item(0, OWN_REST, choosingRest = true))
        else -> error(page)
    }

    /** One page, as the tests show it: More's routines with the tab bar, or the editor in place of it. */
    @Composable
    fun Page(index: Int) {
        val page = Pages[index]
        Column(Modifier.fillMaxSize().background(Tokens.Colors.surfacePage)) {
            when (page) {
                "List", "Empty", "Archived" -> {
                    val ui = when (page) { "List" -> list; "Empty" -> empty; else -> withArchived }
                    MoreSection(ui, Modifier.weight(1f))
                    TabBar(AppTabs, 3, {})
                }
                // More as the app shows it (SPEC:R130): the exercises, then the routines, in one scroll.
                "More", "More undo" -> {
                    val routines = if (page == "More") withArchived else list.copy(undo = "Archived Upper body")
                    MoreScreen(ExerciseSamples.list, routines, NoMore, Modifier.weight(1f).windowInsetsPadding(WindowInsets.statusBars))
                    TabBar(AppTabs, 3, {})
                }
                "Add" -> Box(Modifier.fillMaxSize()) {
                    RoutineEditorScreen(fromSession, NoEvents)
                    AddExercisesSheet(true, choices, picked = listOf("e-Squat"), onToggle = {}, onDone = {}, onDismiss = {})
                }
                // Keyed so each page opens fresh: focus the name box took on "Name taken" stays behind otherwise.
                else -> key(page) { RoutineEditorScreen(formFor(page), NoEvents) }
            }
        }
    }

    /** The section as More scrolls it, below the exercises (SPEC:R130). */
    @Composable
    fun MoreSection(ui: RoutineListUi, modifier: Modifier = Modifier, onNew: () -> Unit = {}, onOpen: (String) -> Unit = {}) {
        Column(
            modifier
                .testTag("more-scroll")
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(Theme.space.gutter),
        ) {
            RoutineListSection(ui, onNew = onNew, onOpen = onOpen, onStart = {}, onBringBack = {})
        }
    }

    object NoEvents : RoutineEditorEvents {
        override fun name(value: String) = Unit
        override fun days(weekdays: Int) = Unit
        override fun move(from: Int, to: Int) = Unit
        override fun remove(index: Int) = Unit
        override fun undoRemove() = Unit
        override fun undoGone() = Unit
        override fun open(index: Int) = Unit
        override fun item(index: Int, item: RoutineItem) = Unit
        override fun chooseRest(on: Boolean) = Unit
        override fun addExercise() = Unit
        override fun save() = Unit
        override fun archive() = Unit
        override fun back() = Unit
        override fun closeSheet() = Unit
        override fun discard() = Unit
    }
}

/** Debug only: the routine screens with sample data, to judge and try on the phone at true size (SPEC:R55). */
class RoutineGalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        stoneEdgeToEdge()
        setContent { RoutineGallery() }
    }
}

private val FONT_SCALES = listOf(1f, 1.3f, 2f)

/** An editor that answers its own events, so every control can be tried; nothing is saved. */
private class TryRoutine(start: RoutineEditorUi, private val leave: () -> Unit) : RoutineEditorEvents {
    var ui by mutableStateOf(start)
    private val initial = start
    private var removed: Pair<Int, EditorItem>? = null
    private var next = 100L

    override fun name(value: String) { ui = ui.copy(name = value, nameError = null) }
    override fun days(weekdays: Int) { ui = ui.copy(weekdays = weekdays) }
    override fun move(from: Int, to: Int) {
        ui = ui.copy(items = ui.items.toMutableList().apply { add(to, removeAt(from)) })
    }
    override fun remove(index: Int) {
        val gone = ui.items[index]
        removed = index to gone
        ui = ui.copy(items = ui.items.filterIndexed { i, _ -> i != index }, undo = "${gone.item.exerciseName} removed")
    }
    override fun undoRemove() {
        removed?.let { (i, e) -> ui = ui.copy(items = ui.items.toMutableList().apply { add(i.coerceAtMost(size), e) }) }
        undoGone()
    }
    override fun undoGone() { removed = null; ui = ui.copy(undo = null) }
    override fun open(index: Int) { ui = ui.copy(sheet = RoutineSheet.Item(index, RoutineSamples.OWN_REST)) }
    override fun item(index: Int, item: RoutineItem) {
        ui = ui.copy(items = ui.items.mapIndexed { i, e -> if (i == index) e.copy(item = item) else e })
    }
    override fun chooseRest(on: Boolean) {
        (ui.sheet as? RoutineSheet.Item)?.let { ui = ui.copy(sheet = it.copy(choosingRest = on)) }
    }
    override fun addExercise() {
        val added = RoutineSamples.plank.copy(exerciseName = "Plank ${next - 99}")
        ui = ui.copy(items = ui.items + EditorItem(next++, added), itemsError = null)
    }
    override fun save() {
        ui = when {
            ui.items.isEmpty() -> ui.copy(itemsError = "Add an exercise first.")
            ui.name.trim().equals("legs", ignoreCase = true) && initial.name != "Legs" -> ui.copy(nameError = "You already have a routine called Legs.")
            else -> { leave(); ui }
        }
    }
    override fun archive() = leave()
    override fun back() { if (ui.copy(sheet = null, undo = null) != initial) ui = ui.copy(sheet = RoutineSheet.Discard) else leave() }
    override fun closeSheet() { ui = ui.copy(sheet = null) }
    override fun discard() = leave()
}

@Composable
private fun RoutineGallery() {
    var density by remember { mutableStateOf(DensityMode.Balanced) }
    var scale by remember { mutableIntStateOf(-1) }
    var page by remember { mutableIntStateOf(0) }
    var editor by remember { mutableStateOf<TryRoutine?>(null) }
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val scaled = if (scale < 0) LocalDensity.current else remember(scale, config) {
        Density(context.createConfigurationContext(android.content.res.Configuration(config).apply { fontScale = FONT_SCALES[scale] }))
    }
    fun open(ui: RoutineEditorUi) { editor = TryRoutine(ui, leave = { editor = null }) }
    CompositionLocalProvider(LocalDensity provides scaled) {
        SisyphusTheme(density) {
            Box(Modifier.fillMaxSize().background(Tokens.Colors.surfacePage)) {
                val e = editor
                if (e != null) {
                    BackHandler { e.back() }
                    RoutineEditorScreen(e.ui, e)
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Column(Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = Theme.space.gutter)) {
                            Segmented(listOf("Balanced", "Compact"), density.ordinal, { density = DensityMode.entries[it] })
                            Segmented(listOf("Phone", "1.0", "1.3", "2.0"), scale + 1, { scale = it - 1 })
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Theme.space.gap)) {
                                listOf("List", "Empty", "Archived").forEachIndexed { i, name -> ChoiceChip(name, page == i, onToggle = { page = i }) }
                                ChoiceChip("From session", false, onToggle = { open(RoutineSamples.fromSession) })
                            }
                        }
                        val ui = when (page) { 0 -> RoutineSamples.list; 1 -> RoutineSamples.empty; else -> RoutineSamples.withArchived }
                        RoutineSamples.MoreSection(
                            ui,
                            Modifier.weight(1f),
                            onNew = { open(RoutineSamples.newForm) },
                            onOpen = { id ->
                                val r = ui.rows.first { it.routine.id == id }.routine
                                open(
                                    RoutineEditorUi(
                                        title = routineTitle(r), name = r.name, weekdays = r.weekdays,
                                        items = r.items.mapIndexed { i, it -> EditorItem(i.toLong(), it) }, canArchive = true,
                                    ),
                                )
                            },
                        )
                        TabBar(AppTabs, 3, {})
                    }
                }
            }
        }
    }
}
