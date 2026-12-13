package com.hazia.sisyphusfit.ui.routines

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hazia.sisyphusfit.data.Exercise
import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.data.ExerciseStore
import com.hazia.sisyphusfit.data.Routine
import com.hazia.sisyphusfit.data.RoutineItem
import com.hazia.sisyphusfit.data.RoutineNameCheck
import com.hazia.sisyphusfit.data.RoutineStore
import com.hazia.sisyphusfit.ui.container
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** How the editor is left; the screen's route acts on it once. An archive is done by the list, which owns its Undo (SPEC:R129). */
sealed interface RoutineExit {
    data class Saved(val id: String, val title: String) : RoutineExit
    data object Left : RoutineExit
    data class Archived(val id: String, val title: String) : RoutineExit
}

/** What the person edits: compared with what was loaded to tell unsaved changes (SPEC:R132), and kept across process death. */
private data class Draft(val name: String = "", val weekdays: Int = 0, val items: List<RoutineItem> = emptyList())

private fun draftOf(r: Routine) = Draft(r.name, r.weekdays, r.items)

private fun draftOf(ui: RoutineEditorUi) = Draft(ui.name, ui.weekdays, ui.items.map { it.item })

/**
 * The routine editor (SPEC:R132, SPEC:R133) for the routine [id], or a new one when it is null; a new one made from the
 * session [fromSession] starts with its exercises and numbers (SPEC:R131), filled once: the draft then lives in [saved],
 * so process death keeps it and a second fill never overwrites the person's edits. [state] is null while it loads.
 * [adding] asks the screen for the add sheet; its pick comes back through [addExercises].
 */
