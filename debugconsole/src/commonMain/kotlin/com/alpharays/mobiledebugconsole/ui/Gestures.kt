package com.alpharays.mobiledebugconsole.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

// Deltas are measured in root space because the dragged node moves under the finger, so local deltas
// would feed back. Not used on iOS, where the whole window moves and native pan recognizers drag instead.
@Composable
internal fun Modifier.rootSpaceDrag(
    onTap: (() -> Unit)?,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
): Modifier {
    val currentTap by rememberUpdatedState(onTap)
    val currentDrag by rememberUpdatedState(onDrag)
    val currentEnd by rememberUpdatedState(onDragEnd)
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun toRoot(local: Offset): Offset =
        coordinates[0]?.takeIf { it.isAttached }?.localToRoot(local) ?: local
    return onGloballyPositioned { coordinates[0] = it }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = toRoot(down.position)
            var last = start
            var dragging = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (dragging) currentEnd() else currentTap?.invoke()
                    change.consume()
                    break
                }
                val now = toRoot(change.position)
                if (!dragging && (now - start).getDistance() > viewConfiguration.touchSlop) dragging = true
                if (dragging) {
                    currentDrag(now - last)
                    last = now
                    change.consume()
                }
            }
        }
    }
}

@Composable
internal fun Modifier.tapOnly(onTap: () -> Unit): Modifier {
    val currentTap by rememberUpdatedState(onTap)
    return pointerInput(Unit) { detectTapGestures { currentTap() } }
}
