package com.hazia.sisyphusfit.ui.stone

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.hazia.sisyphusfit.ui.theme.StoneText
import com.hazia.sisyphusfit.ui.theme.Theme
import kotlinx.coroutines.delay

/** SPEC:R129: Undo's shortest time on screen. */
const val UNDO_MILLIS = 10_000L

/** SPEC:R129: how long Undo stays, as Android's "Time to take action" asks, never under [UNDO_MILLIS]. */
fun undoMillis(context: Context): Long {
    val manager = context.getSystemService(AccessibilityManager::class.java) ?: return UNDO_MILLIS
    val flags = AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS
    return manager.getRecommendedTimeoutMillis(UNDO_MILLIS.toInt(), flags).toLong().coerceAtLeast(UNDO_MILLIS)
}

/**
 * The Undo bar (SPEC:R129): [message] in body type and an "Undo" pill, for the bottom zone above the main bar. It
 * calls [onGone] once [millis] have passed, or [onUndo] on a tap, never both; the caller then removes it. TalkBack reads
 * the message as a polite live region, without moving the focus.
 */
@Composable
fun UndoBar(message: String, onUndo: () -> Unit, onGone: () -> Unit, millis: Long, modifier: Modifier = Modifier, key: Any = message) {
    // [key] starts the time again: two archives in a row with the same words each get their full time (review L2).
    var done by remember(key) { mutableStateOf(false) }
    val gone by rememberUpdatedState(onGone)
    LaunchedEffect(key, millis) {
        delay(millis)
        if (!done) { done = true; gone() }
    }
    Row(
        modifier.testTag("piece:undo-bar").fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Theme.space.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StoneText(message, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = Theme.type.body)
        Pill("Undo", onClick = { if (!done) { done = true; onUndo() } })
    }
}
