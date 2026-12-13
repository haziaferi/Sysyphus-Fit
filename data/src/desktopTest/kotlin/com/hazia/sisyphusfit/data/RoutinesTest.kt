package com.hazia.sisyphusfit.data

import androidx.room.useReaderConnection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Routines as the store keeps them: optional names (SPEC:R132), ordered items with their values (SPEC:R133), archive (SPEC:R135). */
class RoutinesTest {
    private val temp = TempDatabase()
    private val db = temp.db
    private val clock = TestClock()
    private val exercises = ExerciseStore(db = { db }, clock = clock.clock)
    private val store = RoutineStore(db = { db }, clock = clock.clock)

    @AfterTest fun close() = temp.close()

    private suspend fun exercise(name: String, kind: ExerciseKind = ExerciseKind.DYNAMIC, sided: Boolean = false) =
        exercises.add(name, kind, sided, emptySet())

    private fun item(exerciseId: String, name: String, kind: ExerciseKind, sets: Int, reps: Int? = null, seconds: Int? = null, rest: Int? = null, sided: Boolean = false) =
        RoutineItem(null, exerciseId, name, kind, sided, sets, reps, null, seconds, null, rest)

    private fun draft(name: String, vararg items: RoutineItem, weekdays: Int = 0) =
        Routine(null, name, weekdays, archived = false, items = items.toList())

    private suspend fun session(id: String, routineId: String?, startedAt: Long?) = db.floorDao().addSession(
        SessionEntity(id, routineId, null, startedAt, startedAt?.plus(60_000), "Europe/Rome", "2026-12-07", "FINISHED", null, null),
    )

    @Test fun aRoutineKeepsItsItemsInOrderWithTheirValues() = runBlocking {
        val squat = exercise("Squat")
        val plank = exercise("Plank", ExerciseKind.ISOMETRIC)
        val id = store.save(
            draft(
                "  Legs ",
                item(squat, "Squat", ExerciseKind.DYNAMIC, sets = 3, reps = 10, rest = 60),
                item(plank, "Plank", ExerciseKind.ISOMETRIC, sets = 0, seconds = 45, rest = null),
                weekdays = 0b0000101,
            ),
        )
        val saved = store.byId(id)!!
        assertEquals("Legs", saved.name)
        assertEquals(0b0000101, saved.weekdays)
        assertEquals(
            listOf(
                Triple("Squat", 3, Pair(10, null as Int?)) to 60,
                Triple("Plank", 0, Pair(null as Int?, 45)) to null,
            ),
            saved.items.map { Triple(it.exerciseName, it.targetSets, Pair(it.targetReps, it.targetSeconds)) to it.restSeconds },
        )
        assertEquals(listOf(ExerciseKind.DYNAMIC, ExerciseKind.ISOMETRIC), saved.items.map { it.kind })
        assertTrue(saved.items.all { it.id != null })
        assertEquals(listOf(id), store.listed().first().map { it.routine.id })
    }

    @Test fun resavingReplacesItemsWhole() = runBlocking {
        val a = exercise("Squat")
        val b = exercise("Lunge", sided = true)
        val c = exercise("Plank", ExerciseKind.ISOMETRIC)
        val id = store.save(
            draft(
                "Legs",
                item(a, "Squat", ExerciseKind.DYNAMIC, 3, reps = 10),
                item(b, "Lunge", ExerciseKind.DYNAMIC, 3, reps = 8, sided = true),
                item(c, "Plank", ExerciseKind.ISOMETRIC, 3, seconds = 45),
            ),
        )
        val saved = store.byId(id)!!
        // Plank first, Lunge removed, Squat changed: an edit as the editor sends it.
        val edited = saved.copy(items = listOf(saved.items[2], saved.items[0].copy(targetReps = 12)))
        store.save(edited)

        val again = store.byId(id)!!
        assertEquals(listOf("Plank" to null, "Squat" to 12), again.items.map { it.exerciseName to it.targetReps })
        assertEquals(listOf(saved.items[2].id, saved.items[0].id), again.items.map { it.id })
        assertEquals(listOf(listOf("0"), listOf("1")), db.positions(id))
        assertEquals(2L, db.count("SELECT count(*) FROM routine_item"))
    }

