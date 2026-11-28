package com.alpharays.mobiledebugconsole.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alpharays.mobiledebugconsole.internal.BadgeState

@Composable
internal fun FloatingBubble(
    badge: BadgeState,
    onTap: () -> Unit,
    onDrag: ((Offset) -> Unit)?,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gestures = if (onDrag != null) Modifier.rootSpaceDrag(onTap, onDrag, onDragEnd) else Modifier.tapOnly(onTap)
    Box(modifier.size(BubbleSize).then(gestures)) {
        Box(
            Modifier
                .align(Alignment.Center)
                .size(48.dp)
                .background(Color(0xE6101010), CircleShape)
                .border(1.5.dp, if (badge.unreadErrors > 0) ConsoleColors.Error else ConsoleColors.Accent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(">_", style = ConsoleText.Label.copy(color = ConsoleColors.Accent, fontWeight = FontWeight.Bold, fontSize = 15.sp))
        }
        val count = if (badge.unreadErrors > 0) badge.unreadErrors else badge.unread
        if (count > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .sizeIn(minWidth = 20.dp, minHeight = 20.dp)
                    .background(if (badge.unreadErrors > 0) ConsoleColors.Error else ConsoleColors.SurfaceHigh, RoundedCornerShape(10.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    if (count > 99) "99+" else count.toString(),
                    style = ConsoleText.Label.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White),
                )
            }
        }
    }
}
