package com.hazia.sisyphusfit.data

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.isoDayNumber

/**
 * SPEC:R130: the routines in use, latest started first; never-started ones after them, newest made first. The same
 * order as the exercises' (R99, R100). A tie in last start goes to the newer made, so the order never flickers.
 */
fun routineOrder(list: List<ListedRoutine>): List<ListedRoutine> = list
    .filter { !it.routine.archived }
    .sortedWith(
        compareByDescending<ListedRoutine> { it.lastStartedAt != null }
            .thenByDescending { it.lastStartedAt ?: 0 }
            .thenByDescending { it.position },
    )

/** SPEC:R130: the "Archived" group, newest made first. */
fun archivedRoutines(list: List<ListedRoutine>): List<ListedRoutine> =
    list.filter { it.routine.archived }.sortedByDescending { it.position }

/**
 * SPEC:R131: the value that occurs most often in [values] (oldest first); a tie goes to the tied value whose last
 * occurrence is latest. Null for no values.
 */
fun mostFrequent(values: List<Long>): Long? {
    val counts = values.groupingBy { it }.eachCount()
    val most = counts.values.maxOrNull() ?: return null
    return values.last { counts.getValue(it) == most }
}

/** SPEC:R94: the routines whose days include [day] (bit 0 = Monday ... bit 6 = Sunday, SPEC:R28), in [routineOrder]. */
fun todayRoutines(list: List<ListedRoutine>, day: DayOfWeek): List<ListedRoutine> =
    routineOrder(list).filter { it.routine.weekdays and (1 shl (day.isoDayNumber - 1)) != 0 }
