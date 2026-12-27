package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val SunsetDarkScheme = darkColorScheme(
    primary = SunsetAmber,
    onPrimary = DuskIndigo,
    primaryContainer = SunsetCoral,
    onPrimaryContainer = MistWhite,
    secondary = OceanTeal,
    onSecondary = DuskIndigo,
    tertiary = SunsetGold,
    onTertiary = DuskIndigo,
    background = DuskIndigo,
    onBackground = MistWhite,
    surface = DuskSurface,
    onSurface = MistWhite,
    surfaceVariant = DuskSurfaceVariant,
    onSurfaceVariant = SlateMuted,
    error = BrakeCrimson,
    onError = MistWhite,
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun SunsetMotoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SunsetDarkScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
