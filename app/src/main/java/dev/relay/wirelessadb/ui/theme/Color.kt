package dev.relay.wirelessadb.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Google Pixel / Android 16 Material You Blue-Slate Fallback Palette (Light)
val PixelLightPrimary = Color(0xFF0B57D0)
val PixelLightOnPrimary = Color(0xFFFFFFFF)
val PixelLightPrimaryContainer = Color(0xFFD3E3FD)
val PixelLightOnPrimaryContainer = Color(0xFF041E49)

val PixelLightSecondary = Color(0xFF4F6076)
val PixelLightOnSecondary = Color(0xFFFFFFFF)
val PixelLightSecondaryContainer = Color(0xFFD3E4FF)
val PixelLightOnSecondaryContainer = Color(0xFF0B1D30)

val PixelLightTertiary = Color(0xFF146C2E)
val PixelLightOnTertiary = Color(0xFFFFFFFF)
val PixelLightTertiaryContainer = Color(0xFFC4EED0)
val PixelLightOnTertiaryContainer = Color(0xFF072711)

val PixelLightError = Color(0xFFB3261E)
val PixelLightOnError = Color(0xFFFFFFFF)
val PixelLightErrorContainer = Color(0xFFF9DEDC)
val PixelLightOnErrorContainer = Color(0xFF410E0B)

val PixelLightBackground = Color(0xFFF8F9FC)
val PixelLightOnBackground = Color(0xFF1A1C1E)
val PixelLightSurface = Color(0xFFF8F9FC)
val PixelLightOnSurface = Color(0xFF1A1C1E)
val PixelLightSurfaceVariant = Color(0xFFE0E2EC)
val PixelLightOnSurfaceVariant = Color(0xFF44474F)
val PixelLightOutline = Color(0xFF74777F)
val PixelLightOutlineVariant = Color(0xFFC4C6D0)

val PixelLightSurfaceContainerLowest = Color(0xFFFFFFFF)
val PixelLightSurfaceContainerLow = Color(0xFFF2F4FA)
val PixelLightSurfaceContainer = Color(0xFFECEFF7)
val PixelLightSurfaceContainerHigh = Color(0xFFE6EAF3)
val PixelLightSurfaceContainerHighest = Color(0xFFE0E4EE)

// Google Pixel / Android 16 Material You Blue-Slate Fallback Palette (Dark)
val PixelDarkPrimary = Color(0xFFA8C7FA)
val PixelDarkOnPrimary = Color(0xFF062E6F)
val PixelDarkPrimaryContainer = Color(0xFF0842A0)
val PixelDarkOnPrimaryContainer = Color(0xFFD3E3FD)

val PixelDarkSecondary = Color(0xFFB7C8E2)
val PixelDarkOnSecondary = Color(0xFF213246)
val PixelDarkSecondaryContainer = Color(0xFF38485E)
val PixelDarkOnSecondaryContainer = Color(0xFFD3E4FF)

val PixelDarkTertiary = Color(0xFF6DD58C)
val PixelDarkOnTertiary = Color(0xFF0A3818)
val PixelDarkTertiaryContainer = Color(0xFF0F5223)
val PixelDarkOnTertiaryContainer = Color(0xFFC4EED0)

val PixelDarkError = Color(0xFFF2B8B5)
val PixelDarkOnError = Color(0xFF601410)
val PixelDarkErrorContainer = Color(0xFF8C1D18)
val PixelDarkOnErrorContainer = Color(0xFFF9DEDC)

val PixelDarkBackground = Color(0xFF111318)
val PixelDarkOnBackground = Color(0xFFE2E2E9)
val PixelDarkSurface = Color(0xFF111318)
val PixelDarkOnSurface = Color(0xFFE2E2E9)
val PixelDarkSurfaceVariant = Color(0xFF44474F)
val PixelDarkOnSurfaceVariant = Color(0xFFC4C6D0)
val PixelDarkOutline = Color(0xFF8E9099)
val PixelDarkOutlineVariant = Color(0xFF44474F)

val PixelDarkSurfaceContainerLowest = Color(0xFF0C0E13)
val PixelDarkSurfaceContainerLow = Color(0xFF191C22)
val PixelDarkSurfaceContainer = Color(0xFF1D2026)
val PixelDarkSurfaceContainerHigh = Color(0xFF282A31)
val PixelDarkSurfaceContainerHighest = Color(0xFF33353C)

/**
 * Extended semantic & terminal syntax-highlighting color tokens that pair seamlessly
 * with both dynamic Material You themes and the Pixel fallback palette.
 */
@Immutable
data class RelayExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val terminalSurface: Color,
    val terminalOnSurface: Color,
    val terminalBorder: Color,
    val syntaxCommand: Color,
    val syntaxSubcommand: Color,
    val syntaxEndpoint: Color,
    val syntaxFlag: Color,
    val syntaxComment: Color,
    val syntaxPlaceholder: Color,
    val syntaxOperator: Color,
)

val LightRelayExtendedColors = RelayExtendedColors(
    success = Color(0xFF146C2E),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFC4EED0),
    onSuccessContainer = Color(0xFF072711),
    warning = Color(0xFF9A5B00),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFFE5B8),
    onWarningContainer = Color(0xFF331D00),
    terminalSurface = Color(0xFF151922),
    terminalOnSurface = Color(0xFFE6ECF8),
    terminalBorder = Color(0xFF283142),
    syntaxCommand = Color(0xFF8AB4F8),
    syntaxSubcommand = Color(0xFFC58AF9),
    syntaxEndpoint = Color(0xFF81C995),
    syntaxFlag = Color(0xFFFDD663),
    syntaxComment = Color(0xFF8B96AA),
    syntaxPlaceholder = Color(0xFFF28B82),
    syntaxOperator = Color(0xFF78D9EC),
)

val DarkRelayExtendedColors = RelayExtendedColors(
    success = Color(0xFF6DD58C),
    onSuccess = Color(0xFF0A3818),
    successContainer = Color(0xFF0F5223),
    onSuccessContainer = Color(0xFFC4EED0),
    warning = Color(0xFFFFB951),
    onWarning = Color(0xFF452B00),
    warningContainer = Color(0xFF633F00),
    onWarningContainer = Color(0xFFFFDDB3),
    terminalSurface = Color(0xFF0E1117),
    terminalOnSurface = Color(0xFFE6EDF3),
    terminalBorder = Color(0xFF252B36),
    syntaxCommand = Color(0xFF8AB4F8),
    syntaxSubcommand = Color(0xFFD7AEFB),
    syntaxEndpoint = Color(0xFF81C995),
    syntaxFlag = Color(0xFFFDD663),
    syntaxComment = Color(0xFF7D8590),
    syntaxPlaceholder = Color(0xFFF28B82),
    syntaxOperator = Color(0xFF78D9EC),
)

val LocalRelayExtendedColors = staticCompositionLocalOf { LightRelayExtendedColors }
