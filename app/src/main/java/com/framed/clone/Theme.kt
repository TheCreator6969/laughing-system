package com.framed.clone

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF0A0A0B)
val Paper = Color(0xFFF2EFE9)
val Amber = Color(0xFFE8993A)
val Ember = Color(0xFFB5342E)

@Composable
fun FramedTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Amber,
            background = Ink,
            surface = Color(0xFF141415),
            onBackground = Paper,
            onSurface = Paper
        ),
        content = content
    )
}
