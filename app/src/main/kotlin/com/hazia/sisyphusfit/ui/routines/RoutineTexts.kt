package com.hazia.sisyphusfit.ui.routines

import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.data.Routine
import com.hazia.sisyphusfit.data.RoutineItem

private val DayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

/** SPEC:R132: the name; with none, the first two exercises and how many more. */
fun routineTitle(r: Routine): String {
    if (r.name.isNotEmpty()) return r.name
    val names = r.items.map { it.exerciseName }
    return when (names.size) {
        0 -> ""
        1 -> names[0]
        2 -> "${names[0]} and ${names[1]}"
        else -> "${names[0]}, ${names[1]} and ${names.size - 2} more"
    }
}

/** SPEC:R130: the picked days in week order, "Mon · Thu"; null when none is picked. */
fun daysLine(weekdays: Int): String? =
    DayNames.filterIndexed { i, _ -> weekdays and (1 shl i) != 0 }.takeIf { it.isNotEmpty() }?.joinToString(" · ")

/** SPEC:R130: a row's second line under More, "3 exercises · Mon · Thu". */
fun rowLine(r: Routine): String {
    val count = if (r.items.size == 1) "1 exercise" else "${r.items.size} exercises"
    return listOfNotNull(count, daysLine(r.weekdays)).joinToString(" · ")
}

/**
 * SPEC:R133: an exercise's values in one notation, "3 × 10 · 40 kg · 60 s rest"; null when none is set. Only the
 * measures the exercise's type takes are shown, so a value left from a type change (R101) is not.
 */
fun itemLine(i: RoutineItem): String? {
    val measure = when (i.kind) {
        ExerciseKind.DYNAMIC -> i.targetReps?.toString()
        ExerciseKind.ISOMETRIC, ExerciseKind.TIMED -> i.targetSeconds?.let(::duration)
        ExerciseKind.DISTANCE -> i.targetDistanceMetres?.let(::distance)
    }?.let { if (i.sided) "$it per side" else it }
    val head = when {
        i.targetSets > 0 && measure != null -> "${i.targetSets} × $measure"
        i.targetSets > 0 -> if (i.targetSets == 1) "1 set" else "${i.targetSets} sets"
        else -> measure
    }
    val weight = i.targetWeightGrams?.takeIf { i.kind == ExerciseKind.DYNAMIC }?.let(::kilograms)
    val rest = i.restSeconds?.let { if (it == 0) "no rest" else "${duration(it)} rest" }
    return listOfNotNull(head, weight, rest).takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

// As R103's rest choices read: whole minutes from 2 min, seconds below.
private fun duration(seconds: Int): String = if (seconds >= 120 && seconds % 60 == 0) "${seconds / 60} min" else "$seconds s"

private fun distance(metres: Int): String = if (metres >= 1_000) "${thousands(metres.toLong())} km" else "$metres m"

// Weight is stored in grams and entered with up to two decimals (R68): 61250 g reads "61.25 kg".
private fun kilograms(grams: Long): String = "${thousands(grams)} kg"

// 61250 -> "61.25", 40000 -> "40": thousandths as a decimal with no trailing zeros.
private fun thousands(value: Long): String {
    val rest = value % 1_000
    if (rest == 0L) return (value / 1_000).toString()
    return "${value / 1_000}." + rest.toString().padStart(3, '0').trimEnd('0')
}
