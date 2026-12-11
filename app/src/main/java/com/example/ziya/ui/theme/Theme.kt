package com.example.ziya.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val IslandColors = lightColorScheme(
    primary = Green,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE1F0E4),
    onPrimaryContainer = DeepGreen,
    secondary = DeepGreen,
    secondaryContainer = Peach,
    onSecondaryContainer = DeepGreen,
    tertiary = Color(0xFF866315),
    tertiaryContainer = Gold,
    background = Cream,
    onBackground = DeepGreen,
    surface = Cream,
    onSurface = DeepGreen,
    surfaceVariant = Color(0xFFEDF2E7),
    onSurfaceVariant = Color(0xFF4B6555),
    outline = Color(0xFF84978A)
)

@Suppress("UNUSED_PARAMETER")
@Composable
fun ZiyaTheme(
    darkTheme: Boolean = false,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(colorScheme = IslandColors, typography = Typography, content = content)
}
