package io.github.thepoo7an.cellguard.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DarkAmberRadarColorScheme = darkColorScheme(
  primary = TacticalAmber,
  onPrimary = OnTacticalAmber,
  primaryContainer = TacticalAmberContainer,
  onPrimaryContainer = TacticalAmberBright,
  secondary = SignalEmerald,
  onSecondary = OnSignalEmerald,
  secondaryContainer = SignalEmeraldContainer,
  onSecondaryContainer = SignalEmeraldBright,
  tertiary = InfoSky,
  onTertiary = RadarBackground,
  tertiaryContainer = InfoSkyContainer,
  onTertiaryContainer = TextPrimary,
  background = RadarBackground,
  onBackground = TextPrimary,
  surface = RadarSurface,
  onSurface = TextPrimary,
  surfaceVariant = RadarSurfaceElevated,
  onSurfaceVariant = TextSecondary,
  surfaceContainerLowest = RadarBackground,
  surfaceContainerLow = RadarSurface,
  surfaceContainer = RadarSurfaceElevated,
  surfaceContainerHigh = RadarSurfaceHigh,
  outline = RadarOutline,
  outlineVariant = RadarOutlineSubtle,
  error = FaultCrimson,
  onError = OnFaultCrimson,
  errorContainer = FaultCrimsonContainer,
  onErrorContainer = OnFaultCrimson,
)

private val CellGuardShapes = Shapes(
  extraSmall = RoundedCornerShape(6.dp),
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(14.dp),
  large = RoundedCornerShape(18.dp),
  extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun CellGuardTheme(
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = DarkAmberRadarColorScheme,
    typography = CellGuardTypography,
    shapes = CellGuardShapes,
    content = content,
  )
}
