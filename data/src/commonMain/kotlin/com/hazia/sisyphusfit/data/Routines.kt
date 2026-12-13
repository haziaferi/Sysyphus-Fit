package com.hazia.sisyphusfit.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.hazia.sisyphusfit.core.Ids
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * One exercise of a routine with its values (SPEC:R133). [targetSets] 0 is unset; [restSeconds] null is the exercise's
 * own, 0 is none. [id] is null for an item not saved yet.
 */
data class RoutineItem(
    val id: String?,
    val exerciseId: String,
    val exerciseName: String,
    val kind: ExerciseKind,
    val sided: Boolean,
    val targetSets: Int,
    val targetReps: Int?,
    val targetWeightGrams: Long?,
    val targetSeconds: Int?,
    val targetDistanceMetres: Int?,
    val restSeconds: Int?,
)

/** A routine; [name] "" is unnamed and shown by its exercises (SPEC:R132). weekdays as `routine.weekdays` (SPEC:R28). */
data class Routine(val id: String?, val name: String, val weekdays: Int, val archived: Boolean, val items: List<RoutineItem>)

/**
 * SPEC:R130: a routine with what its lists order by: [position], the creation order (newest highest), and
 * [lastStartedAt], its latest session's start, null when none is kept.
 */
data class ListedRoutine(val routine: Routine, val position: Int, val lastStartedAt: Long?)

/** SPEC:R132: a routine name clashes with any routine's, archived ones too; an empty name never does. */
sealed interface RoutineNameCheck {
    data object Free : RoutineNameCheck
    data class Taken(val name: String) : RoutineNameCheck
}

data class RoutineHead(
    @Embedded val routine: RoutineEntity,
    @ColumnInfo(name = "last_started_at") val lastStartedAt: Long?,
)

data class RoutineItemRow(
    @Embedded val item: RoutineItemEntity,
    @ColumnInfo(name = "exercise_name") val exerciseName: String,
    @ColumnInfo(name = "exercise_kind") val exerciseKind: String,
    @ColumnInfo(name = "exercise_sided") val exerciseSided: Boolean,
)

private const val HEAD =
    "SELECT routine.*, (SELECT MAX(started_at) FROM session WHERE routine_id = routine.id) AS last_started_at FROM routine"

private const val ITEM =
    "SELECT routine_item.*, exercise.name AS exercise_name, exercise.kind AS exercise_kind, exercise.sided AS exercise_sided " +
        "FROM routine_item JOIN exercise ON exercise.id = routine_item.exercise_id"

@Dao
abstract class RoutineDao {
    @Query(HEAD) protected abstract suspend fun heads(): List<RoutineHead>

    @Query("$ITEM ORDER BY routine_item.routine_id, routine_item.position, routine_item.id")
    protected abstract suspend fun allItems(): List<RoutineItemRow>

    @Query("$HEAD WHERE routine.id = :id") abstract suspend fun head(id: String): RoutineHead?

    @Query("$ITEM WHERE routine_item.routine_id = :routineId ORDER BY routine_item.position, routine_item.id")
    abstract suspend fun items(routineId: String): List<RoutineItemRow>

    /** Every routine with its items, read in one transaction so a save landing between the two reads is not half seen. */
    @Transaction
    open suspend fun snapshot(): Pair<List<RoutineHead>, List<RoutineItemRow>> = heads() to allItems()

    @Insert protected abstract suspend fun insert(row: RoutineEntity)
    @Update protected abstract suspend fun update(row: RoutineEntity)
    @Insert protected abstract suspend fun insertItems(rows: List<RoutineItemEntity>)
    @Update protected abstract suspend fun updateItems(rows: List<RoutineItemEntity>)

    @Query("DELETE FROM routine_item WHERE routine_id = :routineId AND id NOT IN (:keep)")
    protected abstract suspend fun deleteItemsExcept(routineId: String, keep: List<String>)

    @Query("SELECT id FROM routine_item WHERE routine_id = :routineId")
    protected abstract suspend fun itemIds(routineId: String): List<String>

