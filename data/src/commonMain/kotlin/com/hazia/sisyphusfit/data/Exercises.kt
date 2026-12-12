package com.hazia.sisyphusfit.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Junction
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import com.hazia.sisyphusfit.core.Ids
import com.hazia.sisyphusfit.core.Module
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** SPEC:R28: how an exercise is counted. */
enum class ExerciseKind { DYNAMIC, ISOMETRIC, TIMED, DISTANCE }

/**
 * An exercise as the screens see it: its row, its module tags (SPEC:R23) and its categories (SPEC:R103); labels never
 * tag exercises (SPEC:R114). [restSeconds] null means Settings' default length, 0 means none (SPEC:R103).
 */
data class Exercise(
    val id: String,
    val name: String,
    val kind: ExerciseKind,
    val sided: Boolean,
    val showPartialReps: Boolean,
    val modules: Set<Module>,
    val restSeconds: Int? = null,
    val note: String? = null,
    val categories: List<Category> = emptyList(),
    val archived: Boolean = false,
)

/** SPEC:R103: the person's own word for exercises (dumbbells, core), apart from modules and labels. */
data class Category(val id: String, val name: String)

/** SPEC:R99: an exercise with the time of its latest logged set, null when it was never used. */
data class ListedExercise(val exercise: Exercise, val lastUsedAt: Long?)

/** SPEC:R102: what a name would clash with, if anything. */
sealed interface NameCheck {
    data object Free : NameCheck
    data object Empty : NameCheck
    data class Taken(val name: String) : NameCheck
    data class Archived(val id: String, val name: String) : NameCheck
}

data class NameRow(val id: String, val name: String, val archived: Boolean)

data class ExerciseRow(
    @Embedded val exercise: ExerciseEntity,
    @Relation(parentColumn = "id", entityColumn = "exercise_id", entity = ExerciseModuleEntity::class, projection = ["module"])
    val modules: List<String>,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(ExerciseCategoryEntity::class, parentColumn = "exercise_id", entityColumn = "category_id"),
    )
    val categories: List<CategoryEntity>,
    @ColumnInfo(name = "last_used_at") val lastUsedAt: Long?,
)

private const val ROW = "SELECT exercise.*, (SELECT MAX(done_at) FROM logged_set WHERE exercise_id = exercise.id) AS last_used_at FROM exercise"

@Dao
abstract class ExerciseDao {
    @Transaction
    @Query("$ROW WHERE archived = 0 ORDER BY name COLLATE NOCASE, id")
    abstract fun active(): Flow<List<ExerciseRow>>

    /** Active and archived alike, in no promised order (moreGroups orders them). */
    @Transaction
    @Query(ROW)
    abstract fun all(): Flow<List<ExerciseRow>>

    @Transaction
    @Query("$ROW WHERE id = :id")
    abstract suspend fun row(id: String): ExerciseRow?

    @Insert protected abstract suspend fun insert(row: ExerciseEntity)
    @Update protected abstract suspend fun update(row: ExerciseEntity)
    @Insert protected abstract suspend fun insertModules(rows: List<ExerciseModuleEntity>)

    // Only the tags this build knows: one a newer build wrote stays.
    @Query("DELETE FROM exercise_module WHERE exercise_id = :exerciseId AND module IN (:known)")
    protected abstract suspend fun clearModules(exerciseId: String, known: List<String>)

    @Insert protected abstract suspend fun insertCategories(rows: List<ExerciseCategoryEntity>)

    @Query("DELETE FROM exercise_category WHERE exercise_id = :exerciseId")
    protected abstract suspend fun clearCategories(exerciseId: String)

    @Query("SELECT * FROM exercise WHERE id = :id")
    abstract suspend fun byId(id: String): ExerciseEntity?

    @Query("SELECT id, name, archived FROM exercise")
    protected abstract suspend fun names(): List<NameRow>

    /**
     * SPEC:R102: the exercises named [name], case ignored for every letter, [exceptId] left out. Compared in Kotlin:
     * SQLite's NOCASE folds A-Z only, so "écarté" would pass beside "Écarté".
     */
    open suspend fun sameName(name: String, exceptId: String?): List<NameRow> =
        names().filter { it.id != exceptId && it.name.equals(name, ignoreCase = true) }

    /** Archived exercises leave the list; their logged sets stay. */
    @Query("UPDATE exercise SET archived = 1 WHERE id = :id")
    abstract suspend fun archive(id: String)

    @Query("UPDATE exercise SET archived = 0 WHERE id = :id")
    abstract suspend fun unarchive(id: String)

    @Query("SELECT count(*) FROM logged_set WHERE exercise_id = :id")
    abstract suspend fun loggedSets(id: String): Int

    /**
     * Writes [row] and replaces its known tags and its categories whole, in one transaction. The name is checked
     * inside it, so two quick saves of one name cannot both pass (SPEC:R102). An update keeps
     * the archived flag as it stands now, so an archive landing while the editor was open is not undone.
     */
    @Transaction
    open suspend fun save(row: ExerciseEntity, modules: List<ExerciseModuleEntity>, categories: List<ExerciseCategoryEntity>, isNew: Boolean) {
        require(sameName(row.name, row.id).isEmpty()) { "name not free: ${row.name}" }
        if (isNew) insert(row) else update(row.copy(archived = checkNotNull(byId(row.id)) { "no exercise ${row.id}" }.archived))
        clearModules(row.id, Module.entries.map { it.name })
        insertModules(modules)
        clearCategories(row.id)
        insertCategories(categories)
    }
}

