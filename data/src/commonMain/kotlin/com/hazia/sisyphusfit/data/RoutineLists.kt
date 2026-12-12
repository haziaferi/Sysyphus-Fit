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

/** SPEC:R94: the routines whose days include [day] (bit 0 = Monday ... bit 6 = Sunday, SPEC:R28), in [routineOrder]. */
fun todayRoutines(list: List<ListedRoutine>, day: DayOfWeek): List<ListedRoutine> =
    routineOrder(list).filter { it.routine.weekdays and (1 shl (day.isoDayNumber - 1)) != 0 }
