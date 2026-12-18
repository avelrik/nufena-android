package com.nufena.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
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
    error = ErrorRed,
)

@Composable
fun NufenaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