    @Query("SELECT * FROM routine WHERE id = :id") protected abstract suspend fun byId(id: String): RoutineEntity?

    @Query("SELECT MAX(position) FROM routine") protected abstract suspend fun lastPosition(): Int?

    @Query("SELECT id, name, archived FROM routine")
    protected abstract suspend fun names(): List<NameRow>

    /** SPEC:R132: the routines named [name], case ignored for every letter (in Kotlin, as ExerciseDao.sameName), [exceptId] left out. */
    open suspend fun sameName(name: String, exceptId: String?): List<NameRow> =
        names().filter { it.id != exceptId && it.name.equals(name, ignoreCase = true) }

    @Query("UPDATE routine SET archived = 1 WHERE id = :id") abstract suspend fun archive(id: String)

    @Query("UPDATE routine SET archived = 0 WHERE id = :id") abstract suspend fun unarchive(id: String)

    /**
     * Writes [row] and makes its items exactly [items], in order, in one transaction. The name is checked inside it, so
     * two quick saves of one name cannot both pass (SPEC:R132). A new routine takes the next position; an update keeps
     * the stored position and archived flag, so an archive landing while the editor was open is not undone. An item
     * whose id the routine already holds is updated in place, so what hangs off it (progression_rule, CASCADE) stays.
     */
    @Transaction
    open suspend fun save(row: RoutineEntity, items: List<RoutineItemEntity>, isNew: Boolean) {
        require(row.name.isEmpty() || sameName(row.name, row.id).isEmpty()) { "name not free: ${row.name}" }
        if (isNew) {
            insert(row.copy(position = (lastPosition() ?: -1) + 1, archived = false))
        } else {
            val stored = checkNotNull(byId(row.id)) { "no routine ${row.id}" }
            update(row.copy(position = stored.position, archived = stored.archived))
        }
        val held = itemIds(row.id).toSet()
        val (kept, added) = items.partition { it.id in held }
        deleteItemsExcept(row.id, kept.map { it.id })
        updateItems(kept)
        insertItems(added)
    }
}

class RoutineStore(private val db: Db, private val clock: WallClock) {
    /** SPEC:R130: every routine, archived too, in no promised order (the lists order them); again after any write that changes one. */
    fun listed(): Flow<List<ListedRoutine>> = flow {
        val d = db()
        emitAll(
            d.invalidationTracker.createFlow("routine", "routine_item", "exercise", "session")
                .map { val (heads, items) = d.routineDao().snapshot(); listed(heads, items) },
        )
    }

    suspend fun byId(id: String): Routine? {
        val dao = db().routineDao()
        val head = dao.head(id) ?: return null
        return toRoutine(head.routine, dao.items(id))
    }

    /** SPEC:R132: trims and ignores case; "" is always free; [exceptId] lets a routine keep its own name. */
    suspend fun checkName(name: String, exceptId: String? = null): RoutineNameCheck {
        val clean = name.trim()
        if (clean.isEmpty()) return RoutineNameCheck.Free
        return db().routineDao().sameName(clean, exceptId).firstOrNull()
            ?.let { RoutineNameCheck.Taken(it.name) } ?: RoutineNameCheck.Free
    }

    /**
     * Creates [routine] when its id is null, else updates it; returns its id. Items are stored in the given order with
     * positions 0..n-1. Throws [IllegalArgumentException] on a name [checkName] calls taken or on no items (SPEC:R132).
     * Archiving has its own calls.
     */
    suspend fun save(routine: Routine): String {
        require(routine.items.isNotEmpty()) { "a routine needs an exercise" }
        require(routine.items.all { it.targetSets >= 0 }) { "a set count is never negative" }
        val id = routine.id ?: Ids.ulid(clock.now())
        val row = RoutineEntity(id, routine.name.trim(), routine.weekdays, position = 0)
        val items = routine.items.mapIndexed { i, item ->
            RoutineItemEntity(
                id = item.id ?: Ids.ulid(clock.now()),
                routineId = id,
                exerciseId = item.exerciseId,
                position = i,
                targetSets = item.targetSets,
                targetReps = item.targetReps,
                targetWeightGrams = item.targetWeightGrams,
                targetSeconds = item.targetSeconds,
                targetDistanceMetres = item.targetDistanceMetres,
                restSeconds = item.restSeconds,
            )
        }
        db().routineDao().save(row, items, isNew = routine.id == null)
        return id
    }

