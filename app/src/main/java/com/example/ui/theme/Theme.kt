package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class StatusColors(
    val active: Color,
    val activeContainer: Color,
    val standby: Color,
    val standbyContainer: Color,
)

val LocalStatusColors = staticCompositionLocalOf {
    StatusColors(
        active = EmeraldActive,
        activeContainer = EmeraldContainerDark,
        standby = AmberStandby,
        standbyContainer = AmberContainerDark,
    )
}

private val QinDarkColorScheme = darkColorScheme(
    primary = VermilionPrimary,
    onPrimary = Color.White,
    primaryContainer = VermilionPrimaryContainer,
    onPrimaryContainer = VermilionOnPrimaryContainer,
    secondary = WarmOffWhite,
    onSecondary = ObsidianBackground,
    secondaryContainer = SlateSurfaceVariant,
    onSecondaryContainer = WarmOffWhite,
    tertiary = AmberStandby,
    onTertiary = ObsidianBackground,
    background = ObsidianBackground,
    onBackground = WarmOffWhite,
    surface = CarbonSurface,
    onSurface = WarmOffWhite,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = MutedSteelText,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = CarbonSurface,
    surfaceContainer = CarbonSurface,
    surfaceContainerHigh = SlateSurfaceVariant,
    surfaceContainerHighest = SteelSurfaceHigh,
    outline = GunmetalOutline,
    outlineVariant = GunmetalOutlineSubtle,
)

private val QinLightColorScheme = lightColorScheme(
    primary = VermilionLightPrimary,
    onPrimary = Color.White,
    primaryContainer = VermilionLightContainer,
    onPrimaryContainer = VermilionOnLightContainer,
    secondary = CharcoalInk,
    onSecondary = Color.White,
    secondaryContainer = StoneSurfaceVariant,
    onSecondaryContainer = CharcoalInk,
    tertiary = AmberLight,
    onTertiary = Color.White,
    background = AlabasterBackground,
    onBackground = CharcoalInk,
    surface = PorcelainSurface,
    onSurface = CharcoalInk,
    surfaceVariant = StoneSurfaceVariant,
    onSurfaceVariant = SlateSecondaryInk,
    surfaceContainerLowest = PorcelainSurface,
    surfaceContainerLow = AlabasterBackground,
    surfaceContainer = PorcelainSurface,
    surfaceContainerHigh = StoneSurfaceVariant,
    surfaceContainerHighest = StoneOutline,
    outline = StoneOutline,
    outlineVariant = StoneSurfaceVariant,
)

@Composable
fun QinPowerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) QinDarkColorScheme else QinLightColorScheme
    val statusColors = if (darkTheme) {
        StatusColors(
            active = EmeraldActive,
            activeContainer = EmeraldContainerDark,
            standby = AmberStandby,
            standbyContainer = AmberContainerDark,
        )
    } else {
        StatusColors(
            active = EmeraldLight,
            activeContainer = EmeraldContainerLight,
            standby = AmberLight,
            standbyContainer = AmberContainerLight,
        )
    }

    CompositionLocalProvider(LocalStatusColors provides statusColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = QinPowerTypography,
            content = content,
        )
    }
}
