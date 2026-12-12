package com.hazia.sisyphusfit.ui.routines

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import com.hazia.sisyphusfit.data.ExerciseKind
import com.hazia.sisyphusfit.data.RoutineItem
import com.hazia.sisyphusfit.ui.exercises.RestChoices
import com.hazia.sisyphusfit.ui.exercises.SheetAction
import com.hazia.sisyphusfit.ui.exercises.restLabel
import com.hazia.sisyphusfit.ui.stone.OptionList
import com.hazia.sisyphusfit.ui.stone.Stepper
import com.hazia.sisyphusfit.ui.stone.TextBox
import com.hazia.sisyphusfit.ui.stone.ValueRow
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens

// The most a set count goes to by its pebbles; a plan of more sets than this is not one a person keeps.
private const val MAX_SETS = 99

/** SPEC:R133: a rest as its list and its row read it; null is the exercise's own. */
private fun restChoice(seconds: Int?): String = if (seconds == null) "Exercise's own" else restLabel(seconds)

/** SPEC:R133: the rest row's value: the exercise's own names its length when it has one ("Exercise's own (60 s)"). */
fun restValue(seconds: Int?, exerciseRest: Int?): String = when {
    seconds != null -> restLabel(seconds)
    exerciseRest != null -> "Exercise's own (${restLabel(exerciseRest)})"
    else -> "Exercise's own"
}

/**
 * A routine exercise's values (SPEC:R133): its name as the title in the row-title style; "Sets" by the stepper, "—"
 * while unset; the measure its type takes, typed; the rest as a value row that opens R108's list, [choosingRest]
 * showing that list in its place; then "Done". Every change goes to [onChange] at once, so the sheet closing by its
 * scrim or Back loses nothing.
 */
@Composable
fun ColumnScope.RoutineItemSheet(
    item: RoutineItem,
    exerciseRest: Int?,
    onChange: (RoutineItem) -> Unit,
    onDone: () -> Unit,
    choosingRest: Boolean = false,
    onChooseRest: (Boolean) -> Unit = {},
) {
    // A section's space under the name: the fields' labels sit an eyebrow above their controls, so less would tie
    // "Sets" to the name as much as to its stepper.
    StoneText(item.exerciseName, Modifier.padding(bottom = Theme.space.section).semantics { heading() }, style = Theme.type.rowTitle)
    if (choosingRest) {
        Label("Rest")
        Spacer(Modifier.height(Theme.space.eyebrow))
        OptionList(
            RestChoices.map(::restChoice),
            RestChoices.indexOf(item.restSeconds),
            onPick = { i ->
                onChange(item.copy(restSeconds = RestChoices[i]))
                onChooseRest(false)
            },
            // Seven rows: in landscape and at font size 2.0 they are taller than the screen.
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        )
        Spacer(Modifier.height(Theme.space.section))
        return
    }
    Column(
        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Theme.space.section),
    ) {
        Column(Modifier.testTag("field:sets"), verticalArrangement = Arrangement.spacedBy(Theme.space.eyebrow)) {
            Label("Sets")
            Stepper(
                value = if (item.targetSets == 0) "—" else item.targetSets.toString(),
                unit = null,
                onMinus = { if (item.targetSets > 0) onChange(item.copy(targetSets = item.targetSets - 1)) },
                onPlus = { if (item.targetSets < MAX_SETS) onChange(item.copy(targetSets = item.targetSets + 1)) },
                onTapValue = null,
                name = "sets",
            )
        }
        val side = if (item.sided) " per side" else ""
        val key = item.exerciseId
        when (item.kind) {
            ExerciseKind.DYNAMIC -> {
                NumberBox("Reps$side", item.targetReps?.toString().orEmpty(), Whole(3), "reps", key) { onChange(item.copy(targetReps = it?.toInt())) }
                NumberBox("Weight (kg)", item.targetWeightGrams?.let(::kilograms).orEmpty(), Kilograms, "weight", key) {
                    onChange(item.copy(targetWeightGrams = it))
                }
            }
            ExerciseKind.ISOMETRIC, ExerciseKind.TIMED ->
                NumberBox("Seconds$side", item.targetSeconds?.toString().orEmpty(), Whole(4), "seconds", key) { onChange(item.copy(targetSeconds = it?.toInt())) }
            ExerciseKind.DISTANCE ->
                NumberBox("Distance (m)$side", item.targetDistanceMetres?.toString().orEmpty(), Whole(6), "distance", key) {
                    onChange(item.copy(targetDistanceMetres = it?.toInt()))
                }
        }
        ValueRow("Rest", restValue(item.restSeconds, exerciseRest), onClick = { onChooseRest(true) }, modifier = Modifier.testTag("field:rest"))
    }
    // "Done" a section below the last field, as the fields are from each other; SheetAction adds a gap of its own.
    Spacer(Modifier.height(Theme.space.section - Theme.space.gap))
    SheetAction("Done", onDone)
}

@Composable
private fun Label(text: String) = StoneText(text, style = Theme.type.label.copy(color = Tokens.Colors.inkSecondary))

/** What a number box accepts and the value it reads; null for an empty box. */
private sealed interface NumberForm {
    fun accepts(text: String): Boolean
    fun read(text: String): Long?
}

/** Whole numbers of up to [digits] digits. */
private class Whole(private val digits: Int) : NumberForm {
    override fun accepts(text: String) = text.length <= digits && text.all(Char::isDigit)
    override fun read(text: String) = text.toLongOrNull()
}

/** Kilograms with up to two decimals (SPEC:R68), read as grams; "," is taken as the decimal point too. */
private object Kilograms : NumberForm {
    private val form = Regex("""\d{0,4}([.,]\d{0,2})?""")
    override fun accepts(text: String) = form.matches(text)
    override fun read(text: String): Long? {
        val parts = text.replace(',', '.').split('.')
        val whole = parts[0].ifEmpty { if (parts.size > 1 && parts[1].isNotEmpty()) "0" else return null }.toLong()
        val decimals = parts.getOrNull(1).orEmpty().padEnd(3, '0').toLong()
        return whole * 1_000 + decimals
    }
}

// 40000 -> "40", 42500 -> "42.5": the box shows what the person would type.
private fun kilograms(grams: Long): String {
    val rest = grams % 1_000
    return if (rest == 0L) "${grams / 1_000}" else "${grams / 1_000}." + rest.toString().padStart(3, '0').trimEnd('0')
}

/**
 * A typed value: the box keeps the text as typed ("42." on the way to "42.5"), refuses what [form] does not accept, and
 * sends the value it reads on every change. [key] starts the text afresh for another exercise.
 */
@Composable
private fun NumberBox(label: String, initial: String, form: NumberForm, tag: String, key: Any, onValue: (Long?) -> Unit) {
    var text by remember(key) { mutableStateOf(initial) }
    TextBox(
        text,
        { typed ->
            if (form.accepts(typed)) {
                text = typed
                onValue(form.read(typed))
            }
        },
        label = label,
        hint = "—",
        modifier = Modifier.testTag("field:$tag"),
        keyboard = KeyboardOptions(keyboardType = if (form is Kilograms) KeyboardType.Decimal else KeyboardType.Number),
    )
}