    // An edit keeps what hangs off an item it keeps (progression_rule is CASCADE on routine_item).
    @Test fun anItemKeptByAnEditKeepsItsRow() = runBlocking {
        val a = exercise("Squat")
        val id = store.save(draft("Legs", item(a, "Squat", ExerciseKind.DYNAMIC, 3, reps = 10)))
        val itemId = store.byId(id)!!.items.single().id!!
        db.execute("INSERT INTO progression_rule VALUES ('P1', '$itemId', 2500, 0, 'ALL_SETS_HIT')")
        store.save(store.byId(id)!!.copy(name = "Legs day"))
        assertEquals(1L, db.count("SELECT count(*) FROM progression_rule"))
    }

    @Test fun aNameTakenInAnotherCaseIsRefused() = runBlocking {
        val a = exercise("Squat")
        store.save(draft("Legs", item(a, "Squat", ExerciseKind.DYNAMIC, 3)))
        assertEquals(RoutineNameCheck.Taken("Legs"), store.checkName(" legs "))
        assertEquals(RoutineNameCheck.Taken("Legs"), store.checkName("LEGS"))
        assertEquals(RoutineNameCheck.Free, store.checkName("Arms"))
        assertFailsWith<IllegalArgumentException> { store.save(draft("legs", item(a, "Squat", ExerciseKind.DYNAMIC, 3))) }
        assertEquals(1L, db.count("SELECT count(*) FROM routine"))
    }

    // SPEC:R132: the clash is case-blind beyond A-Z, as for exercises (R102).
    @Test fun caseIsIgnoredBeyondAtoZ() = runBlocking {
        val a = exercise("Squat")
        store.save(draft("Écarté", item(a, "Squat", ExerciseKind.DYNAMIC, 3)))
        assertEquals(RoutineNameCheck.Taken("Écarté"), store.checkName("écarté"))
    }

    // An archived routine's name stays taken: R132 refuses a name used by any routine.
    @Test fun anArchivedRoutinesNameStaysTaken() = runBlocking {
        val a = exercise("Squat")
        val id = store.save(draft("Legs", item(a, "Squat", ExerciseKind.DYNAMIC, 3)))
        store.archive(id)
        assertEquals(RoutineNameCheck.Taken("Legs"), store.checkName("legs"))
    }

    @Test fun unnamedRoutinesMayRepeat() = runBlocking {
        val a = exercise("Squat")
        val first = store.save(draft("", item(a, "Squat", ExerciseKind.DYNAMIC, 3)))
        val second = store.save(draft("   ", item(a, "Squat", ExerciseKind.DYNAMIC, 3)))
        assertEquals(RoutineNameCheck.Free, store.checkName(""))
        assertEquals(listOf("", ""), listOf(store.byId(first)!!.name, store.byId(second)!!.name))
        // SPEC:R130: the creation order, newest highest.
        assertEquals(mapOf(first to 0, second to 1), store.listed().first().associate { it.routine.id!! to it.position })
    }

    @Test fun aRoutineKeepsItsOwnName() = runBlocking {
        val a = exercise("Squat")
        val id = store.save(draft("Legs", item(a, "Squat", ExerciseKind.DYNAMIC, 3)))
        assertEquals(RoutineNameCheck.Free, store.checkName("LEGS", exceptId = id))
        store.save(store.byId(id)!!.copy(name = "LEGS"))
        assertEquals("LEGS", store.byId(id)!!.name)
    }

    @Test fun noItemsIsRefused() = runBlocking {
        assertFailsWith<IllegalArgumentException> { store.save(draft("Legs")) }
        assertEquals(0L, db.count("SELECT count(*) FROM routine"))
    }

    @Test fun archiveAndBringBack() = runBlocking {
        val a = exercise("Squat")
        val id = store.save(draft("Legs", item(a, "Squat", ExerciseKind.DYNAMIC, 3)))
        session("S1", id, 5_000)
        store.archive(id)
        assertEquals(true, store.listed().first().single().routine.archived)
        assertEquals(1L, db.count("SELECT count(*) FROM session WHERE routine_id IS NOT NULL"))
        store.unarchive(id)
        assertEquals(false, store.byId(id)!!.archived)
    }

