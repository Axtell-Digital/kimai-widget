package dev.axtell.kimaiwidget.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF006C50),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB7F5DD),
    onPrimaryContainer = Color(0xFF002117),
    secondary = Color(0xFF121614),
    background = Color.White,
    surface = Color.White,
    surfaceVariant = Color(0xFFF0F4F2),
    error = Color(0xFFB3261E),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF00D19D),
    onPrimary = Color(0xFF00281D),
    primaryContainer = Color(0xFF005139),
    onPrimaryContainer = Color(0xFFB7F5DD),
    secondary = Color(0xFFEDF1EF),
    background = Color(0xFF121614),
    surface = Color(0xFF121614),
    surfaceVariant = Color(0xFF262B29),
    error = Color(0xFFF2B8B5),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
