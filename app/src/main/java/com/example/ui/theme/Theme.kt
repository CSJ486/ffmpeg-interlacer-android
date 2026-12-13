package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

enum class ThemePreference(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light")
}

private val BroadcastDarkColorScheme = darkColorScheme(
    primary = BroadcastAmber,
    onPrimary = OnBroadcastAmber,
    primaryContainer = BroadcastAmberContainer,
    onPrimaryContainer = OnBroadcastAmberContainer,
    secondary = FieldCyan,
    onSecondary = OnFieldCyan,
    secondaryContainer = FieldCyanContainer,
    onSecondaryContainer = OnFieldCyanContainer,
    tertiary = SignalEmerald,
    onTertiary = OnSignalEmerald,
    tertiaryContainer = SignalEmeraldContainer,
    onTertiaryContainer = OnSignalEmeraldContainer,
    error = SignalRed,
    onError = OnSignalRed,
    errorContainer = SignalRedContainer,
    onErrorContainer = OnSignalRedContainer,
    background = ObsidianBg,
    onBackground = TextPrimaryDark,
    surface = SlateSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = SlateSurfaceContainer,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = SlateSurfaceLow,
    surfaceContainer = SlateSurfaceContainer,
    surfaceContainerHigh = SlateSurfaceHigh,
    surfaceContainerHighest = SlateSurfaceHighest,
    outline = SlateOutline,
    outlineVariant = SlateOutlineVariant
)

private val BroadcastLightColorScheme = lightColorScheme(
    primary = BroadcastAmberLight,
    onPrimary = OnBroadcastAmberLight,
    primaryContainer = BroadcastAmberContainerLight,
    onPrimaryContainer = OnBroadcastAmberContainerLight,
    secondary = FieldCyanLight,
    onSecondary = OnFieldCyanLight,
    secondaryContainer = FieldCyanContainerLight,
    onSecondaryContainer = OnFieldCyanContainerLight,
    tertiary = SignalEmeraldLight,
    onTertiary = OnSignalEmeraldLight,
    tertiaryContainer = SignalEmeraldContainerLight,
    onTertiaryContainer = OnSignalEmeraldContainerLight,
    error = SignalRedLight,
    onError = OnSignalRedLight,
    errorContainer = SignalRedContainerLight,
    onErrorContainer = OnSignalRedContainerLight,
    background = StudioBgLight,
    onBackground = TextPrimaryLight,
    surface = StudioSurfaceLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = StudioSurfaceContainerLight,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = StudioSurfaceLight,
    surfaceContainerLow = StudioSurfaceLowLight,
    surfaceContainer = StudioSurfaceContainerLight,
    surfaceContainerHigh = StudioSurfaceHighLight,
    surfaceContainerHighest = StudioSurfaceHighestLight,
    outline = StudioOutlineLight,
    outlineVariant = StudioOutlineVariantLight
)

val BroadcastShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun FFmpegInterlaceTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit
) {
    val isDark = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
    }
    val colorScheme = if (isDark) BroadcastDarkColorScheme else BroadcastLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = BroadcastShapes,
        content = content
    )
}
