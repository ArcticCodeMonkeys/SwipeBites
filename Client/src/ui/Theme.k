package com.example.cs346_project.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = CitrusCoralLight,
    onPrimary = Color.White,
    primaryContainer = CitrusCoralContainerLight,
    onPrimaryContainer = OnCitrusCoralContainerLight,
    secondary = BasilGreenLight,
    onSecondary = Color.White,
    secondaryContainer = BasilGreenContainerLight,
    onSecondaryContainer = OnBasilGreenContainerLight,
    tertiary = AmberGoldLight,
    background = WarmAlabaster,
    onBackground = EspressoCharcoal,
    surface = CrispWhite,
    onSurface = EspressoCharcoal,
    surfaceVariant = WarmTaupeSurface,
    onSurfaceVariant = WarmStoneText,
    outline = WarmStoneBorder,
    error = SoftCrimsonLight,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = CitrusCoralDark,
    onPrimary = Color(0xFF2B0800),
    primaryContainer = CitrusCoralContainerDark,
    onPrimaryContainer = OnCitrusCoralContainerDark,
    secondary = BasilGreenDark,
    onSecondary = Color(0xFF042112),
    secondaryContainer = BasilGreenContainerDark,
    onSecondaryContainer = OnBasilGreenContainerDark,
    tertiary = AmberGoldLight,
    background = CharcoalBackgroundDark,
    onBackground = WarmCreamTextDark,
    surface = CharcoalCardDark,
    onSurface = WarmCreamTextDark,
    surfaceVariant = CharcoalVariantDark,
    onSurfaceVariant = MutedStoneDark,
    outline = BorderDark,
    error = Color(0xFFF87171),
    onError = Color(0xFF2E0505)
)

@Composable
fun Cs346_projectTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}