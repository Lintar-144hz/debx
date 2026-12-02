package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DebxDarkColorScheme = darkColorScheme(
    primary = DebxGold,
    onPrimary = DebxOnGold,
    primaryContainer = DebxGoldContainer,
    onPrimaryContainer = DebxGoldBright,
    secondary = Slate300,
    onSecondary = Graphite950,
    secondaryContainer = Graphite800,
    onSecondaryContainer = Slate100,
    tertiary = CyanInfo,
    onTertiary = Graphite950,
    tertiaryContainer = CyanContainer,
    onTertiaryContainer = CyanInfo,
    background = Graphite950,
    onBackground = Slate100,
    surface = Graphite900,
    onSurface = Slate100,
    surfaceVariant = Graphite850,
    onSurfaceVariant = Slate400,
    surfaceContainerLowest = ObsidianBlack,
    surfaceContainerLow = Graphite950,
    surfaceContainer = Graphite900,
    surfaceContainerHigh = Graphite850,
    surfaceContainerHighest = Graphite800,
    outline = Graphite700,
    outlineVariant = Graphite800,
    error = CrimsonDenied,
    onError = Graphite950,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonDenied
)

@Immutable
data class DebxExtendedColors(
    val terminalSurface: Color = ObsidianBlack,
    val cardBorder: Color = Graphite700,
    val statusActive: Color = EmeraldActive,
    val statusActiveContainer: Color = EmeraldContainer,
    val statusPending: Color = AmberPending,
    val statusPendingContainer: Color = AmberContainer,
    val statusDenied: Color = CrimsonDenied,
    val statusDeniedContainer: Color = CrimsonContainer,
    val statusInfo: Color = CyanInfo,
    val statusInfoContainer: Color = CyanContainer,
    val goldAccent: Color = DebxGold,
    val goldMuted: Color = DebxGoldMuted
)

val LocalDebxColors = staticCompositionLocalOf { DebxExtendedColors() }

val DebxShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun DebxTheme(
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalDebxColors provides DebxExtendedColors()) {
        MaterialTheme(
            colorScheme = DebxDarkColorScheme,
            typography = DebxTypography,
            shapes = DebxShapes,
            content = content
        )
    }
}
