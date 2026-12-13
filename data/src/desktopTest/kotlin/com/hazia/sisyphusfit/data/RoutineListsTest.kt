package com.hazia.sisyphusfit.data

import kotlinx.datetime.DayOfWeek
import kotlin.test.Test
import kotlin.test.assertEquals

/** SPEC:R130: routines by last start, never-started after them newest made first; Start's cards on their days (SPEC:R94). */
class RoutineListsTest {
    private fun r(id: String, position: Int, started: Long? = null, weekdays: Int = 0, archived: Boolean = false) =
        ListedRoutine(Routine(id, id, weekdays, archived, items = emptyList()), position, started)

    private fun List<ListedRoutine>.ids() = map { it.routine.id }

    @Test fun orderIsLastStartThenNewestMade() {
        val list = listOf(r("A", 0, started = 5_000), r("B", 1), r("C", 2, started = 9_000), r("D", 3), r("E", 4, started = 99_000, archived = true))
        assertEquals(listOf("C", "A", "D", "B"), routineOrder(list).ids())
    }

    // Two routines started at the same moment (a restore, a clock change) keep a fixed order: the newer made first.
    @Test fun aTieInLastStartGoesToTheNewerMade() {
        assertEquals(listOf("B", "A"), routineOrder(listOf(r("A", 0, started = 5_000), r("B", 1, started = 5_000))).ids())
    }

    @Test fun archivedAreNewestMadeFirst() {
        val list = listOf(r("A", 0, archived = true), r("B", 1), r("C", 2, started = 1, archived = true))
        assertEquals(listOf("C", "A"), archivedRoutines(list).ids())
    }

    @Test fun todayUsesTheWeekdayBits() {
        val list = listOf(r("Mon", 0, weekdays = 0b0000001), r("Sun", 1, weekdays = 0b1000000), r("MonThu", 2, weekdays = 0b0001001), r("None", 3))
        assertEquals(listOf("MonThu", "Mon"), todayRoutines(list, DayOfWeek.MONDAY).ids())
        assertEquals(listOf("MonThu"), todayRoutines(list, DayOfWeek.THURSDAY).ids())
        assertEquals(listOf("Sun"), todayRoutines(list, DayOfWeek.SUNDAY).ids())
        assertEquals(emptyList(), todayRoutines(list, DayOfWeek.TUESDAY).ids())
    }

    // SPEC:R131: the value logged most often, a tie going to the value of the latest set among the tied ones.
    @Test fun mostFrequentTieGoesToTheLaterSet() {
        assertEquals(10L, mostFrequent(listOf(10, 10, 8)))
        assertEquals(8L, mostFrequent(listOf(10, 8)))
        assertEquals(8L, mostFrequent(listOf(8, 10, 10, 8)))
        assertEquals(12L, mostFrequent(listOf(12)))
        assertEquals(null, mostFrequent(emptyList()))
    }

    @Test fun archivedNeverInToday() {
        val list = listOf(r("A", 0, weekdays = 0b1111111, archived = true), r("B", 1, weekdays = 0b1111111))
        assertEquals(listOf("B"), todayRoutines(list, DayOfWeek.WEDNESDAY).ids())
    }
}