class RoutineEditorViewModel(
    private val routines: RoutineStore,
    private val exercises: ExerciseStore,
    private val saved: SavedStateHandle,
    private val id: String?,
    private val fromSession: String?,
) : ViewModel(), RoutineEditorEvents {
    private val _state = MutableStateFlow<RoutineEditorUi?>(null)
    val state: StateFlow<RoutineEditorUi?> = _state

    private val _exit = MutableStateFlow<RoutineExit?>(null)
    val exit: StateFlow<RoutineExit?> = _exit

    private val _adding = MutableStateFlow(false)
    val adding: StateFlow<Boolean> = _adding

    /** What the add sheet offers: every exercise in use (provisional, until R100's sheet is built). */
    val choices: StateFlow<List<Exercise>> = exercises.active().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var stored: Routine? = null
    private var loaded = Draft()
    private var nextKey = 0L
    private var saving = false

    /** The exercises being read for the last pick; a save waits for them, so a pick then Save keeps both. */
    private var appending: Job? = null

    /** The exercise taken out last and where it stood, while its Undo shows (SPEC:R129). */
    private var removed: Pair<Int, EditorItem>? = null

    /** Each exercise's own rest, for the values sheet's "Exercise's own (60 s)" (SPEC:R133). */
    private val rests = mutableMapOf<String, Int?>()

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val r = id?.let { routines.byId(it) }
        if (id != null && r == null) {
            _exit.value = RoutineExit.Left
            return
        }
        stored = r
        loaded = r?.let(::draftOf) ?: Draft()
        val d = readDraft() ?: fromSession?.takeIf { r == null }?.let { draftOf(routines.draftFromSession(it)) } ?: loaded
        d.items.map { it.exerciseId }.distinct().forEach { e -> rests[e] = exercises.byId(e)?.restSeconds }
        // Kept before it shows: a process death after the screen has the draft still finds it.
        writeDraft(d)
        _state.value = RoutineEditorUi(
            title = r?.let(::routineTitle) ?: "New routine",
            name = d.name,
            weekdays = d.weekdays,
            items = d.items.map(::keyed),
            canArchive = r != null,
        )
    }

    private fun keyed(item: RoutineItem) = EditorItem(nextKey++, item)

    private fun change(block: (RoutineEditorUi) -> RoutineEditorUi) {
        val ui = _state.value ?: return
        val next = block(ui)
        writeDraft(draftOf(next))
        _state.value = next
    }

    private fun sheet(sheet: RoutineSheet?) = change { it.copy(sheet = sheet) }

    override fun name(value: String) = change { it.copy(name = value, nameError = null) }

    override fun days(weekdays: Int) = change { it.copy(weekdays = weekdays) }

    override fun move(from: Int, to: Int) = change { ui ->
        if (from !in ui.items.indices || to !in ui.items.indices) return@change ui
        ui.copy(items = ui.items.toMutableList().apply { add(to, removeAt(from)) })
    }

    // SPEC:R129: out at once; a second removal makes the first final.
    override fun remove(index: Int) = change { ui ->
        val gone = ui.items.getOrNull(index) ?: return@change ui
        removed = index to gone
        ui.copy(items = ui.items - gone, undo = "${gone.item.exerciseName} removed", sheet = null)
    }

    // Back in its place with its values; the place is clamped if rows moved meanwhile.
    override fun undoRemove() {
        val (index, item) = removed ?: return
        removed = null
        change { ui -> ui.copy(items = ui.items.toMutableList().apply { add(index.coerceAtMost(size), item) }, undo = null, itemsError = null) }
    }

    override fun undoGone() {
        removed = null
        change { it.copy(undo = null) }
    }

    override fun open(index: Int) {
        val item = _state.value?.items?.getOrNull(index)?.item ?: return
        sheet(RoutineSheet.Item(index, rests[item.exerciseId]))
    }

    override fun item(index: Int, item: RoutineItem) = change { ui ->
        if (index !in ui.items.indices) return@change ui
        ui.copy(items = ui.items.mapIndexed { i, e -> if (i == index) e.copy(item = item) else e })
    }

    override fun chooseRest(on: Boolean) = change { ui ->
        (ui.sheet as? RoutineSheet.Item)?.let { ui.copy(sheet = it.copy(choosingRest = on)) } ?: ui
    }

    override fun addExercise() {
        _adding.value = true
    }

    /**
     * SPEC:R133: the exercises picked in the add sheet, appended in the order given with nothing set and the exercise's
     * own rest; an empty pick only closes the sheet. An exercise gone meanwhile is left out.
     */
    fun addExercises(ids: List<String>) {
        _adding.value = false
        if (ids.isEmpty()) return
        val before = appending
        appending = viewModelScope.launch {
            before?.join()
            val picked = ids.mapNotNull { exercises.byId(it) }
            picked.forEach { rests[it.id] = it.restSeconds }
            val items = picked.map { e ->
                RoutineItem(null, e.id, e.name, e.kind, e.sided, 0, null, null, null, null, null)
            }
            change { ui -> ui.copy(items = ui.items + items.map(::keyed), itemsError = null) }
        }
    }

    // Once a save succeeds, `saving` stays set: the editor is leaving, and a second tap must not find its own name taken.
    override fun save() {
        if (_state.value == null || saving) return
        saving = true
        viewModelScope.launch {
            var done = false
            try {
                appending?.join()
                val ui = _state.value ?: return@launch
                if (!refused(ui)) {
                    val routine = Routine(id, ui.name.trim(), ui.weekdays, archived = stored?.archived ?: false, items = ui.items.map { it.item })
                    try {
                        val savedId = routines.save(routine)
                        done = true
                        _exit.value = RoutineExit.Saved(savedId, routineTitle(routine))
                    } catch (_: IllegalArgumentException) {
                        // The name was taken between the check and the write: say by what.
                        refused(ui)
                    }
                }
            } finally {
                if (!done) saving = false
            }
        }
    }

    /** SPEC:R132: both refusals at once, so one tap shows everything to mend. */
    private suspend fun refused(ui: RoutineEditorUi): Boolean {
        val noItems = ui.items.isEmpty()
        val taken = routines.checkName(ui.name, exceptId = id) as? RoutineNameCheck.Taken
        // Before the error shows: a person who mends the form at once can save again.
        if (noItems || taken != null) saving = false
        change {
            it.copy(
                itemsError = if (noItems) "Add an exercise first." else null,
                nameError = taken?.let { t -> "You already have a routine called ${t.name}." },
            )
        }
        return noItems || taken != null
    }

    override fun archive() {
        val r = stored ?: return
        _exit.value = RoutineExit.Archived(checkNotNull(r.id), routineTitle(r))
    }

    override fun back() {
        val ui = _state.value
        if (ui != null && draftOf(ui) != loaded) sheet(RoutineSheet.Discard) else _exit.value = RoutineExit.Left
    }

    override fun closeSheet() = sheet(null)

    override fun discard() {
        _exit.value = RoutineExit.Left
    }

    private fun writeDraft(d: Draft) {
        saved[NAME] = d.name
        saved[DAYS] = d.weekdays
        val items = d.items
        saved[ITEM_IDS] = items.map { it.id.orEmpty() }.toTypedArray()
        saved[EXERCISE_IDS] = items.map { it.exerciseId }.toTypedArray()
        saved[EXERCISE_NAMES] = items.map { it.exerciseName }.toTypedArray()
        saved[KINDS] = items.map { it.kind.name }.toTypedArray()
        saved[SIDED] = items.map { it.sided }.toBooleanArray()
        saved[SETS] = items.map { it.targetSets }.toIntArray()
        saved[REPS] = items.map { it.targetReps ?: NONE }.toIntArray()
        saved[WEIGHTS] = items.map { it.targetWeightGrams ?: NONE.toLong() }.toLongArray()
        saved[SECONDS] = items.map { it.targetSeconds ?: NONE }.toIntArray()
        saved[DISTANCES] = items.map { it.targetDistanceMetres ?: NONE }.toIntArray()
        saved[RESTS] = items.map { it.restSeconds ?: NONE }.toIntArray()
    }

    // Every stored value is 0 or more, so NONE stands for null.
    private fun readDraft(): Draft? {
        val name = saved.get<String>(NAME) ?: return null
        val exerciseIds = saved.get<Array<String>>(EXERCISE_IDS).orEmpty()
        val itemIds = saved.get<Array<String>>(ITEM_IDS).orEmpty()
        val names = saved.get<Array<String>>(EXERCISE_NAMES).orEmpty()
        val kinds = saved.get<Array<String>>(KINDS).orEmpty()
        val sided = saved.get<BooleanArray>(SIDED) ?: BooleanArray(0)
        val sets = saved.get<IntArray>(SETS) ?: IntArray(0)
        val reps = saved.get<IntArray>(REPS) ?: IntArray(0)
        val weights = saved.get<LongArray>(WEIGHTS) ?: LongArray(0)
        val seconds = saved.get<IntArray>(SECONDS) ?: IntArray(0)
        val distances = saved.get<IntArray>(DISTANCES) ?: IntArray(0)
        val restList = saved.get<IntArray>(RESTS) ?: IntArray(0)
        fun Int.orNull() = takeIf { it != NONE }
        val items = exerciseIds.indices.mapNotNull { i ->
            val kind = ExerciseKind.entries.firstOrNull { it.name == kinds.getOrNull(i) } ?: return@mapNotNull null
            RoutineItem(
                id = itemIds.getOrNull(i)?.ifEmpty { null },
                exerciseId = exerciseIds[i],
                exerciseName = names.getOrNull(i).orEmpty(),
                kind = kind,
                sided = sided.getOrElse(i) { false },
                targetSets = sets.getOrElse(i) { 0 },
                targetReps = reps.getOrElse(i) { NONE }.orNull(),
                targetWeightGrams = weights.getOrElse(i) { NONE.toLong() }.takeIf { it != NONE.toLong() },
                targetSeconds = seconds.getOrElse(i) { NONE }.orNull(),
                targetDistanceMetres = distances.getOrElse(i) { NONE }.orNull(),
                restSeconds = restList.getOrElse(i) { NONE }.orNull(),
            )
        }
        return Draft(name, saved.get<Int>(DAYS) ?: 0, items)
    }

    companion object {
        // Prefixed: the route's own arguments share this handle.
        private const val NAME = "routine.name"
        private const val DAYS = "routine.days"
        private const val ITEM_IDS = "routine.itemIds"
        private const val EXERCISE_IDS = "routine.exerciseIds"
        private const val EXERCISE_NAMES = "routine.exerciseNames"
        private const val KINDS = "routine.kinds"
        private const val SIDED = "routine.sided"
        private const val SETS = "routine.sets"
        private const val REPS = "routine.reps"
        private const val WEIGHTS = "routine.weights"
        private const val SECONDS = "routine.seconds"
        private const val DISTANCES = "routine.distances"
        private const val RESTS = "routine.rests"
        private const val NONE = -1

        fun factory(id: String?, fromSession: String?): ViewModelProvider.Factory = viewModelFactory {
            initializer { RoutineEditorViewModel(container.routines, container.exercises, createSavedStateHandle(), id, fromSession) }
        }
    }
}
