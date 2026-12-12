package com.hazia.sisyphusfit.ui.stone

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens
import com.hazia.sisyphusfit.ui.theme.sisifo

// The pill's height in the decided mockups; it grows with its label (SPEC:R56).
private val PILL_HEIGHT = 36.dp

/**
 * A secondary button (SPEC:R65, SPEC:R112). [quiet] drops the fill and keeps the label (the header's Finish).
 */
@Composable
fun Pill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    quiet: Boolean = false,
    description: String? = null,
) {
    val source = remember { MutableInteractionSource() }
    // [description] replaces what TalkBack reads where the label alone is ambiguous ("Bring back Dip").
    Box(modifier.press(onClick, description = description, source = source), contentAlignment = Alignment.Center) {
        PillFace(label, icon = icon, quiet = quiet, source = source)
    }
}

/**
 * How a pill is drawn, without a touch target of its own: [Pill] puts it in one, and a card that is pressed whole shows
 * it as its label (SPEC:R130), so no target sits inside another (SPEC:R52 G3). With [source] it draws that control's press.
 */
@Composable
internal fun PillFace(label: String, @DrawableRes icon: Int? = null, quiet: Boolean = false, source: MutableInteractionSource? = null) {
    val shape = RoundedCornerShape(Tokens.Radius.full)
    val style = Theme.type.body.copy(fontWeight = FontWeight(500), fontFamily = sisifo(500, Theme.type.roles.body.carve))
    Row(
        Modifier
            .testTag(if (quiet) "piece:pill-quiet" else "piece:pill")
            .heightIn(min = PILL_HEIGHT)
            .then(if (quiet) Modifier else Modifier.elevation(Tokens.Elevation.ground, shape).background(Tokens.Colors.surfaceSunk, shape))
            .then(if (source != null) Modifier.stoneIndication(source, shape) else Modifier)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) StoneIcon(icon)
        StoneText(label, style = style)
    }
}
