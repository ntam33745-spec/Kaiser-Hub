package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DshDarkColorScheme = darkColorScheme(
    primary = WhaleBlue,
    onPrimary = OnWhaleBlue,
    primaryContainer = WhaleBlueContainer,
    onPrimaryContainer = OnWhaleBlueContainer,
    secondary = BioCyan,
    onSecondary = OnBioCyan,
    secondaryContainer = BioCyanContainer,
    onSecondaryContainer = OnBioCyanContainer,
    tertiary = ReasoningViolet,
    onTertiary = OnReasoningViolet,
    tertiaryContainer = ReasoningVioletContainer,
    onTertiaryContainer = OnReasoningVioletContainer,
    background = AbyssalBg,
    onBackground = SlateText,
    surface = AbyssalSurface,
    onSurface = SlateText,
    surfaceVariant = AbyssalSurfaceHigh,
    onSurfaceVariant = SlateTextMuted,
    surfaceContainerLowest = AbyssalBg,
    surfaceContainerLow = AbyssalSurface,
    surfaceContainer = AbyssalSurfaceHigh,
    surfaceContainerHigh = AbyssalSurfaceHighest,
    surfaceContainerHighest = Color(0xFF2B1C4A),
    outline = AbyssalOutline,
    outlineVariant = AbyssalOutlineVariant,
    error = SignalCoral,
    onError = Color(0xFF2A0410),
    errorContainer = SignalCoralContainer,
    onErrorContainer = Color(0xFFFFD6DE),
)

private val DshLightColorScheme = lightColorScheme(
    primary = ArcticPrimary,
    onPrimary = Color.White,
    primaryContainer = ArcticPrimaryContainer,
    onPrimaryContainer = Color(0xFF2A054D),
    secondary = ArcticSecondary,
    onSecondary = Color.White,
    secondaryContainer = ArcticSecondaryContainer,
    onSecondaryContainer = Color(0xFF2E0752),
    tertiary = ArcticTertiary,
    onTertiary = Color.White,
    tertiaryContainer = ArcticTertiaryContainer,
    onTertiaryContainer = Color(0xFF362100),
    background = ArcticBg,
    onBackground = ArcticText,
    surface = ArcticSurface,
    onSurface = ArcticText,
    surfaceVariant = ArcticSurfaceHigh,
    onSurfaceVariant = ArcticTextMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = ArcticSurface,
    surfaceContainer = ArcticSurfaceHigh,
    surfaceContainerHigh = ArcticSurfaceHighest,
    surfaceContainerHighest = Color(0xFFCEBFEC),
    outline = ArcticOutline,
    outlineVariant = ArcticOutlineVariant,
    error = Color(0xFFBE123C),
    onError = Color.White,
    errorContainer = Color(0xFFFFE4EA),
    onErrorContainer = Color(0xFF420515),
)

val DshShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

enum class ThemeMode { DARK, LIGHT, SYSTEM }

@Composable
fun AmenTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    MaterialTheme(
        colorScheme = if (darkTheme) DshDarkColorScheme else DshLightColorScheme,
        typography = Typography,
        shapes = DshShapes,
        content = content,
    )
}
