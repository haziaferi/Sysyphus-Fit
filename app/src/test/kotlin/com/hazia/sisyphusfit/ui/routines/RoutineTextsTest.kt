package com.hazia.sisyphusfit.ui.routines

import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.data.Routine
import com.hazia.sisyphusfit.data.RoutineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** SPEC:R132's titles, SPEC:R130's row line and SPEC:R133's values line, one notation everywhere. */
class RoutineTextsTest {
    private fun item(
        name: String,
        kind: ExerciseKind = ExerciseKind.DYNAMIC,
        sided: Boolean = false,
        sets: Int = 0,
        reps: Int? = null,
        grams: Long? = null,
        seconds: Int? = null,
        metres: Int? = null,
        rest: Int? = null,
    ) = RoutineItem(null, "id-$name", name, kind, sided, sets, reps, grams, seconds, metres, rest)

    private fun routine(name: String, vararg names: String, weekdays: Int = 0) =
        Routine(null, name, weekdays, archived = false, items = names.map { item(it) })

    @Test fun aNameIsTheTitle() = assertEquals("Legs", routineTitle(routine("Legs", "Squat", "Plank")))

    @Test fun anUnnamedRoutineIsTitledByItsExercises() {
        assertEquals("Squat", routineTitle(routine("", "Squat")))
        assertEquals("Squat and Plank", routineTitle(routine("", "Squat", "Plank")))
        assertEquals("Squat, Plank and 1 more", routineTitle(routine("", "Squat", "Plank", "Lunge")))
        assertEquals("Squat, Plank and 3 more", routineTitle(routine("", "Squat", "Plank", "Lunge", "Row", "Dip")))
    }

    @Test fun daysReadInWeekOrder() {
        assertEquals("Mon · Thu", daysLine(0b0001001))
        assertEquals("Mon · Tue · Wed · Thu · Fri · Sat · Sun", daysLine(0b1111111))
        assertEquals("Sun", daysLine(0b1000000))
        assertNull(daysLine(0))
    }

    @Test fun theRowLineCountsExercisesThenDays() {
        assertEquals("3 exercises · Mon · Thu", rowLine(routine("Legs", "Squat", "Plank", "Lunge", weekdays = 0b0001001)))
        assertEquals("3 exercises", rowLine(routine("Legs", "Squat", "Plank", "Lunge")))
        assertEquals("1 exercise · Sun", rowLine(routine("Legs", "Squat", weekdays = 0b1000000)))
    }

    // SPEC:R133's examples and its acceptance.
    @Test fun theValuesLineOfR133() {
        assertEquals("3 × 10 · 60 s rest", itemLine(item("Squat", sets = 3, reps = 10, rest = 60)))
        assertEquals("3 × 45 s", itemLine(item("Plank", ExerciseKind.ISOMETRIC, sets = 3, seconds = 45)))
        assertEquals("3 × 8 per side", itemLine(item("Lunge", sided = true, sets = 3, reps = 8)))
        assertEquals("3 × 45 s · 60 s rest", itemLine(item("Plank", ExerciseKind.ISOMETRIC, sets = 3, seconds = 45, rest = 60)))
    }

    // Question 1 of the plan, provisional: the weight after the reps.
    @Test fun weightFollowsTheReps() {
        assertEquals("3 × 10 · 40 kg", itemLine(item("Squat", sets = 3, reps = 10, grams = 40_000)))
        assertEquals("3 × 10 · 40 kg · 60 s rest", itemLine(item("Squat", sets = 3, reps = 10, grams = 40_000, rest = 60)))
        assertEquals("5 × 5 · 61.25 kg", itemLine(item("Squat", sets = 5, reps = 5, grams = 61_250)))
        assertEquals("5 × 5 · 62.5 kg", itemLine(item("Squat", sets = 5, reps = 5, grams = 62_500)))
    }

    @Test fun restReadsAsTheRestChoicesDo() {
        assertEquals("3 × 10 · no rest", itemLine(item("Squat", sets = 3, reps = 10, rest = 0)))
        assertEquals("3 × 10 · 2 min rest", itemLine(item("Squat", sets = 3, reps = 10, rest = 120)))
        assertEquals("3 × 10 · 90 s rest", itemLine(item("Squat", sets = 3, reps = 10, rest = 90)))
        assertEquals("3 × 2 min", itemLine(item("Run", ExerciseKind.TIMED, sets = 3, seconds = 120)))
        assertEquals("3 × 30 s per side", itemLine(item("Side plank", ExerciseKind.ISOMETRIC, sided = true, sets = 3, seconds = 30)))
    }

    @Test fun distanceInMetresThenKilometres() {
        assertEquals("4 × 400 m", itemLine(item("Run", ExerciseKind.DISTANCE, sets = 4, metres = 400)))
        assertEquals("1 × 1.5 km", itemLine(item("Run", ExerciseKind.DISTANCE, sets = 1, metres = 1_500)))
        assertEquals("5 km", itemLine(item("Run", ExerciseKind.DISTANCE, metres = 5_000)))
    }

    @Test fun onlySomeValuesSet() {
        assertEquals("10", itemLine(item("Squat", reps = 10)))
        assertEquals("60 s rest", itemLine(item("Squat", rest = 60)))
        assertEquals("3 sets", itemLine(item("Squat", sets = 3)))
        assertEquals("1 set · 60 s rest", itemLine(item("Squat", sets = 1, rest = 60)))
        assertEquals("40 kg", itemLine(item("Squat", grams = 40_000)))
        assertEquals("8 per side", itemLine(item("Lunge", sided = true, reps = 8)))
    }

    @Test fun nothingSetIsNoLine() = assertNull(itemLine(item("Squat")))

    // A value the type does not take (left from a type change, R101) is not shown.
    @Test fun valuesOfAnotherTypeAreLeftOut() {
        assertEquals("3 × 10", itemLine(item("Squat", sets = 3, reps = 10, seconds = 45, metres = 400)))
        assertEquals("3 × 45 s", itemLine(item("Plank", ExerciseKind.ISOMETRIC, sets = 3, reps = 10, grams = 40_000, seconds = 45)))
    }
}
