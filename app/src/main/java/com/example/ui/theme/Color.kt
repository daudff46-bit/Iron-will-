package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Core Apple-Inspired Modern Color Palette
val AppleOffWhite = Color(0xFFF5F5F7)
val AppleDarkSurface = Color(0xFF1D1D1F)
val AppleMutedGray = Color(0xFFAAAAAA)
val AppleBlue = Color(0xFF007AFF)
val AppleWhite = Color(0xFFFFFFFF)

// Light Mode Supporting Surfaces & Hierarchy
val AppleLightSurfaceVariant = Color(0xFFEBEBF0)
val AppleLightSecondaryText = Color(0xFF6E6E73)
val AppleLightBlueContainer = Color(0xFFE5F1FF)

// Dark Mode Supporting Surfaces & Hierarchy
val AppleDarkCard = Color(0xFF2C2C2E)
val AppleDarkCardElevated = Color(0xFF3A3A3C)
val AppleDarkSecondaryText = Color(0xFFAEAEB2)
val AppleDarkBlueContainer = Color(0xFF0E2A4D)
val AppleBlueBright = Color(0xFF4DA3FF)

// Semantic Status Accents (Apple HIG harmonious)
val AppleGreen = Color(0xFF34C759)
val AppleGreenTextLight = Color(0xFF1D7A36)
val AppleGreenContainerLight = Color(0xFFEAF9EE)
val AppleGreenContainerDark = Color(0xFF14331D)

val AppleRed = Color(0xFFFF3B30)
val AppleRedTextLight = Color(0xFFC9251D)
val AppleRedBright = Color(0xFFFF6961)
val AppleRedContainerLight = Color(0xFFFFECEB)
val AppleRedContainerDark = Color(0xFF3D1719)

val AppleOrange = Color(0xFFFF9500)
val AppleOrangeTextLight = Color(0xFFB36200)
val AppleOrangeBright = Color(0xFFFFB340)
val AppleOrangeContainerLight = Color(0xFFFFF4E5)
val AppleOrangeContainerDark = Color(0xFF3B260C)

// Subtle Apple-style Gradients
val AppleBlueGradient =
  Brush.linearGradient(colors = listOf(AppleBlue, Color(0xFF3395FF)))

val AppleBlueSubtleTintGradient =
  Brush.horizontalGradient(colors = listOf(AppleBlue.copy(alpha = 0.85f), Color(0xFF5AC8FA)))
