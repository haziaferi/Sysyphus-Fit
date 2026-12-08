package com.hazia.sisyphusfit.ui.stone

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hazia.sisyphusfit.ui.theme.Tokens

// The lit edge's drop, as drawn in the decided mockups.
private val LIT_DROP = 0.7.dp

/**
 * One of the app's 28 icons (SPEC:R64), cut into the surface (SPEC:R65). Decorative unless [contentDescription] is
 * given by the caller's semantics.
 */
@Composable
fun StoneIcon(@DrawableRes icon: Int, modifier: Modifier = Modifier, tint: Color = Tokens.Colors.inkPrimary, size: Dp = 24.dp) {
    val painter = painterResource(icon)
    Layout(
        modifier = modifier
            .size(size)
            .drawBehind {
                val box = this.size
                translate(top = LIT_DROP.toPx()) {
                    with(painter) { draw(box, colorFilter = ColorFilter.tint(Tokens.Colors.lineCarvedLight)) }
                }
                with(painter) { draw(box, colorFilter = ColorFilter.tint(tint)) }
            },
    ) { _, c -> layout(c.minWidth, c.minHeight) {} }
}
