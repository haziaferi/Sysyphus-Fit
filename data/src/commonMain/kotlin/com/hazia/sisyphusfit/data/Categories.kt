package com.hazia.sisyphusfit.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** SPEC:R103, SPEC:R106: the person's categories, each name once whatever its case. */
@Dao
abstract class CategoryDao {
    @Query("SELECT * FROM category ORDER BY name COLLATE NOCASE, id")
    abstract fun all(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM category WHERE name = :name COLLATE NOCASE LIMIT 1")
    abstract suspend fun byName(name: String): CategoryEntity?

    @Insert protected abstract suspend fun insert(row: CategoryEntity)

    /** The category named [row]'s name, case ignored: the existing one, or [row] written now. */
    @Transaction
    open suspend fun create(row: CategoryEntity): CategoryEntity = byName(row.name) ?: row.also { insert(it) }
}

/**
 * SPEC:R103, SPEC:R113: true when a word of [name] starts with [query], case ignored; "we" finds "free weights",
 * "ee" does not. A blank query matches every name, so an empty search box lists them all.
 */
fun matchesWordStart(name: String, query: String): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    return name.split(Regex("[^\\p{L}\\p{N}]+")).any { it.startsWith(q, ignoreCase = true) } ||
        name.startsWith(q, ignoreCase = true)
}