    // An editor's save does not undo an archive that landed after it read the routine, nor move the routine.
    @Test fun aSaveKeepsItsPlaceAndAnArchiveThatLanded() = runBlocking {
        val a = exercise("Squat")
        store.save(draft("Arms", item(a, "Squat", ExerciseKind.DYNAMIC, 3)))
        val id = store.save(draft("Legs", item(a, "Squat", ExerciseKind.DYNAMIC, 3)))
        val stale = store.byId(id)!!
        store.archive(id)
        store.save(stale.copy(name = "Leg day"))
        val listed = store.listed().first().single { it.routine.id == id }
        assertEquals(Triple("Leg day", true, 1), Triple(listed.routine.name, listed.routine.archived, listed.position))
    }

    @Test fun lastStartedAtFollowsItsSessions() = runBlocking {
        val a = exercise("Squat")
        val legs = store.save(draft("Legs", item(a, "Squat", ExerciseKind.DYNAMIC, 3)))
        val arms = store.save(draft("Arms", item(a, "Squat", ExerciseKind.DYNAMIC, 3)))
        assertNull(store.listed().first().single { it.routine.id == legs }.lastStartedAt)
        session("S1", legs, 5_000)
        session("S2", legs, 9_000)
        session("S3", arms, 20_000)
        session("S4", null, 30_000)
        assertEquals(mapOf(legs to 9_000L, arms to 20_000L), store.listed().first().associate { it.routine.id!! to it.lastStartedAt })
        // A dropped session (SPEC:R96) leaves no trace.
        db.execute("DELETE FROM session WHERE id = 'S2'")
        assertEquals(5_000L, store.listed().first().single { it.routine.id == legs }.lastStartedAt)
    }

    @Test fun archivingAnExerciseLeavesItsRoutineRow() = runBlocking {
        val a = exercise("Squat")
        val id = store.save(draft("Legs", item(a, "Squat", ExerciseKind.DYNAMIC, 3, reps = 10)))
        exercises.archive(a)
        assertEquals(listOf("Squat" to 10), store.byId(id)!!.items.map { it.exerciseName to it.targetReps })
        // routine_item.exercise_id is RESTRICT: the exercise cannot go from under it.
        assertTrue(runCatching { db.execute("DELETE FROM exercise WHERE id = '$a'") }.isFailure)
    }

    // --- SPEC:R131: a routine filled from a session's own numbers ---

    private var setNo = 0

    private suspend fun logged(
        exerciseId: String,
        kind: ExerciseKind = ExerciseKind.DYNAMIC,
        side: String? = null,
        reps: Int? = null,
        grams: Long? = null,
        seconds: Int? = null,
        metres: Int? = null,
    ) {
        val n = setNo++
        db.floorDao().addSets(listOf(LoggedSetEntity("L$n", "S1", exerciseId, n, side, reps, grams, seconds, metres, null, null, 1_000L + n, kind = kind.name)))
    }

    private fun RoutineItem.values() = listOf(exerciseName, targetSets, targetReps, targetWeightGrams, targetSeconds, targetDistanceMetres, restSeconds)

    @Test fun aSessionFillsItsExercisesInOrderWithTheirNumbers() = runBlocking {
        val squat = exercise("Squat")
        val plank = exercise("Plank", ExerciseKind.ISOMETRIC)
        val lunge = exercise("Lunge", sided = true)
        session("S1", null, 500)
        listOf(10, 10, 8).forEach { logged(squat, reps = it, grams = 40_000) }
        repeat(3) { logged(plank, ExerciseKind.ISOMETRIC, seconds = 45) }
        repeat(3) { logged(lunge, side = "L", reps = 8); logged(lunge, side = "R", reps = 8) }

        val draft = store.draftFromSession("S1")
        assertEquals(Routine(null, "", 0, archived = false, items = draft.items), draft)
        assertEquals(
            listOf(
                listOf("Squat", 3, 10, 40_000L, null, null, null),
                listOf("Plank", 3, null, null, 45, null, null),
                listOf("Lunge", 3, 8, null, null, null, null),
            ),
            draft.items.map { it.values() },
        )
        assertTrue(draft.items.all { it.id == null })
        assertEquals(listOf(false, false, true), draft.items.map { it.sided })
        // The draft saves as it is.
        assertEquals(3, store.byId(store.save(draft))!!.items.size)
    }

