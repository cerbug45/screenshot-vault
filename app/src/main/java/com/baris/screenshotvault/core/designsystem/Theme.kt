package com.baris.screenshotvault.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Between the edge of the screen and what is on it; the same on every screen. */
val ScreenEdge = 20.dp

// Violet is the only accent; the backup card alone is warm sand in the light theme. Everything else is a neutral with a hint of it, so that the
// screenshots themselves are the most colourful thing on screen.
// The window backgrounds in values/themes.xml and values-night/themes.xml must match [background].

private val Light = lightColorScheme(
    primary = Color(0xFF6A35F0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6DEFF),
    onPrimaryContainer = Color(0xFF210A66),
    inversePrimary = Color(0xFFB9A4FF),
    secondary = Color(0xFF5F5878),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7E0FC),
    onSecondaryContainer = Color(0xFF251D5C),
    tertiary = Color(0xFF8A6440),
    background = Color(0xFFECEBF6),
    onBackground = Color(0xFF14121F),
    surface = Color(0xFFECEBF6),
    onSurface = Color(0xFF14121F),
    surfaceVariant = Color(0xFFDFDDEC),
    onSurfaceVariant = Color(0xFF3D3A50),
    surfaceTint = Color(0xFF6A35F0),
    surfaceDim = Color(0xFFDDDCE5),
    surfaceBright = Color(0xFFFBFBFD),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F5FC),
    surfaceContainer = Color(0xFFF1F0F9),
    // Dialogs and floating buttons: raised, so lighter than what they float over.
    surfaceContainerHigh = Color(0xFFFBFAFF),
    surfaceContainerHighest = Color(0xFFDFDDEC),
    outline = Color(0xFF7B7A87),
    outlineVariant = Color(0xFFD9D6E8),
    inverseSurface = Color(0xFF303037),
    inverseOnSurface = Color(0xFFF3F2F8),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9B7BFF),
    onPrimary = Color(0xFF14063D),
    primaryContainer = Color(0xFF3A2485),
    onPrimaryContainer = Color(0xFFEAE3FF),
    inversePrimary = Color(0xFF6A35F0),
    secondary = Color(0xFFC8C3E6),
    onSecondary = Color(0xFF302B52),
    secondaryContainer = Color(0xFF2E2554),
    onSecondaryContainer = Color(0xFFE6E2FB),
    tertiary = Color(0xFFA4C8FF),
    background = Color(0xFF0A0912),
    onBackground = Color(0xFFF2F0FA),
    surface = Color(0xFF0A0912),
    onSurface = Color(0xFFF2F0FA),
    surfaceVariant = Color(0xFF33333D),
    onSurfaceVariant = Color(0xFFCBC8DC),
    surfaceTint = Color(0xFF9B7BFF),
    surfaceDim = Color(0xFF0A0912),
    surfaceBright = Color(0xFF37373F),
    surfaceContainerLowest = Color(0xFF06050C),
    surfaceContainerLow = Color(0xFF191823),
    surfaceContainer = Color(0xFF1D1C29),
    surfaceContainerHigh = Color(0xFF252433),
    surfaceContainerHighest = Color(0xFF302E40),
    outline = Color(0xFF8B8A97),
    outlineVariant = Color(0xFF2B2A3A),
    inverseSurface = Color(0xFFE5E4EC),
    inverseOnSurface = Color(0xFF303037),
)

private val VaultShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** The device's own font. Headings are heavier than Material's and all text is a little tighter. */
private val VaultTypography = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        bodyLarge = bodyLarge.copy(letterSpacing = 0.sp),
        bodyMedium = bodyMedium.copy(letterSpacing = 0.sp),
        bodySmall = bodySmall.copy(letterSpacing = 0.1.sp),
        labelLarge = labelLarge.copy(letterSpacing = 0.sp),
        labelMedium = labelMedium.copy(letterSpacing = 0.1.sp),
    )
}

@Composable
fun VaultTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) Dark else Light,
        shapes = VaultShapes,
        typography = VaultTypography,
        content = {
            Box(Modifier.fillMaxSize()) {
                VaultBackdrop(dark = darkTheme)
                // Nothing under the backdrop says so by itself, and text without a colour of its own would be black.
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content)
            }
        },
    )
}
