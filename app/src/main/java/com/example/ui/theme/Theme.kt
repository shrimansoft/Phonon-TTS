package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
  primary = StudioVermilion,
  onPrimary = Color.White,
  primaryContainer = StudioVermilionContainer,
  onPrimaryContainer = StudioOnVermilionContainer,
  secondary = OscilloscopeTeal,
  onSecondary = Color.White,
  secondaryContainer = OscilloscopeTealContainer,
  onSecondaryContainer = OscilloscopeOnTealContainer,
  tertiary = StudioAmber,
  onTertiary = Color.White,
  tertiaryContainer = StudioAmberContainer,
  onTertiaryContainer = StudioOnAmberContainer,
  background = CeramicBackground,
  onBackground = CeramicInk,
  surface = CeramicSurface,
  onSurface = CeramicInk,
  surfaceVariant = CeramicSurfaceVariant,
  onSurfaceVariant = CeramicInkMuted,
  surfaceContainerLowest = Color.White,
  surfaceContainerLow = CeramicSurfaceContainerLow,
  surfaceContainer = CeramicSurface,
  surfaceContainerHigh = CeramicSurfaceContainerHigh,
  surfaceContainerHighest = CeramicSurfaceVariant,
  outline = CeramicOutline,
  outlineVariant = CeramicOutlineVariant,
  error = SignalErrorLight,
)

private val DarkColorScheme = darkColorScheme(
  primary = ObsidianCoral,
  onPrimary = ObsidianOnCoral,
  primaryContainer = ObsidianCoralContainer,
  onPrimaryContainer = ObsidianOnCoralContainer,
  secondary = ObsidianMint,
  onSecondary = ObsidianOnMint,
  secondaryContainer = ObsidianMintContainer,
  onSecondaryContainer = ObsidianOnMintContainer,
  tertiary = ObsidianAmber,
  onTertiary = ObsidianOnCoral,
  tertiaryContainer = ObsidianAmberContainer,
  onTertiaryContainer = ObsidianOnAmberContainer,
  background = ObsidianBackground,
  onBackground = ObsidianInk,
  surface = ObsidianSurface,
  onSurface = ObsidianInk,
  surfaceVariant = ObsidianSurfaceVariant,
  onSurfaceVariant = ObsidianInkMuted,
  surfaceContainerLowest = ObsidianBackground,
  surfaceContainerLow = ObsidianSurfaceContainerLow,
  surfaceContainer = ObsidianSurface,
  surfaceContainerHigh = ObsidianSurfaceContainerHigh,
  surfaceContainerHighest = ObsidianSurfaceVariant,
  outline = ObsidianOutline,
  outlineVariant = ObsidianOutlineVariant,
  error = SignalErrorDark,
)

val StudioShapes = Shapes(
  extraSmall = RoundedCornerShape(6.dp),
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PhononTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    shapes = StudioShapes,
    content = content,
  )
}
