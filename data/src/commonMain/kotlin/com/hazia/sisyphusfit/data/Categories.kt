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

    @Query("SELECT * FROM category ORDER BY id")
    protected abstract suspend fun every(): List<CategoryEntity>

    @Insert protected abstract suspend fun insert(row: CategoryEntity)

    /**
     * The category named [row]'s name, case ignored for every letter: the existing one, or [row] written now. Compared
     * in Kotlin, as SQLite's NOCASE folds A-Z only (review M2, 2026-11-27).
     */
    @Transaction
    open suspend fun create(row: CategoryEntity): CategoryEntity =
        every().firstOrNull { it.name.equals(row.name, ignoreCase = true) } ?: row.also { insert(it) }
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
