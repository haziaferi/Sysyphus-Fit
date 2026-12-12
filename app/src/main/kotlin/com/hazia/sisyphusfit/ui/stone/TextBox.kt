package com.hazia.sisyphusfit.ui.stone

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.hazia.sisyphusfit.R
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens
import com.hazia.sisyphusfit.ui.theme.sisifo

/**
 * A text box: its [label] above, then a flat row's outline holding the text, [hint] while it is empty. With [singleLine] false it grows with its text and never
 * scrolls inside (SPEC:R109). [error] shows under it with the info mark and weight 500 as cues besides colour, and is
 * read with the box (SPEC:R53). Its focus shows on the outline (SPEC:R127); [focus] lets the screen move focus to it.
 */
@Composable
fun TextBox(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    hint: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    error: String? = null,
    focus: FocusRequester? = null,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
) {
    val source = remember { MutableInteractionSource() }
    val body = Theme.type.body.copy(color = Tokens.Colors.inkPrimary)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Theme.space.eyebrow)) {
        // The box reads its label and its error itself; the visible words are not read twice.
        Box(Modifier.clearAndSetSemantics {}) { StoneText(label, style = Theme.type.label.copy(color = Tokens.Colors.inkSecondary)) }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
                .semantics {
                    contentDescription = label
                    if (error != null) error(error)
                },
            textStyle = body,
            singleLine = singleLine,
            keyboardOptions = keyboard,
            interactionSource = source,
            cursorBrush = SolidColor(Tokens.Colors.inkPrimary),
            decorationBox = { inner ->
                Box(
                    Modifier
                        .testTag("piece:text-box")
                        .fillMaxWidth()
                        .heightIn(min = Theme.size.row)
                        .elevation(Tokens.Elevation.edgeInset, WornShape)
                        .stoneIndication(source, WornShape)
                        .padding(horizontal = Theme.space.pad, vertical = Theme.space.padY),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) StoneText(hint, style = body.copy(color = Tokens.Colors.inkSecondary))
                    inner()
                }
            },
        )
        if (error != null) {
            Row(
                Modifier.clearAndSetSemantics { testTag = "piece:text-box-error" },
                horizontalArrangement = Arrangement.spacedBy(Theme.space.eyebrow),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StoneIcon(R.drawable.ic_info, tint = Tokens.Colors.inkPrimary)
                StoneText(error, style = body.copy(fontWeight = FontWeight(500), fontFamily = sisifo(500, Theme.type.roles.body.carve)))
            }
        }
    }
}
