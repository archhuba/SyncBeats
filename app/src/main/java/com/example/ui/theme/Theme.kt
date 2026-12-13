package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val TrailSyncDarkColorScheme = darkColorScheme(
    primary = CampfireAmber,
    onPrimary = OnCampfireAmber,
    primaryContainer = CampfireAmberContainer,
    onPrimaryContainer = Color(0xFFFFDCC4),
    secondary = SyncMint,
    onSecondary = OnSyncMint,
    secondaryContainer = SyncMintContainer,
    onSecondaryContainer = Color(0xFFB5F9E1),
    tertiary = Color(0xFF66C2FF),
    onTertiary = Color(0xFF002438),
    tertiaryContainer = Color(0xFF14354A),
    onTertiaryContainer = Color(0xFFCDEAFF),
    error = EmberCoral,
    onError = Color(0xFF3E000A),
    errorContainer = EmberCoralContainer,
    onErrorContainer = Color(0xFFFFDAD9),
    background = PineObsidian,
    onBackground = WarmCream,
    surface = PineNight,
    onSurface = WarmCream,
    surfaceVariant = SlateRidge,
    onSurfaceVariant = MistText,
    surfaceContainerLowest = Color(0xFF0A0F12),
    surfaceContainerLow = PineNight,
    surfaceContainer = SlateRidge,
    surfaceContainerHigh = SlateRidgeElevated,
    surfaceContainerHighest = Color(0xFF2B3D47),
    outline = PineBorder,
    outlineVariant = Color(0xFF223039)
)

private val TrailSyncLightColorScheme = lightColorScheme(
    primary = CampfireAmberLight,
    onPrimary = Color.White,
    primaryContainer = CampfireAmberContainerLight,
    onPrimaryContainer = Color(0xFF3F1600),
    secondary = SyncMintLight,
    onSecondary = Color.White,
    secondaryContainer = SyncMintContainerLight,
    onSecondaryContainer = Color(0xFF002116),
    tertiary = Color(0xFF0A669C),
    onTertiary = Color.White,
    error = Color(0xFFBA1A2D),
    onError = Color.White,
    background = AlpinePaper,
    onBackground = AlpineForestText,
    surface = AlpineSurface,
    onSurface = AlpineForestText,
    surfaceVariant = AlpineSurfaceVariant,
    onSurfaceVariant = AlpineSubtleText,
    surfaceContainerLow = Color(0xFFFAF8F3),
    surfaceContainer = Color(0xFFF1EEE6),
    surfaceContainerHigh = Color(0xFFE7E3D9),
    outline = AlpineBorder,
    outlineVariant = Color(0xFFE2DDD1)
)

private val TrailSyncShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun TrailSyncTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) TrailSyncDarkColorScheme else TrailSyncLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = TrailSyncTypography,
        shapes = TrailSyncShapes,
        content = content
    )
}
