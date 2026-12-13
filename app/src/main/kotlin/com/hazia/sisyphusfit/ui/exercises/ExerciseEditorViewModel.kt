package com.hazia.sisyphusfit.ui.exercises

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hazia.sisyphusfit.core.Module
import com.hazia.sisyphusfit.data.Category
import com.hazia.sisyphusfit.data.Exercise
import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.data.ExerciseStore
import com.hazia.sisyphusfit.data.NameCheck
import com.hazia.sisyphusfit.data.Settings
import com.hazia.sisyphusfit.ui.container
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How the editor is left; the screen's route acts on it once. An archive is done by the list, which owns its Undo (SPEC:R129). */
sealed interface EditorExit {
    data object Saved : EditorExit
    data object Left : EditorExit
    data class Archived(val id: String, val name: String) : EditorExit
}

/** What the person edits: compared with what was loaded to tell unsaved changes (SPEC:R102), and kept across process death. */
private data class Draft(
    val name: String = "",
    val kind: ExerciseKind = ExerciseKind.DYNAMIC,
    val sided: Boolean = false,
    val partial: Boolean = false,
    val modules: Set<Module> = emptySet(),
    val categories: List<Category> = emptyList(),
    val rest: Int? = null,
    val note: String = "",
)

private val byName = compareBy<Category, String>(String.CASE_INSENSITIVE_ORDER) { it.name }

private fun draftOf(e: Exercise) = Draft(e.name, e.kind, e.sided, e.showPartialReps, e.modules, e.categories, e.restSeconds, e.note.orEmpty())

private fun draftOf(ui: EditorUi) = Draft(ui.name, ui.kind, ui.sided, ui.showPartialReps, ui.modules, ui.categories, ui.restSeconds, ui.note)

/**
 * The exercise editor (SPEC:R101-R109) for the exercise [startId], or a new one when it is null. [state] is null while it
 * loads. A new exercise opens on the type sheet (SPEC:R104). The draft lives in [saved], so process death keeps it.
 */
