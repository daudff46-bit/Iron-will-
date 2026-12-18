package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class IronWillExtendedColors(
  val isDark: Boolean,
  val mutedPlaceholder: Color,
  val subtleDivider: Color,
  val secondaryText: Color,
  val positiveAccent: Color,
  val positiveText: Color,
  val positiveContainer: Color,
  val negativeAccent: Color,
  val negativeText: Color,
  val negativeContainer: Color,
  val streakAccent: Color,
  val streakText: Color,
  val streakContainer: Color,
  val accentSoftContainer: Color,
  val accentText: Color,
)

private val LightExtendedColors =
  IronWillExtendedColors(
    isDark = false,
    mutedPlaceholder = AppleMutedGray,
    subtleDivider = AppleMutedGray.copy(alpha = 0.28f),
    secondaryText = AppleLightSecondaryText,
    positiveAccent = AppleGreen,
    positiveText = AppleGreenTextLight,
    positiveContainer = AppleGreenContainerLight,
    negativeAccent = AppleRed,
    negativeText = AppleRedTextLight,
    negativeContainer = AppleRedContainerLight,
    streakAccent = AppleOrange,
    streakText = AppleOrangeTextLight,
    streakContainer = AppleOrangeContainerLight,
    accentSoftContainer = AppleLightBlueContainer,
    accentText = AppleBlue,
  )

private val DarkExtendedColors =
  IronWillExtendedColors(
    isDark = true,
    mutedPlaceholder = AppleMutedGray,
    subtleDivider = AppleMutedGray.copy(alpha = 0.22f),
    secondaryText = AppleDarkSecondaryText,
    positiveAccent = AppleGreen,
    positiveText = AppleGreen,
    positiveContainer = AppleGreenContainerDark,
    negativeAccent = AppleRed,
    negativeText = AppleRedBright,
    negativeContainer = AppleRedContainerDark,
    streakAccent = AppleOrange,
    streakText = AppleOrangeBright,
    streakContainer = AppleOrangeContainerDark,
    accentSoftContainer = AppleDarkBlueContainer,
    accentText = AppleBlueBright,
  )

val LocalIronWillColors = staticCompositionLocalOf { LightExtendedColors }

val MaterialTheme.appleColors: IronWillExtendedColors
  @Composable
  @ReadOnlyComposable
  get() = LocalIronWillColors.current

private val IronWillLightColorScheme =
  lightColorScheme(
    primary = AppleBlue,
    onPrimary = AppleWhite,
    primaryContainer = AppleLightBlueContainer,
    onPrimaryContainer = AppleBlue,
    secondary = AppleBlue,
    onSecondary = AppleWhite,
    secondaryContainer = AppleLightSurfaceVariant,
    onSecondaryContainer = AppleDarkSurface,
    tertiary = AppleGreen,
    onTertiary = AppleWhite,
    tertiaryContainer = AppleGreenContainerLight,
    onTertiaryContainer = AppleGreenTextLight,
    background = AppleOffWhite,
    onBackground = AppleDarkSurface,
    surface = AppleWhite,
    onSurface = AppleDarkSurface,
    surfaceVariant = AppleLightSurfaceVariant,
    onSurfaceVariant = AppleLightSecondaryText,
    surfaceContainerLowest = AppleWhite,
    surfaceContainerLow = AppleOffWhite,
    surfaceContainer = AppleWhite,
    surfaceContainerHigh = AppleLightSurfaceVariant,
    surfaceContainerHighest = AppleLightSurfaceVariant,
    outline = AppleMutedGray.copy(alpha = 0.42f),
    outlineVariant = AppleMutedGray.copy(alpha = 0.25f),
    error = AppleRed,
    onError = AppleWhite,
    errorContainer = AppleRedContainerLight,
    onErrorContainer = AppleRedTextLight,
  )

private val IronWillDarkColorScheme =
  darkColorScheme(
    primary = AppleBlue,
    onPrimary = AppleWhite,
    primaryContainer = AppleDarkBlueContainer,
    onPrimaryContainer = AppleWhite,
    secondary = AppleBlue,
    onSecondary = AppleWhite,
    secondaryContainer = AppleDarkCardElevated,
    onSecondaryContainer = AppleWhite,
    tertiary = AppleGreen,
    onTertiary = AppleDarkSurface,
    tertiaryContainer = AppleGreenContainerDark,
    onTertiaryContainer = AppleGreen,
    background = AppleDarkSurface,
    onBackground = AppleOffWhite,
    surface = AppleDarkCard,
    onSurface = AppleWhite,
    surfaceVariant = AppleDarkCardElevated,
    onSurfaceVariant = AppleDarkSecondaryText,
    surfaceContainerLowest = AppleDarkSurface,
    surfaceContainerLow = AppleDarkCard,
    surfaceContainer = AppleDarkCard,
    surfaceContainerHigh = AppleDarkCardElevated,
    surfaceContainerHighest = AppleDarkCardElevated,
    outline = AppleMutedGray.copy(alpha = 0.32f),
    outlineVariant = AppleMutedGray.copy(alpha = 0.20f),
    error = AppleRed,
    onError = AppleWhite,
    errorContainer = AppleRedContainerDark,
    onErrorContainer = AppleRedBright,
  )

private val IronWillShapes =
  Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
  )

val PillShape = RoundedCornerShape(999.dp)

@Composable
fun IronWillTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) IronWillDarkColorScheme else IronWillLightColorScheme
  val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

  CompositionLocalProvider(LocalIronWillColors provides extendedColors) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = IronWillTypography,
      shapes = IronWillShapes,
      content = content,
    )
  }
}
