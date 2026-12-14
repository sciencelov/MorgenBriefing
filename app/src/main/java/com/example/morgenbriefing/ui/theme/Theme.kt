package com.example.morgenbriefing.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Indigo, onPrimary = Color.White,
    background = Paper, onBackground = Ink,
    surface = Color.White, onSurface = Ink,
    surfaceVariant = Cloud, onSurfaceVariant = InkSoft
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF818CF8), onPrimary = Night,
    background = Night, onBackground = Color(0xFFE2E8F0),
    surface = NightSurface, onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF1F2742), onSurfaceVariant = Color(0xFF94A3B8)
)

@Composable
fun MorgenbriefingTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography,
        content = content
    )
}

@Composable
fun MorgenBriefingTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) = MorgenbriefingTheme(darkTheme = darkTheme, content = content)
