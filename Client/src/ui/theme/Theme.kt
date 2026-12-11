// AI-generated sections: written with Claude Code (Anthropic) and reviewed by Savit and Carter:
// applying the theme to the whole app and the appearance setting. The rest was written by the
// team. See the GenAI section of the README.

package com.example.cs346_project.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Every Material colour is set, so no component falls back to Material's default purples.

private val LightColorScheme = lightColorScheme(
    primary = Orange,
    // Ink, not cream: cream on this orange is about 1.9:1 and hard to read
    onPrimary = Ink,
    primaryContainer = OrangeContainerLight,
    onPrimaryContainer = OnOrangeContainerLight,
    inversePrimary = Orange,
    secondary = BasilGreenLight,
    onSecondary = CreamLight,
    secondaryContainer = BasilGreenContainerDark,
    onSecondaryContainer = OnBasilGreenContainerDark,
    tertiary = AmberGold,
    onTertiary = Ink,
    tertiaryContainer = AmberContainerLight,
    onTertiaryContainer = OnAmberContainerLight,
    background = Cream,
    onBackground = Ink,
    surface = CreamLight,
    onSurface = Ink,
    surfaceVariant = CreamDark,
    onSurfaceVariant = StoneOnCream,
    surfaceTint = Orange,
    inverseSurface = Ink,
    inverseOnSurface = Cream,
    error = CrimsonLight,
    onError = CreamLight,
    errorContainer = CrimsonContainerLight,
    onErrorContainer = OnCrimsonContainerLight,
    outline = CreamDarker,
    outlineVariant = CreamDark,
    scrim = InkDarker,
    surfaceBright = CreamLight,
    surfaceDim = CreamDarker,
    surfaceContainerLowest = CreamLight,
    surfaceContainerLow = CreamLight,
    surfaceContainer = Cream,
    surfaceContainerHigh = CreamDark,
    surfaceContainerHighest = CreamDark
)

private val DarkColorScheme = darkColorScheme(
    primary = Orange,
    onPrimary = Ink,
    primaryContainer = OrangeContainerDark,
    onPrimaryContainer = OnOrangeContainerDark,
    inversePrimary = Orange,
    secondary = BasilGreenDark,
    onSecondary = InkDarker,
    secondaryContainer = BasilGreenContainerDark,
    onSecondaryContainer = OnBasilGreenContainerDark,
    tertiary = AmberGold,
    onTertiary = Ink,
    tertiaryContainer = AmberContainerDark,
    onTertiaryContainer = OnAmberContainerDark,
    background = InkDark,
    onBackground = Cream,
    surface = Ink,
    onSurface = Cream,
    surfaceVariant = InkLight,
    onSurfaceVariant = StoneOnInk,
    surfaceTint = Orange,
    inverseSurface = Cream,
    inverseOnSurface = Ink,
    error = CrimsonDark,
    onError = InkDarker,
    errorContainer = CrimsonContainerDark,
    onErrorContainer = OnCrimsonContainerDark,
    outline = InkLightest,
    outlineVariant = InkLighter,
    scrim = InkDarker,
    surfaceBright = InkLighter,
    surfaceDim = InkDarker,
    surfaceContainerLowest = InkDarker,
    surfaceContainerLow = InkDark,
    surfaceContainer = Ink,
    surfaceContainerHigh = InkLight,
    surfaceContainerHighest = InkLighter
)

/** Colours Material's scheme has no slot for. */
@Immutable
data class SwipeBitesExtraColors(
    /** Text and chips drawn over a restaurant photo. */
    val onPhoto: Color,
    val onPhotoMuted: Color,
    /** The dark gradient and chip backgrounds that keep text over a photo readable. */
    val photoScrim: Color,
    /** Shown behind a photo until it loads, or when none does. */
    val photoPlaceholder: Color,
    /** Chip background for a warning (closed, closing soon) over a photo. */
    val photoWarning: Color,
    /** The match screen's background, a muted sage, and what goes on it. */
    val match: Color,
    val onMatch: Color,
    /** A deep orange for secondary actions, such as the profile screen's buttons. */
    val accentDeep: Color,
    val onAccentDeep: Color
)

// Over a photo, colours stay the same in both themes, because the photo does.
private val ExtraColors = SwipeBitesExtraColors(
    onPhoto = CreamLight,
    onPhotoMuted = CreamDarker,
    photoScrim = InkDarker,
    photoPlaceholder = PhotoPlaceholderBrown,
    photoWarning = DeepAmber,
    match = SageGreen,
    onMatch = CreamLight,
    accentDeep = OrangeDeep,
    onAccentDeep = CreamLight
)

private val LocalExtraColors = staticCompositionLocalOf { ExtraColors }
private val LocalIsDarkTheme = staticCompositionLocalOf { false }

/** The app's colours beyond [MaterialTheme.colorScheme]. */
object SwipeBitesColors {
    val extra: SwipeBitesExtraColors
        @Composable @ReadOnlyComposable
        get() = LocalExtraColors.current

    /** Whether the dark theme is showing, for artwork that has a light and a dark version. */
    val isDark: Boolean
        @Composable @ReadOnlyComposable
        get() = LocalIsDarkTheme.current
}

/** The appearance chosen in Settings. [System] follows the OS's light or dark setting. */
enum class ThemeMode(val label: String) {
    System("Match system"),
    Light("Light"),
    Dark("Dark");

    companion object {
        /** The saved mode, or [Light] if nothing (or something unrecognised) was saved. */
        fun fromName(name: String?): ThemeMode = entries.firstOrNull { it.name == name } ?: Light
    }
}

/** The app's Material 3 theme, light or dark according to [themeMode]. */
@Composable
fun SwipeBitesTheme(
    themeMode: ThemeMode = ThemeMode.Light,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    CompositionLocalProvider(
        LocalExtraColors provides ExtraColors,
        LocalIsDarkTheme provides darkTheme
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
