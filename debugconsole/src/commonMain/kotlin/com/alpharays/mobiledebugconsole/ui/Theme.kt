package com.alpharays.mobiledebugconsole.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alpharays.mobiledebugconsole.LogLevel

internal object ConsoleColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF161616)
    val SurfaceHigh = Color(0xFF262626)
    val Divider = Color(0xFF333333)
    val Text = Color(0xFFE6E6E6)
    val Muted = Color(0xFF8A8A8A)
    val Accent = Color(0xFF1CE783)
    val Error = Color(0xFFFF5370)

    fun forLevel(level: LogLevel): Color = when (level) {
        LogLevel.VERBOSE -> Color(0xFF9E9E9E)
        LogLevel.DEBUG -> Color(0xFF82AAFF)
        LogLevel.INFO -> Color(0xFFC3E88D)
        LogLevel.WARN -> Color(0xFFFFCB6B)
        LogLevel.ERROR -> Error
        LogLevel.ASSERT -> Color(0xFFC792EA)
    }
}

internal object ConsoleText {
    val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp, color = ConsoleColors.Text)
    val Label = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = ConsoleColors.Text)
}

internal val BubbleSize = 56.dp
internal val BubbleMargin = 8.dp
internal val ResizeHandleHeight = 22.dp