class ExerciseEditorViewModel(
    private val exercises: ExerciseStore,
    private val settings: Settings,
    private val saved: SavedStateHandle,
    startId: String?,
) : ViewModel(), EditorEvents {
    private val _state = MutableStateFlow<EditorUi?>(null)
    val state: StateFlow<EditorUi?> = _state

    private val _exit = MutableStateFlow<EditorExit?>(null)
    val exit: StateFlow<EditorExit?> = _exit

    // "Bring it back" can switch the editor to another exercise, so the id is saved too.
    private var id: String? = if (saved.contains(ID)) saved.get<String>(ID)?.ifEmpty { null } else startId
    private var stored: Exercise? = null
    private var loaded = Draft()
    private var logged = 0
    private var allCategories: List<Category> = emptyList()
    private var saving = false
    private var creating: Job? = null

    init {
        viewModelScope.launch {
            exercises.categories().collect { all ->
                allCategories = all
                change { ui -> (ui.sheet as? EditorSheet.Categories)?.let { ui.copy(sheet = it.copy(all = all)) } ?: ui }
            }
        }
        viewModelScope.launch { load(id, restore = true) }
    }

    private suspend fun load(target: String?, restore: Boolean) {
        val e = target?.let { exercises.byId(it) }
        if (target != null && e == null) {
            _exit.value = EditorExit.Left
            return
        }
        val chosen = settings.modules().first().orEmpty()
        id = target
        stored = e
        logged = target?.let { exercises.loggedSets(it) } ?: 0
        loaded = e?.let(::draftOf) ?: Draft()
        val restored = if (restore) readDraft() else null
        val d = restored ?: loaded
        saved[ID] = target.orEmpty()
        val ui = EditorUi(
            title = e?.name ?: "New exercise",
            name = d.name,
            kind = d.kind,
            sided = d.sided,
            showPartialReps = d.partial,
            // SPEC:R102: the chosen modules, plus any the exercise already carries.
            modulesOffered = Module.entries.filter { it in chosen || it in loaded.modules },
            modules = d.modules,
            categories = d.categories,
            restSeconds = d.rest,
            note = d.note,
            canArchive = e != null,
            sheet = if (e == null && restored == null) EditorSheet.Kind else null,
        )
        _state.value = ui
        writeDraft(d)
    }

    private fun change(block: (EditorUi) -> EditorUi) {
        val ui = _state.value ?: return
        val next = block(ui)
        _state.value = next
        writeDraft(draftOf(next))
    }

    private fun sheet(sheet: EditorSheet?) = change { it.copy(sheet = sheet) }

    private fun withKind(ui: EditorUi, kind: ExerciseKind) =
        ui.copy(kind = kind, showPartialReps = ui.showPartialReps && kind == ExerciseKind.DYNAMIC, sheet = null)

    override fun name(value: String) = change { it.copy(name = value, nameError = null, bringBackId = null) }

    override fun changeKind() = sheet(EditorSheet.Kind)

    // SPEC:R101: on an exercise with logged sets, a change away from the saved type asks first.
    override fun pickKind(kind: ExerciseKind) {
        val s = stored
        if (s != null && logged > 0 && kind != s.kind && kind != _state.value?.kind) {
            sheet(EditorSheet.Confirm(s.name, logged, PendingChange.Kind(kind)))
        } else {
            change { withKind(it, kind) }
        }
    }

    override fun sided(on: Boolean) {
        val s = stored
        if (s != null && logged > 0 && on != s.sided) sheet(EditorSheet.Confirm(s.name, logged, PendingChange.Sided(on)))
        else change { it.copy(sided = on) }
    }

    override fun partial(on: Boolean) = change { it.copy(showPartialReps = on) }

    override fun module(module: Module) = change { it.copy(modules = if (module in it.modules) it.modules - module else it.modules + module) }

    override fun openCategories() = sheet(EditorSheet.Categories(allCategories, ""))

    override fun query(text: String) = sheet(EditorSheet.Categories(allCategories, text))

    override fun category(category: Category) = change { ui ->
        val picked = if (ui.categories.any { it.id == category.id }) ui.categories.filter { it.id != category.id } else ui.categories + category
        ui.copy(categories = picked.sortedWith(byName))
    }

    // SPEC:R106: made at once and picked; a name already there gives that category. The sheet is reset only if it is
    // still open.
    override fun createCategory(name: String) {
        val before = creating
        creating = viewModelScope.launch {
            before?.join()
            val made = exercises.createCategory(name)
            allCategories = (allCategories + made).distinctBy { it.id }.sortedWith(byName)
            change { ui ->
                val picked = if (ui.categories.any { it.id == made.id }) ui.categories else (ui.categories + made).sortedWith(byName)
                ui.copy(categories = picked, sheet = if (ui.sheet is EditorSheet.Categories) EditorSheet.Categories(allCategories, "") else ui.sheet)
            }
        }
    }

    override fun openRest() = sheet(EditorSheet.Rest)

    override fun rest(seconds: Int?) = change { it.copy(restSeconds = seconds, sheet = null) }

    override fun note(text: String) = change { it.copy(note = text) }

    // Once a save succeeds, `saving` stays set: the editor is leaving, and a second tap must not find its own name taken.
    override fun save() {
        if (_state.value == null || saving) return
        saving = true
        viewModelScope.launch {
            var saved = false
            try {
                // A category still being made goes in with the exercise.
                creating?.join()
                val ui = _state.value ?: return@launch
                val check = exercises.checkName(ui.name, exceptId = id)
                if (check != NameCheck.Free) {
                    refuse(check)
                    return@launch
                }
                val e = Exercise(
                    id = id.orEmpty(),
                    name = ui.name,
                    kind = ui.kind,
                    sided = ui.sided,
                    showPartialReps = ui.showPartialReps,
                    modules = ui.modules,
                    restSeconds = ui.restSeconds,
                    note = ui.note,
                    categories = ui.categories,
                )
                try {
                    if (id == null) id = exercises.create(e) else exercises.update(e)
                } catch (_: IllegalArgumentException) {
                    // The name was taken between the check and the write (SPEC:R102): say by what.
                    refuse(exercises.checkName(ui.name, exceptId = id))
                    return@launch
                }
                saved = true
                _exit.value = EditorExit.Saved
            } finally {
                if (!saved) saving = false
            }
        }
    }

    // SPEC:R102. `saving` clears before the error shows: a person who mends the name at once can save again.
    private fun refuse(check: NameCheck) {
        saving = false
        change { ui -> refused(ui, check) }
    }

    private fun refused(ui: EditorUi, check: NameCheck) =
        when (check) {
            NameCheck.Empty -> ui.copy(nameError = "Give it a name.", bringBackId = null)
            is NameCheck.Taken -> ui.copy(nameError = "You already have an exercise called ${check.name}.", bringBackId = null)
            is NameCheck.Archived -> ui.copy(nameError = "You have an archived exercise called ${check.name}.", bringBackId = check.id)
            NameCheck.Free -> ui
        }

    override fun archive() {
        val s = stored ?: return
        _exit.value = EditorExit.Archived(s.id, s.name)
    }

    override fun back() {
        val ui = _state.value
        if (ui != null && draftOf(ui) != loaded) sheet(EditorSheet.Discard) else _exit.value = EditorExit.Left
    }

    // SPEC:R102: unarchived with its history; the form in progress is dropped and the revived exercise opens here.
    override fun bringBack(id: String) {
        viewModelScope.launch {
            exercises.unarchive(id)
            load(id, restore = false)
        }
    }

    override fun closeSheet() = sheet(null)

    override fun discard() {
        _exit.value = EditorExit.Left
    }

    override fun confirm() = change { ui ->
        when (val c = (ui.sheet as? EditorSheet.Confirm)?.change) {
            is PendingChange.Kind -> withKind(ui, c.kind)
            is PendingChange.Sided -> ui.copy(sided = c.on, sheet = null)
            null -> ui.copy(sheet = null)
        }
    }

    private fun writeDraft(d: Draft) {
        saved[NAME] = d.name
        saved[KIND] = d.kind.name
        saved[SIDED] = d.sided
        saved[PARTIAL] = d.partial
        saved[MODULES] = d.modules.map { it.name }.toTypedArray()
        saved[CATEGORY_IDS] = d.categories.map { it.id }.toTypedArray()
        saved[CATEGORY_NAMES] = d.categories.map { it.name }.toTypedArray()
        saved[REST] = d.rest ?: NO_REST
        saved[NOTE] = d.note
    }

    private fun readDraft(): Draft? {
        val name = saved.get<String>(NAME) ?: return null
        val ids = saved.get<Array<String>>(CATEGORY_IDS).orEmpty()
        val names = saved.get<Array<String>>(CATEGORY_NAMES).orEmpty()
        return Draft(
            name = name,
            kind = ExerciseKind.entries.firstOrNull { it.name == saved.get<String>(KIND) } ?: ExerciseKind.DYNAMIC,
            sided = saved.get<Boolean>(SIDED) ?: false,
            partial = saved.get<Boolean>(PARTIAL) ?: false,
            modules = saved.get<Array<String>>(MODULES).orEmpty().mapNotNull { n -> Module.entries.firstOrNull { it.name == n } }.toSet(),
            categories = ids.zip(names) { i, n -> Category(i, n) },
            rest = saved.get<Int>(REST)?.takeIf { it != NO_REST },
            note = saved.get<String>(NOTE).orEmpty(),
        )
    }

    companion object {
        // Prefixed: the route's own argument, `id`, shares this handle.
        private const val ID = "editor.id"
        private const val NAME = "editor.name"
        private const val KIND = "editor.kind"
        private const val SIDED = "editor.sided"
        private const val PARTIAL = "editor.partial"
        private const val MODULES = "editor.modules"
        private const val CATEGORY_IDS = "editor.categoryIds"
        private const val CATEGORY_NAMES = "editor.categoryNames"
        private const val REST = "editor.rest"
        private const val NOTE = "editor.note"
        private const val NO_REST = -1

        fun factory(id: String?): ViewModelProvider.Factory = viewModelFactory {
            initializer { ExerciseEditorViewModel(container.exercises, container.settings, createSavedStateHandle(), id) }
        }
    }
}
