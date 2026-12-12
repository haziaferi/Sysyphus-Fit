package com.hazia.sisyphusfit.data

import com.hazia.sisyphusfit.core.Module
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Exercises with their module tags (SPEC:R23): several per exercise, replaced whole; never a label (SPEC:R114). */
class ExercisesTest {
    private val temp = TempDatabase()
    private val db = temp.db
    private val store = ExerciseStore(db = { db }, clock = TestClock().clock)

    @AfterTest fun close() = temp.close()

    @Test fun addedExerciseCarriesItsTags() = runBlocking {
        val id = store.add("  Goblet squat ", ExerciseKind.DYNAMIC, sided = false, setOf(Module.STRENGTH, Module.MOBILITY_BALANCE))
        val expected = Exercise(id, "Goblet squat", ExerciseKind.DYNAMIC, false, false, setOf(Module.STRENGTH, Module.MOBILITY_BALANCE))
        assertEquals<List<Exercise>>(listOf(expected), store.active().first())
    }

    @Test fun blankNameIsRefused() {
        assertFailsWith<IllegalArgumentException> { runBlocking { store.add("   ", ExerciseKind.DYNAMIC, false, emptySet()) } }
    }

    @Test fun updateReplacesTagsWhole() = runBlocking {
        val id = store.add("Row", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH))
        val before = store.active().first().single()
        store.update(before.copy(name = "Cable row", sided = true, showPartialReps = true, modules = setOf(Module.STAMINA)))
        assertEquals(Exercise(id, "Cable row", ExerciseKind.DYNAMIC, true, true, setOf(Module.STAMINA)), store.active().first().single())
        assertEquals(1L, db.count("SELECT count(*) FROM exercise_module"))
    }

    @Test fun archivedLeavesTheListButKeepsItsSets() = runBlocking {
        val id = store.add("Dip", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH))
        db.floorDao().addSession(SessionEntity("S1", null, null, 1_000, 2_000, "Europe/Rome", "2026-10-28", "FINISHED", null, null))
        db.floorDao().addSets(listOf(LoggedSetEntity("L1", "S1", id, 0, null, 8, null, null, null, null, null, 1_500, kind = "DYNAMIC")))
        store.archive(id)
        assertTrue(store.active().first().isEmpty())
        assertEquals(1L, db.count("SELECT count(*) FROM logged_set"))
    }

    // An archive landing between the editor's read and its save is not undone by the save.
    @Test fun aSaveKeepsAnArchiveThatLandedAfterItsRead() = runBlocking {
        val id = store.add("Dip", ExerciseKind.DYNAMIC, false, emptySet())
        val stale = db.exerciseDao().byId(id)!!
        store.archive(id)
        db.exerciseDao().save(stale.copy(name = "Ring dip"), emptyList(), emptyList(), isNew = false)
        assertTrue(db.exerciseDao().byId(id)!!.archived)
        assertEquals("Ring dip", db.exerciseDao().byId(id)!!.name)
    }

    @Test fun listIsByNameIgnoringCase() = runBlocking {
        listOf("bench", "Apple", "curl").forEach { store.add(it, ExerciseKind.DYNAMIC, false, emptySet()) }
        assertEquals(listOf("Apple", "bench", "curl"), store.active().first().map { it.name })
    }

    // A backup from a newer build may tag an exercise with a module this one does not know.
    @Test fun unknownModuleTagIsSkipped() = runBlocking {
        val id = store.add("Plank", ExerciseKind.ISOMETRIC, false, setOf(Module.STRENGTH))
        db.floorDao().addExerciseModules(listOf(ExerciseModuleEntity("X", id, "JUGGLING")))
        assertEquals(setOf(Module.STRENGTH), store.active().first().single().modules)
    }

    // Review I1: a kind a newer build wrote must not take the whole list down; that exercise is left out.
    @Test fun unknownKindLeavesThatExerciseOut() = runBlocking {
        store.add("Squat", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH))
        db.floorDao().addExercise(ExerciseEntity("X", "Assisted pull-up", "ASSISTED", sided = false, archived = false))
        assertEquals(listOf("Squat"), store.active().first().map { it.name })
    }

    // SPEC:R103: rest, note and categories round-trip through the store.
    @Test fun anExerciseKeepsItsRestNoteAndCategories() = runBlocking {
        db.floorDao().addCategory(CategoryEntity("C1", "core"))
        val id = store.add("Plank", ExerciseKind.ISOMETRIC, false, setOf(Module.STRENGTH))
        store.update(store.byId(id)!!.copy(restSeconds = 60, note = "Elbows under shoulders", categories = listOf(Category("C1", "core"))))
        val got = store.byId(id)!!
        assertEquals(60, got.restSeconds)
        assertEquals("Elbows under shoulders", got.note)
        assertEquals(listOf("core"), got.categories.map { it.name })
        // Replaced whole, as modules are.
        store.update(got.copy(restSeconds = 0, categories = emptyList()))
        assertEquals(0, store.byId(id)!!.restSeconds)
        assertEquals(0L, db.count("SELECT count(*) FROM exercise_category"))
    }

    // SPEC:R103: the editor's new exercise is written whole, in one save; an id or archived flag on the draft is ignored.
    @Test fun createWritesEveryField() = runBlocking {
        val core = store.createCategory("core")
        val draft = Exercise("ignored", " Plank ", ExerciseKind.ISOMETRIC, true, showPartialReps = true, setOf(Module.STRENGTH),
            restSeconds = 60, note = "Elbows under shoulders", categories = listOf(core), archived = true)
        val id = store.create(draft)
        assertEquals(
            Exercise(id, "Plank", ExerciseKind.ISOMETRIC, true, false, setOf(Module.STRENGTH), 60, "Elbows under shoulders", listOf(core)),
            store.byId(id),
        )
        assertFailsWith<IllegalArgumentException> { store.create(draft.copy(name = "plank")) }
        Unit
    }

    // SPEC:R99: the list knows when each exercise was last used, and which are archived.
    @Test fun theListKnowsLastUseAndArchive() = runBlocking {
        val squat = store.add("Squat", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH))
        store.add("Lunge", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH))
        val row = store.add("Row", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH))
        logSet("L1", squat, 3_000)
        logSet("L2", squat, 5_000)
        store.archive(row)
        val listed = store.listed().first().associateBy { it.exercise.name }
        assertEquals(5_000L, listed.getValue("Squat").lastUsedAt)
        assertEquals(null, listed.getValue("Lunge").lastUsedAt)
        assertTrue(listed.getValue("Row").exercise.archived)
        assertEquals(false, listed.getValue("Squat").exercise.archived)
    }

    // SPEC:R102: a name is one exercise's, case ignored.
    @Test fun aNameTakenInAnotherCaseIsRefused() = runBlocking {
        store.add("Plank", ExerciseKind.ISOMETRIC, false, emptySet())
        assertEquals(NameCheck.Taken("Plank"), store.checkName(" plank "))
        assertFailsWith<IllegalArgumentException> { store.add("plank", ExerciseKind.ISOMETRIC, false, emptySet()) }
        Unit
    }

    // Review M2: SQLite's NOCASE folds A-Z only; "écarté" beside "Écarté" is the same name.
    @Test fun caseIsIgnoredBeyondAToZ() = runBlocking {
        store.add("Écarté", ExerciseKind.DYNAMIC, false, emptySet())
        assertEquals(NameCheck.Taken("Écarté"), store.checkName("écarté"))
        val c = store.createCategory("Équilibre")
        assertEquals(c, store.createCategory("équilibre"))
        assertEquals(1L, db.count("SELECT count(*) FROM category"))
    }

    // Review M1: two quick saves of one name make one exercise; the check runs inside the write.
    @Test fun twoQuickSavesMakeOneExercise() = runBlocking {
        val tries = (1..8).map { async(Dispatchers.IO) { runCatching { store.add("Plank", ExerciseKind.ISOMETRIC, false, emptySet()) } } }.awaitAll()
        assertEquals(1, tries.count { it.isSuccess })
        assertEquals(1L, db.count("SELECT count(*) FROM exercise"))
    }

    @Test fun anArchivedNameOffersItBack() = runBlocking {
        val id = store.add("Plank", ExerciseKind.ISOMETRIC, false, emptySet())
        store.archive(id)
        assertEquals(NameCheck.Archived(id, "Plank"), store.checkName("plank"))
    }

    @Test fun anExerciseKeepsItsOwnName() = runBlocking {
        val id = store.add("Plank", ExerciseKind.ISOMETRIC, false, emptySet())
        assertEquals(NameCheck.Free, store.checkName("Plank", exceptId = id))
        store.update(store.byId(id)!!.copy(name = "plank"))
        assertEquals("plank", store.byId(id)!!.name)
    }

    @Test fun anotherExercisesNameCannotBeSavedOver() = runBlocking {
        store.add("Plank", ExerciseKind.ISOMETRIC, false, emptySet())
        val side = store.add("Side plank", ExerciseKind.ISOMETRIC, false, emptySet())
        assertFailsWith<IllegalArgumentException> { store.update(store.byId(side)!!.copy(name = "PLANK")) }
        assertEquals("Side plank", store.byId(side)!!.name)
    }

    @Test fun aBlankNameIsEmpty() = runBlocking {
        assertEquals(NameCheck.Empty, store.checkName("   "))
        assertEquals(NameCheck.Empty, store.checkName(""))
    }

    @Test fun unarchiveListsItAgainWithItsSets() = runBlocking {
        val id = store.add("Dip", ExerciseKind.DYNAMIC, false, emptySet())
        logSet("L1", id, 4_000)
        store.archive(id)
        store.unarchive(id)
        val got = store.listed().first().single()
        assertEquals(false, got.exercise.archived)
        assertEquals(4_000L, got.lastUsedAt)
    }

    // SPEC:R106: categories A-Z, case ignored.
    @Test fun categoriesAreAToZ() = runBlocking {
        listOf("push", "core", "Legs").forEach { store.createCategory(it) }
        assertEquals(listOf("core", "Legs", "push"), store.categories().first().map { it.name })
    }

    // SPEC:R106: "Create Core" when "core" exists picks "core".
    @Test fun creatingATakenNameReturnsIt() = runBlocking {
        val core = store.createCategory("core")
        assertEquals(core, store.createCategory("  Core "))
        assertEquals(1L, db.count("SELECT count(*) FROM category"))
    }

    // SPEC:R103, SPEC:R113: the search matches the start of any word.
    @Test fun theSearchMatchesTheStartOfAnyWord() {
        assertTrue(matchesWordStart("free weights", "we"))
        assertEquals(false, matchesWordStart("free weights", "ee"))
        assertTrue(matchesWordStart("Dumbbells", "dumb"))
        assertTrue(matchesWordStart("Dumbbells", " "))
        assertTrue(matchesWordStart("single-leg work", "leg"))
    }

    // SPEC:R101: the count the type-change question names.
    @Test fun loggedSetsCountsEverySetOfTheExercise() = runBlocking {
        val squat = store.add("Squat", ExerciseKind.DYNAMIC, false, emptySet())
        val lunge = store.add("Lunge", ExerciseKind.DYNAMIC, false, emptySet())
        logSet("L1", squat, 2_000)
        logSet("L2", squat, 3_000)
        db.floorDao().addSession(SessionEntity("S2", null, null, 10_000, 12_000, "Europe/Rome", "2026-10-29", "FINISHED", null, null))
        db.floorDao().addSets(listOf(LoggedSetEntity("L3", "S2", squat, 0, null, 5, null, null, null, null, null, 11_000, kind = "DYNAMIC")))
        logSet("L4", lunge, 4_000)
        assertEquals(3, store.loggedSets(squat))
        assertEquals(0, store.loggedSets(store.add("Dip", ExerciseKind.DYNAMIC, false, emptySet())))
    }

    // SPEC:R101, SPEC:R121: a set keeps the type it was logged with.
    @Test fun aTypeChangeKeepsLoggedSetsAsTheyWere() = runBlocking {
        val id = store.add("Carry", ExerciseKind.DYNAMIC, false, emptySet())
        logSet("L1", id, 2_000)
        store.update(store.byId(id)!!.copy(kind = ExerciseKind.TIMED))
        assertEquals(ExerciseKind.TIMED, store.byId(id)!!.kind)
        assertEquals(1L, db.count("SELECT count(*) FROM logged_set WHERE kind = 'DYNAMIC'"))
    }

    // SPEC:R101: partial reps belong to Dynamic only.
    @Test fun partialRepsGoOffWithDynamic() = runBlocking {
        val id = store.add("Plank", ExerciseKind.DYNAMIC, false, emptySet())
        store.update(store.byId(id)!!.copy(showPartialReps = true))
        assertTrue(store.byId(id)!!.showPartialReps)
        store.update(store.byId(id)!!.copy(kind = ExerciseKind.ISOMETRIC))
        assertEquals(false, store.byId(id)!!.showPartialReps)
        store.update(store.byId(id)!!.copy(showPartialReps = true))
        assertEquals(false, store.byId(id)!!.showPartialReps)
    }

    private suspend fun logSet(id: String, exerciseId: String, at: Long) {
        if (db.count("SELECT count(*) FROM session WHERE id = 'S1'") == 0L) {
            db.floorDao().addSession(SessionEntity("S1", null, null, 1_000, 9_000, "Europe/Rome", "2026-10-28", "FINISHED", null, null))
        }
        db.floorDao().addSets(listOf(LoggedSetEntity(id, "S1", exerciseId, 0, null, 8, null, null, null, null, null, at, kind = "DYNAMIC")))
    }

    // M4: a tag a newer build wrote stays when this build replaces the exercise's tags.
    @Test fun unknownTagsSurviveAnUpdate() = runBlocking {
        val id = store.add("Squat", ExerciseKind.DYNAMIC, false, setOf(Module.STRENGTH))
        db.execute("INSERT INTO exercise_module (id, exercise_id, module) VALUES ('t', '$id', 'CLIMBING')")
        store.update(store.active().first().single().copy(modules = setOf(Module.MOBILITY_BALANCE)))
        assertEquals(1L, db.count("SELECT count(*) FROM exercise_module WHERE module = 'CLIMBING'"))
        assertEquals(setOf(Module.MOBILITY_BALANCE), store.active().first().single().modules)
    }
}