class ExerciseStore(private val db: Db, private val clock: WallClock) {
    fun active(): Flow<List<Exercise>> = flow { emitAll(db().exerciseDao().active()) }.map { rows -> rows.mapNotNull(::toExercise) }

    /** SPEC:R99: every exercise, archived too, with its last use; More orders them with [moreGroups]. */
    fun listed(): Flow<List<ListedExercise>> = flow { emitAll(db().exerciseDao().all()) }
        .map { rows -> rows.mapNotNull { row -> toExercise(row)?.let { ListedExercise(it, row.lastUsedAt) } } }

    suspend fun byId(id: String): Exercise? = db().exerciseDao().row(id)?.let(::toExercise)

    /** SPEC:R102: trims, ignores case, and skips [exceptId] so an exercise keeps its own name. An active clash wins over an archived one. */
    suspend fun checkName(name: String, exceptId: String? = null): NameCheck {
        val clean = name.trim()
        if (clean.isEmpty()) return NameCheck.Empty
        val same = db().exerciseDao().sameName(clean, exceptId)
        same.firstOrNull { !it.archived }?.let { return NameCheck.Taken(it.name) }
        same.firstOrNull()?.let { return NameCheck.Archived(it.id, it.name) }
        return NameCheck.Free
    }

    suspend fun unarchive(id: String) = db().exerciseDao().unarchive(id)

    /** SPEC:R101: how many sets were logged on the exercise, for the type-change question. */
    suspend fun loggedSets(id: String): Int = db().exerciseDao().loggedSets(id)

    /** SPEC:R106: every category, A-Z, case ignored. */
    fun categories(): Flow<List<Category>> =
        flow { emitAll(db().categoryDao().all()) }.map { rows -> rows.map { Category(it.id, it.name) } }

    /** SPEC:R106: trims; a name already there, in any case, gives that category rather than a second one. */
    suspend fun createCategory(name: String): Category {
        val clean = name.trim().also { require(it.isNotEmpty()) { "a category needs a name" } }
        val row = db().categoryDao().create(CategoryEntity(Ids.ulid(clock.now()), clean))
        return Category(row.id, row.name)
    }

    suspend fun add(name: String, kind: ExerciseKind, sided: Boolean, modules: Set<Module>): String =
        create(Exercise("", name, kind, sided, showPartialReps = false, modules = modules))

    /**
     * A new exercise with every field [draft] sets, its id and archived flag ignored. Throws [IllegalArgumentException]
     * unless [checkName] says Free, so no screen can save a clash by mistake.
     */
    suspend fun create(draft: Exercise): String {
        requireFree(draft.name, exceptId = null)
        val id = Ids.ulid(clock.now())
        write(draft.copy(id = id), isNew = true)
        return id
    }

    /** Archiving has its own calls. */
    suspend fun update(exercise: Exercise) {
        requireFree(exercise.name, exceptId = exercise.id)
        write(exercise, isNew = false)
    }

    // An update keeps the stored archived flag (ExerciseDao.save).
    private suspend fun write(e: Exercise, isNew: Boolean) {
        val row = ExerciseEntity(
            id = e.id,
            name = cleanName(e.name),
            kind = e.kind.name,
            sided = e.sided,
            archived = false,
            // SPEC:R101: partial reps are offered on Dynamic exercises only, so any other type saves the switch off.
            showPartialReps = e.showPartialReps && e.kind == ExerciseKind.DYNAMIC,
            restSeconds = e.restSeconds,
            note = e.note?.takeIf { it.isNotBlank() },
        )
        val links = e.categories.distinctBy { it.id }.map { ExerciseCategoryEntity(Ids.ulid(clock.now()), e.id, it.id) }
        db().exerciseDao().save(row, tags(e.id, e.modules), links, isNew)
    }

    suspend fun archive(id: String) = db().exerciseDao().archive(id)

    private suspend fun requireFree(name: String, exceptId: String?) {
        val check = checkName(name, exceptId)
        require(check == NameCheck.Free) { "name not free: $check" }
    }

    private fun cleanName(name: String): String = name.trim().also { require(it.isNotEmpty()) { "an exercise needs a name" } }

    private fun tags(exerciseId: String, modules: Set<Module>) =
        Module.entries.filter { it in modules }.map { ExerciseModuleEntity(Ids.ulid(clock.now()), exerciseId, it.name) }

    // A name this build does not know (a backup from a newer one) is skipped: a tag drops from its exercise, a kind
    // leaves that exercise out of the list (its sets stay), rather than failing the whole list.
    private fun toExercise(row: ExerciseRow): Exercise? = Exercise(
        id = row.exercise.id,
        name = row.exercise.name,
        kind = ExerciseKind.entries.firstOrNull { it.name == row.exercise.kind } ?: return null,
        sided = row.exercise.sided,
        showPartialReps = row.exercise.showPartialReps,
        modules = row.modules.mapNotNull { name -> Module.entries.firstOrNull { it.name == name } }.toSet(),
        restSeconds = row.exercise.restSeconds,
        note = row.exercise.note,
        categories = row.categories.map { Category(it.id, it.name) }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }),
        archived = row.exercise.archived,
    )
}
