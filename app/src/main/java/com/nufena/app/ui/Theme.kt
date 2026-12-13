package com.nufena.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF161514)
val Paper = Color(0xFFFDFCFA)
val Accent = Color(0xFF8A5A1A)
val AccentSoft = Color(0xFFF3EADA)
val Muted = Color(0xFF5B6266)
val Line = Color(0xFFE3E1DC)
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
    surfaceVariant = Color(0xFFF4F2EE),
    onSurfaceVariant = Muted,
    outline = Line,
    error = ErrorRed,
)

@Composable
fun NufenaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
