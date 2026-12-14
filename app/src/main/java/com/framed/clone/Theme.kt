package com.framed.clone
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
val Ink = Color(0xFF0A0A0B)
val Paper = Color(0xFFF2EFE9)
val Amber = Color(0xFFE8993A)
@Composable fun FramedTheme(c: @Composable () -> Unit) =
    MaterialTheme(darkColorScheme(primary = Amber, background = Ink, surface = Ink, onBackground = Paper), content = c)
