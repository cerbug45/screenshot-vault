package com.baris.screenshotvault.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Color(0xFF3B2F8F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4E0FF),
    onPrimaryContainer = Color(0xFF17105A),
    secondary = Color(0xFF7446E8),
    secondaryContainer = Color(0xFFE9DFFF),
    onSecondaryContainer = Color(0xFF24105C),
    tertiary = Color(0xFF2E6FB8),
    background = Color(0xFFF6F6F9),
    surface = Color(0xFFF6F6F9),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F0F6),
    surfaceContainer = Color(0xFFEDECF3),
    surfaceContainerHighest = Color(0xFFE3E2EC),
    surfaceContainerHigh = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFFC3BCFF),
    onPrimary = Color(0xFF241A73),
    primaryContainer = Color(0xFF3B2F8F),
    onPrimaryContainer = Color(0xFFE4E0FF),
    secondary = Color(0xFFCFBCFF),
    secondaryContainer = Color(0xFF47319A),
    onSecondaryContainer = Color(0xFFE9DFFF),
    tertiary = Color(0xFFA4C8FF),
    background = Color(0xFF141419),
    surface = Color(0xFF141419),
    surfaceContainerLowest = Color(0xFF0F0F13),
    surfaceContainerLow = Color(0xFF19191F),
    surfaceContainer = Color(0xFF1E1E25),
    surfaceContainerHighest = Color(0xFF33333E),
    surfaceContainerHigh = Color(0xFF292932),
)

private val VaultShapes = Shapes(
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun VaultTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) Dark else Light, shapes = VaultShapes, content = content)
}
