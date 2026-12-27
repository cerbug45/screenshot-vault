package com.baris.screenshotvault.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Between the edge of the screen and what is on it; the same on every screen. */
val ScreenEdge = 20.dp

// The indigo of the app's icon is the only accent. Everything else is a neutral with a hint of it, so that the
// screenshots themselves are the most colourful thing on screen.
// The window backgrounds in values/themes.xml and values-night/themes.xml must match [background].

private val Light = lightColorScheme(
    primary = Color(0xFF3B2F8F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E2FB),
    onPrimaryContainer = Color(0xFF1D1458),
    inversePrimary = Color(0xFFC3BCFF),
    secondary = Color(0xFF5B5680),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6E2FB),
    onSecondaryContainer = Color(0xFF251D5C),
    tertiary = Color(0xFF2E6FB8),
    background = Color(0xFFFBFBFD),
    onBackground = Color(0xFF1B1B21),
    surface = Color(0xFFFBFBFD),
    onSurface = Color(0xFF1B1B21),
    surfaceVariant = Color(0xFFE6E5EE),
    onSurfaceVariant = Color(0xFF5B5A67),
    surfaceTint = Color(0xFF3B2F8F),
    surfaceDim = Color(0xFFDDDCE5),
    surfaceBright = Color(0xFFFBFBFD),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF3F2F8),
    surfaceContainer = Color(0xFFEFEEF5),
    // Dialogs and floating buttons: raised, so lighter than what they float over.
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE6E5EE),
    outline = Color(0xFF7B7A87),
    outlineVariant = Color(0xFFDEDDE7),
    inverseSurface = Color(0xFF303037),
    inverseOnSurface = Color(0xFFF3F2F8),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFC3BCFF),
    onPrimary = Color(0xFF241A73),
    primaryContainer = Color(0xFF352B78),
    onPrimaryContainer = Color(0xFFE6E2FB),
    inversePrimary = Color(0xFF3B2F8F),
    secondary = Color(0xFFC8C3E6),
    onSecondary = Color(0xFF302B52),
    secondaryContainer = Color(0xFF352F62),
    onSecondaryContainer = Color(0xFFE6E2FB),
    tertiary = Color(0xFFA4C8FF),
    background = Color(0xFF111116),
    onBackground = Color(0xFFE5E4EC),
    surface = Color(0xFF111116),
    onSurface = Color(0xFFE5E4EC),
    surfaceVariant = Color(0xFF33333D),
    onSurfaceVariant = Color(0xFFACABB9),
    surfaceTint = Color(0xFFC3BCFF),
    surfaceDim = Color(0xFF111116),
    surfaceBright = Color(0xFF37373F),
    surfaceContainerLowest = Color(0xFF0C0C10),
    surfaceContainerLow = Color(0xFF1A1A21),
    surfaceContainer = Color(0xFF1F1F27),
    surfaceContainerHigh = Color(0xFF282831),
    surfaceContainerHighest = Color(0xFF33333D),
    outline = Color(0xFF8B8A97),
    outlineVariant = Color(0xFF34343E),
    inverseSurface = Color(0xFFE5E4EC),
    inverseOnSurface = Color(0xFF303037),
)

private val VaultShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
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
        content = content,
    )
}
