package com.nufena.app.ui

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.ripple.LocalRippleTheme
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material.ripple.RippleTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF1F1F1F)
val Paper = Color(0xFFFFFFFF)
val Accent = Color(0xFFA15C00)
val AccentSoft = Color(0xFFFDF1DC)
val Muted = Color(0xFF6B7280)
val Line = Color(0xFFE3E3E3)
val ErrorRed = Color(0xFFB3261E)

private val Colors = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    primaryContainer = AccentSoft,
    onPrimaryContainer = Ink,
    background = Paper,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF0F4F9),
    onSurfaceVariant = Muted,
    outline = Line,
    outlineVariant = ChipLine,
    error = ErrorRed,
)

@Composable
fun NufenaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors) {
        val primary = MaterialTheme.colorScheme.primary
        CompositionLocalProvider(
            LocalTextSelectionColors provides TextSelectionColors(primary, primary.copy(alpha = .28f)),
            LocalRippleTheme provides NufenaRipple,
            content = content,
        )
    }
}

// Material 3 1.2 uses LocalRippleTheme. Give both Material and foundation controls
// the same state layer without setting their ripple colors one at a time.
private object NufenaRipple : RippleTheme {
    @Composable override fun defaultColor(): Color = MaterialTheme.colorScheme.primary
    @Composable override fun rippleAlpha(): RippleAlpha = RippleAlpha(
        draggedAlpha = .16f, focusedAlpha = .12f, hoveredAlpha = .08f, pressedAlpha = .12f,
    )
}
