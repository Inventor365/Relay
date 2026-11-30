package dev.relay.wirelessadb.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import dev.relay.wirelessadb.core.model.ThemeMode

private val PixelLightColorScheme = lightColorScheme(
    primary = PixelLightPrimary,
    onPrimary = PixelLightOnPrimary,
    primaryContainer = PixelLightPrimaryContainer,
    onPrimaryContainer = PixelLightOnPrimaryContainer,
    secondary = PixelLightSecondary,
    onSecondary = PixelLightOnSecondary,
    secondaryContainer = PixelLightSecondaryContainer,
    onSecondaryContainer = PixelLightOnSecondaryContainer,
    tertiary = PixelLightTertiary,
    onTertiary = PixelLightOnTertiary,
    tertiaryContainer = PixelLightTertiaryContainer,
    onTertiaryContainer = PixelLightOnTertiaryContainer,
    error = PixelLightError,
    onError = PixelLightOnError,
    errorContainer = PixelLightErrorContainer,
    onErrorContainer = PixelLightOnErrorContainer,
    background = PixelLightBackground,
    onBackground = PixelLightOnBackground,
    surface = PixelLightSurface,
    onSurface = PixelLightOnSurface,
    surfaceVariant = PixelLightSurfaceVariant,
    onSurfaceVariant = PixelLightOnSurfaceVariant,
    outline = PixelLightOutline,
    outlineVariant = PixelLightOutlineVariant,
    surfaceContainerLowest = PixelLightSurfaceContainerLowest,
    surfaceContainerLow = PixelLightSurfaceContainerLow,
    surfaceContainer = PixelLightSurfaceContainer,
    surfaceContainerHigh = PixelLightSurfaceContainerHigh,
    surfaceContainerHighest = PixelLightSurfaceContainerHighest,
)

private val PixelDarkColorScheme = darkColorScheme(
    primary = PixelDarkPrimary,
    onPrimary = PixelDarkOnPrimary,
    primaryContainer = PixelDarkPrimaryContainer,
    onPrimaryContainer = PixelDarkOnPrimaryContainer,
    secondary = PixelDarkSecondary,
    onSecondary = PixelDarkOnSecondary,
    secondaryContainer = PixelDarkSecondaryContainer,
    onSecondaryContainer = PixelDarkOnSecondaryContainer,
    tertiary = PixelDarkTertiary,
    onTertiary = PixelDarkOnTertiary,
    tertiaryContainer = PixelDarkTertiaryContainer,
    onTertiaryContainer = PixelDarkOnTertiaryContainer,
    error = PixelDarkError,
    onError = PixelDarkOnError,
    errorContainer = PixelDarkErrorContainer,
    onErrorContainer = PixelDarkOnErrorContainer,
    background = PixelDarkBackground,
    onBackground = PixelDarkOnBackground,
    surface = PixelDarkSurface,
    onSurface = PixelDarkOnSurface,
    surfaceVariant = PixelDarkSurfaceVariant,
    onSurfaceVariant = PixelDarkOnSurfaceVariant,
    outline = PixelDarkOutline,
    outlineVariant = PixelDarkOutlineVariant,
    surfaceContainerLowest = PixelDarkSurfaceContainerLowest,
    surfaceContainerLow = PixelDarkSurfaceContainerLow,
    surfaceContainer = PixelDarkSurfaceContainer,
    surfaceContainerHigh = PixelDarkSurfaceContainerHigh,
    surfaceContainerHighest = PixelDarkSurfaceContainerHighest,
)

object RelayThemeTokens {
    val extendedColors: RelayExtendedColors
        @Composable get() = LocalRelayExtendedColors.current
}

@Composable
fun RelayTheme(
    themeMode: ThemeMode = ThemeMode.System,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> PixelDarkColorScheme
        else -> PixelLightColorScheme
    }

    val extendedColors = if (darkTheme) DarkRelayExtendedColors else LightRelayExtendedColors

    CompositionLocalProvider(LocalRelayExtendedColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = RelayShapes,
            typography = RelayTypography,
            content = content,
        )
    }
}