    @Test fun aTwoSetExerciseTakesItsLaterValue() = runBlocking {
        val squat = exercise("Squat")
        session("S1", null, 500)
        logged(squat, reps = 10)
        logged(squat, reps = 8)
        assertEquals(listOf("Squat", 2, 8, null, null, null, null), store.draftFromSession("S1").items.single().values())
    }

    @Test fun perSideCountsTheSideDoneMost() = runBlocking {
        val lunge = exercise("Lunge", sided = true)
        session("S1", null, 500)
        repeat(3) { logged(lunge, side = "L", reps = 8) }
        repeat(2) { logged(lunge, side = "R", reps = 6) }
        val item = store.draftFromSession("S1").items.single()
        assertEquals(3, item.targetSets)
        assertEquals(8, item.targetReps)
    }

    @Test fun anExerciseInTwoRunsCountsAllItsSets() = runBlocking {
        val squat = exercise("Squat")
        val plank = exercise("Plank", ExerciseKind.ISOMETRIC)
        session("S1", null, 500)
        logged(squat, reps = 5)
        logged(squat, reps = 5)
        logged(plank, ExerciseKind.ISOMETRIC, seconds = 30)
        logged(squat, reps = 5)
        assertEquals(listOf("Squat" to 3, "Plank" to 1), store.draftFromSession("S1").items.map { it.exerciseName to it.targetSets })
    }

    @Test fun timedFillsSecondsNotReps() = runBlocking {
        val run = exercise("Run", ExerciseKind.TIMED)
        val row = exercise("Row", ExerciseKind.DISTANCE)
        session("S1", null, 500)
        logged(run, ExerciseKind.TIMED, reps = 5, seconds = 600)
        logged(row, ExerciseKind.DISTANCE, reps = 2, grams = 1_000, seconds = 240, metres = 1_000)
        assertEquals(
            listOf(listOf("Run", 1, null, null, 600, null, null), listOf("Row", 1, null, null, null, 1_000, null)),
            store.draftFromSession("S1").items.map { it.values() },
        )
    }

    @Test fun anArchivedExerciseIsStillFilled() = runBlocking {
        val dip = exercise("Dip")
        session("S1", null, 500)
        logged(dip, reps = 12)
        exercises.archive(dip)
        assertEquals(listOf("Dip" to 12), store.draftFromSession("S1").items.map { it.exerciseName to it.targetReps })
    }

    @Test fun aSessionWithNoSetsGivesAnEmptyDraft() = runBlocking {
        session("S1", null, 500)
        assertEquals(Routine(null, "", 0, false, emptyList()), store.draftFromSession("S1"))
        assertEquals(Routine(null, "", 0, false, emptyList()), store.draftFromSession("nope"))
    }

    @Test fun theListFollowsWrites() = runBlocking {
        val a = exercise("Squat")
        assertEquals(emptyList(), store.listed().first())
        val id = store.save(draft("Legs", item(a, "Squat", ExerciseKind.DYNAMIC, 3)))
        exercises.update(exercises.byId(a)!!.copy(name = "Back squat"))
        assertEquals(listOf("Back squat"), store.listed().first().single { it.routine.id == id }.routine.items.map { it.exerciseName })
    }
}

private suspend fun SisyphusDatabase.positions(routineId: String): List<List<String>> =
    useReaderConnection { c ->
        c.usePrepared("SELECT position FROM routine_item WHERE routine_id = ? ORDER BY position") { s ->
            s.bindText(1, routineId)
            buildList { while (s.step()) add(listOf(s.getLong(0).toString())) }
        }
    }
