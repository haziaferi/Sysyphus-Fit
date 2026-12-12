package com.hazia.sisyphusfit.data

import com.hazia.sisyphusfit.core.Module

/** A heading of More's exercise list (SPEC:R99). */
sealed interface GroupKey {
    data class Of(val module: Module) : GroupKey
    data object Other : GroupKey
    data object Archived : GroupKey
}

data class ExerciseGroup(val key: GroupKey, val exercises: List<ListedExercise>)

// Latest used first; never used after every used one, A-Z among themselves with case ignored (SPEC:R99, SPEC:R100).
private val byUse: Comparator<ListedExercise> =
    compareBy<ListedExercise> { it.lastUsedAt == null }
        .thenByDescending { it.lastUsedAt }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.exercise.name }
        .thenBy { it.exercise.id }

/**
 * SPEC:R99: module groups in Start's order (SPEC:R19) holding the active exercises that carry each module, an exercise
 * under each of its modules; then Other (active, no module); then Archived, whatever their modules. Empty groups are
 * left out.
 */
fun moreGroups(list: List<ListedExercise>): List<ExerciseGroup> {
    val (archived, active) = list.partition { it.exercise.archived }
    val modules = Module.entries.map { m -> GroupKey.Of(m) to active.filter { m in it.exercise.modules } }
    val other = GroupKey.Other to active.filter { it.exercise.modules.isEmpty() }
    return (modules + other + (GroupKey.Archived to archived))
        .filter { (_, exercises) -> exercises.isNotEmpty() }
        .map { (key, exercises) -> ExerciseGroup(key, exercises.sortedWith(byUse)) }
}
