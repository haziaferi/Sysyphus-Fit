package com.hazia.sisyphusfit.ui.stone

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import com.hazia.sisyphusfit.R
import com.hazia.sisyphusfit.ui.theme.Theme
import com.hazia.sisyphusfit.ui.theme.Tokens

/**
 * A list a person orders by hand (SPEC:R132). Each [row] gets a `handle` modifier for its drag handle: a drag starts
 * there only, so a scroll that starts anywhere else on the row never moves it. The dragged row follows the finger and
 * passes a neighbour once it is half over it, the others making room. The handle also carries "Move up" and "Move
 * down" for TalkBack. [onMove] moves the item at `from` to `to`; the caller keeps the list.
 */
@Composable
fun <T> ReorderList(
    items: List<T>,
    key: (T) -> Any,
    onMove: (from: Int, to: Int) -> Unit,
    modifier: Modifier = Modifier,
    row: @Composable (item: T, handle: Modifier) -> Unit,
) {
    val heights = remember { mutableStateMapOf<Any, Int>() }
    var dragged by remember { mutableStateOf<Any?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val keys by rememberUpdatedState(items.map(key))
    val move by rememberUpdatedState(onMove)
    val gap = Theme.space.gap
    val gapPx = with(LocalDensity.current) { gap.toPx() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        items.forEachIndexed { i, item ->
            val k = key(item)
            key(k) {
                val last = items.lastIndex
                val handle = Modifier
                    .minHit()
                    .pointerInput(k) {
                        // The order as this drag has left it: the caller's list catches up a frame later.
                        var order = mutableListOf<Any>()
                        fun stop() {
                            dragged = null
                            offset = 0f
                        }
                        detectVerticalDragGestures(
                            onDragStart = {
                                order = keys.toMutableList()
                                dragged = k
                                offset = 0f
                            },
                            onDragEnd = ::stop,
                            onDragCancel = ::stop,
                        ) { change, amount ->
                            change.consume()
                            offset += amount
                            val at = order.indexOf(k)
                            val below = order.getOrNull(at + 1)?.let { heights[it] }?.plus(gapPx)
                            val above = order.getOrNull(at - 1)?.let { heights[it] }?.plus(gapPx)
                            if (below != null && offset > below / 2) {
                                order.add(at + 1, order.removeAt(at))
                                move(at, at + 1)
                                offset -= below
                            } else if (above != null && offset < -above / 2) {
                                order.add(at - 1, order.removeAt(at))
                                move(at, at - 1)
                                offset += above
                            }
                        }
                    }
                    .semantics {
                        customActions = listOfNotNull(
                            if (i > 0) CustomAccessibilityAction("Move up") { move(i, i - 1); true } else null,
                            if (i < last) CustomAccessibilityAction("Move down") { move(i, i + 1); true } else null,
                        )
                    }
                Box(
                    Modifier
                        .onSizeChanged { heights[k] = it.height }
                        .zIndex(if (dragged == k) 1f else 0f)
                        .graphicsLayer { translationY = if (dragged == k) offset else 0f },
                ) { row(item, handle) }
            }
        }
    }
}

/**
 * The drag handle a [ReorderList] row shows at its left edge (SPEC:R132); [modifier] is the row's `handle`, and
 * [description] names the row for TalkBack.
 */
@Composable
fun DragHandle(description: String, modifier: Modifier = Modifier) {
    Box(modifier.semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        StoneIcon(R.drawable.ic_drag, tint = Tokens.Colors.inkSecondary)
    }
}
