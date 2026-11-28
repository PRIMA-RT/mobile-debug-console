package com.alpharays.mobiledebugconsole.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import com.alpharays.mobiledebugconsole.internal.DebugConsoleStore
import kotlin.math.roundToInt

/** Full-size overlay laid over the host content; empty areas have no pointer input so touches pass through. */
@Composable
internal fun InWindowOverlay(store: DebugConsoleStore) {
    val ui by store.ui.collectAsState()
    val badge by store.badge.collectAsState()
    val density = LocalDensity.current

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fullHeightPx = constraints.maxHeight.toFloat()
        if (ui.panelOpen) {
            ConsolePanel(
                store = store,
                onResize = { dy ->
                    if (fullHeightPx > 0f) store.setPanelHeightFraction(store.ui.value.panelHeightFraction - dy / fullHeightPx)
                },
                onSearchFocusChanged = {},
                padForIme = true,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(maxHeight * ui.panelHeightFraction),
            )
        } else {
            BoxWithConstraints(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(BubbleMargin),
            ) {
                val bubblePx = with(density) { BubbleSize.toPx() }
                val maxX = (constraints.maxWidth - bubblePx).coerceAtLeast(0f)
                val maxY = (constraints.maxHeight - bubblePx).coerceAtLeast(0f)
                var drag by remember { mutableStateOf<Offset?>(null) }
                val resting = Offset(if (ui.bubbleOnRight) maxX else 0f, maxY * ui.bubbleYFraction)
                val position = drag ?: resting
                FloatingBubble(
                    badge = badge,
                    onTap = { store.setPanelOpen(true) },
                    onDrag = { delta ->
                        val p = (drag ?: resting) + delta
                        drag = Offset(p.x.coerceIn(0f, maxX), p.y.coerceIn(0f, maxY))
                    },
                    onDragEnd = {
                        drag?.let { p ->
                            store.setBubblePosition(onRight = p.x + bubblePx / 2 > constraints.maxWidth / 2f, yFraction = if (maxY > 0f) p.y / maxY else 0f)
                        }
                        drag = null
                    },
                    modifier = Modifier.offset { IntOffset(position.x.roundToInt(), position.y.roundToInt()) },
                )
            }
        }
    }
}

internal interface OverlayWindowHost {
    fun onBubbleTap()
    fun onSearchFocusChanged(focused: Boolean)
}

/** Content for a host window that is itself sized to the bubble or the panel (iOS); the host does dragging natively. */
@Composable
internal fun WindowSizedOverlay(store: DebugConsoleStore, host: OverlayWindowHost) {
    val ui by store.ui.collectAsState()
    val badge by store.badge.collectAsState()
    Box(Modifier.fillMaxSize()) {
        if (ui.panelOpen) {
            ConsolePanel(
                store = store,
                onResize = null,
                onSearchFocusChanged = host::onSearchFocusChanged,
                padForIme = false,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            FloatingBubble(
                badge = badge,
                onTap = host::onBubbleTap,
                onDrag = null,
                onDragEnd = {},
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}
