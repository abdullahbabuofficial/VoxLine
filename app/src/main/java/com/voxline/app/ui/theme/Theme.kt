package com.voxline.app.ui.theme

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

@Immutable
data class TacticalPalette(
  val canvas: Color = ObsidianCanvas,
  val surface: Color = GraphiteSurface,
  val surfaceElevated: Color = GraphiteElevated,
  val surfaceRecessed: Color = GraphiteRecessed,
  val hairline: Color = MetallicHairline,
  val hairlineStrong: Color = MetallicHairlineStrong,
  val textPrimary: Color = OffWhitePrimary,
  val textSecondary: Color = SteelSecondary,
  val textDim: Color = SteelDim,
  val txOrange: Color = SignalOrange,
  val txOrangeGlow: Color = SignalOrangeGlow,
  val txOrangePressed: Color = SignalOrangePressed,
  val rxAmber: Color = SignalAmber,
  val rxAmberGlow: Color = SignalAmberGlow,
  val standbyGreen: Color = StandbyGreen,
  val standbyGreenGlow: Color = StandbyGreenGlow,
  val alertRed: Color = AlertRed,
  val alertRedGlow: Color = AlertRedGlow,
)

val LocalTacticalPalette = staticCompositionLocalOf { TacticalPalette() }

private val TacticalDarkColorScheme = darkColorScheme(
  primary = SignalOrange,
  onPrimary = OffWhitePrimary,
  primaryContainer = SignalOrangeGlow,
  onPrimaryContainer = OffWhitePrimary,
  secondary = SignalAmber,
  onSecondary = ObsidianCanvas,
  secondaryContainer = SignalAmberGlow,
  onSecondaryContainer = SignalAmber,
  tertiary = StandbyGreen,
  onTertiary = ObsidianCanvas,
  background = ObsidianCanvas,
  onBackground = OffWhitePrimary,
  surface = GraphiteSurface,
  onSurface = OffWhitePrimary,
  surfaceVariant = GraphiteElevated,
  onSurfaceVariant = SteelSecondary,
  outline = MetallicHairlineStrong,
  outlineVariant = MetallicHairline,
  error = AlertRed,
  onError = OffWhitePrimary,
)

private val TacticalShapes = Shapes(
  extraSmall = RoundedCornerShape(6.dp),
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(14.dp),
  large = RoundedCornerShape(20.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun VoxLineTheme(
  content: @Composable () -> Unit,
) {
  CompositionLocalProvider(LocalTacticalPalette provides TacticalPalette()) {
    MaterialTheme(
      colorScheme = TacticalDarkColorScheme,
      typography = VoxLineTypography,
      shapes = TacticalShapes,
      content = content,
    )
  }
}

object VoxLineTokens {
  val palette: TacticalPalette
    @Composable get() = LocalTacticalPalette.current
}