    /**
     * SPEC:R131: an unsaved, unnamed routine holding [sessionId]'s exercises in the order of each one's first set, with
     * the person's own numbers (R43). Sets is the count of its sets, per side the side done most; each measure its type
     * takes is the value logged most often ([mostFrequent]); rest is the exercise's own. No sets, or no such session:
     * no items.
     */
    suspend fun draftFromSession(sessionId: String): Routine {
        val d = db()
        val sets = d.sessionDao().sets(sessionId).first()
        val items = sets.groupBy { it.exerciseId }.mapNotNull { (exerciseId, done) ->
            val exercise = d.exerciseDao().byId(exerciseId) ?: return@mapNotNull null
            val kind = ExerciseKind.entries.firstOrNull { it.name == exercise.kind } ?: return@mapNotNull null
            fun most(value: (LoggedSetEntity) -> Long?) = mostFrequent(done.mapNotNull(value))
            val dynamic = kind == ExerciseKind.DYNAMIC
            val timed = kind == ExerciseKind.ISOMETRIC || kind == ExerciseKind.TIMED
            RoutineItem(
                id = null,
                exerciseId = exerciseId,
                exerciseName = exercise.name,
                kind = kind,
                sided = exercise.sided,
                targetSets = if (exercise.sided) done.groupingBy { it.side }.eachCount().values.max() else done.size,
                targetReps = if (dynamic) most { it.reps?.toLong() }?.toInt() else null,
                targetWeightGrams = if (dynamic) most { it.weightGrams } else null,
                targetSeconds = if (timed) most { it.seconds?.toLong() }?.toInt() else null,
                targetDistanceMetres = if (kind == ExerciseKind.DISTANCE) most { it.distanceMetres?.toLong() }?.toInt() else null,
                restSeconds = null,
            )
        }
        return Routine(id = null, name = "", weekdays = 0, archived = false, items = items)
    }

    /** SPEC:R130: an archived routine leaves the list; its sessions stay. */
    suspend fun archive(id: String) = db().routineDao().archive(id)

    suspend fun unarchive(id: String) = db().routineDao().unarchive(id)

    private fun listed(heads: List<RoutineHead>, items: List<RoutineItemRow>): List<ListedRoutine> {
        val byRoutine = items.groupBy { it.item.routineId }
        return heads.mapNotNull { h ->
            toRoutine(h.routine, byRoutine[h.routine.id].orEmpty())?.let { ListedRoutine(it, h.routine.position, h.lastStartedAt) }
        }
    }

    // An exercise type this build does not know (a backup from a newer one) leaves the whole routine out, rather than
    // dropping the item and losing it on the routine's next save.
    private fun toRoutine(row: RoutineEntity, items: List<RoutineItemRow>): Routine? = Routine(
        id = row.id,
        name = row.name,
        weekdays = row.weekdays,
        archived = row.archived,
        items = items.map { r ->
            RoutineItem(
                id = r.item.id,
                exerciseId = r.item.exerciseId,
                exerciseName = r.exerciseName,
                kind = ExerciseKind.entries.firstOrNull { it.name == r.exerciseKind } ?: return null,
                sided = r.exerciseSided,
                targetSets = r.item.targetSets,
                targetReps = r.item.targetReps,
                targetWeightGrams = r.item.targetWeightGrams,
                targetSeconds = r.item.targetSeconds,
                targetDistanceMetres = r.item.targetDistanceMetres,
                restSeconds = r.item.restSeconds,
            )
        },
    )
}
