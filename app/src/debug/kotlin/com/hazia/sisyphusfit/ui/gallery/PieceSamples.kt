package com.hazia.sisyphusfit.ui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hazia.sisyphusfit.R
import com.hazia.sisyphusfit.ui.stone.CarvedEdge
import com.hazia.sisyphusfit.ui.stone.CheckBox
import com.hazia.sisyphusfit.ui.stone.ChipRow
import com.hazia.sisyphusfit.ui.stone.ChoiceChip
import com.hazia.sisyphusfit.ui.stone.DayToggles
import com.hazia.sisyphusfit.ui.stone.DragHandle
import com.hazia.sisyphusfit.ui.stone.ReorderList
import com.hazia.sisyphusfit.ui.stone.RoutineCard
import com.hazia.sisyphusfit.ui.stone.OptionList
import com.hazia.sisyphusfit.ui.stone.TextBox
import com.hazia.sisyphusfit.ui.stone.ValueRow
import com.hazia.sisyphusfit.ui.stone.Eyebrow
import com.hazia.sisyphusfit.ui.stone.Chip
import com.hazia.sisyphusfit.ui.stone.FlatRow
import com.hazia.sisyphusfit.ui.stone.HeaderRow
import com.hazia.sisyphusfit.ui.stone.Pill
import com.hazia.sisyphusfit.ui.stone.Segmented
import com.hazia.sisyphusfit.ui.stone.Stepper
import com.hazia.sisyphusfit.ui.stone.StoneIcon
import com.hazia.sisyphusfit.ui.stone.Switch
import com.hazia.sisyphusfit.ui.stone.Tags
import com.hazia.sisyphusfit.ui.stone.WornCard
import com.hazia.sisyphusfit.ui.stone.carvedLine
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens

/** Every shared piece once, with sample content from the decided mockups; the gallery and the tests show it. */
@Composable
fun PieceSamples(modifier: Modifier = Modifier) {
    var weight by remember { mutableIntStateOf(60) }
    var reps by remember { mutableIntStateOf(5) }
    var partials by remember { mutableIntStateOf(0) }
    var checked by remember { mutableStateOf(true) }
    var on by remember { mutableStateOf(false) }
    var segment by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("Elbows under shoulders.\nSqueeze the glutes.") }
    var modules by remember { mutableStateOf(setOf("Strength")) }
    var rest by remember { mutableIntStateOf(0) }
    val rests = listOf("Default", "None", "60 s")
    var days by remember { mutableIntStateOf(0b0001001) }
    val order = remember { mutableStateListOf("Squat", "Plank", "Lunge") }
    Column(modifier) {
        HeaderRow("Tuesday morning", clock = "12:40", onBack = {}, onFinish = {})
        Column(Modifier.padding(horizontal = Theme.space.gutter), verticalArrangement = Arrangement.spacedBy(Theme.space.gap)) {
            StoneText("Bench press", style = Theme.type.exercise)
            Tags(listOf("Strength", "Upper body"))
            Chip("Training frequency", onClick = {})
            Stepper("$weight", "kg", onMinus = { weight-- }, onPlus = { weight++ }, onTapValue = {})
            Stepper("$reps", "reps", onMinus = { reps-- }, onPlus = { reps++ }, onTapValue = {}, pebble = Tokens.Radius.pebbleA)
            Stepper("$partials", "partials", onMinus = { partials-- }, onPlus = { partials++ }, onTapValue = {}, small = true)
            Eyebrow("Modules", Modifier.padding(top = Theme.space.section - Theme.space.gap))
            WornCard(onClick = {}) {
                StoneIcon(R.drawable.ic_module_strength)
                Column(Modifier.weight(1f)) {
                    StoneText("Strength", style = Theme.type.body)
                    StoneText("3 sessions this week", style = Theme.type.label.copy(color = Tokens.Colors.inkSecondary))
                }
                StoneIcon(R.drawable.ic_chevron, tint = Tokens.Colors.inkSecondary)
            }
            FlatRow(onClick = {}) {
                StoneText("Backup folder", Modifier.weight(1f), style = Theme.type.body)
                StoneIcon(R.drawable.ic_chevron, tint = Tokens.Colors.inkSecondary)
            }
            StoneText("Last time · Today", Modifier.carvedLine(CarvedEdge.Bottom).padding(bottom = 6.dp), style = Theme.type.label)
            StoneText("27 October", Modifier.carvedLine(CarvedEdge.Top, faded = true, cut = Tokens.Colors.lineSpindle).padding(top = 8.dp), style = Theme.type.label)
            CheckBox(checked, { checked = it }, label = "Show partial reps")
            Switch(on, { on = it }, label = "Scheduled backup")
            Segmented(listOf("Balanced", "Compact"), segment, { segment = it })
            Pill("Add a note", onClick = {}, icon = R.drawable.ic_edit)
            TextBox(name, { name = it }, label = "Name", hint = "Its name", error = if (name.isBlank()) "Give it a name." else null)
            TextBox(note, { note = it }, label = "Notes", hint = "Cues, equipment, anything to remember", singleLine = false)
            ChipRow {
                listOf("Strength", "Stamina", "Mobility and balance").forEach { m ->
                    ChoiceChip(m, m in modules, onToggle = { modules = if (m in modules) modules - m else modules + m })
                }
            }
            ValueRow("Default rest", rests[rest], onClick = {})
            OptionList(rests.take(3), rest, onPick = { rest = it })
            DayToggles(days, { days = it })
            ReorderList(order, key = { it }, onMove = { from, to -> order.add(to, order.removeAt(from)) }) { name, handle ->
                FlatRow {
                    DragHandle("Move $name", handle)
                    StoneText(name, Modifier.weight(1f), style = Theme.type.rowTitle)
                }
            }
            RoutineCard("Legs", "3 exercises", onStart = {})
        }
    }
}
