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

private val LightColors = lightColorScheme(
  primary = ForestTeal,
  onPrimary = Color.White,
  primaryContainer = ForestTealContainer,
  onPrimaryContainer = Color(0xFF0E2C26),
  secondary = Terracotta,
  onSecondary = Color.White,
  secondaryContainer = TerracottaContainer,
  onSecondaryContainer = Color(0xFF3E190B),
  background = IvoryBackground,
  onBackground = InkText,
  surface = IvoryBackground,
  onSurface = InkText,
  surfaceVariant = LinenSurface,
  onSurfaceVariant = InkMuted,
  surfaceContainerLow = LinenSurface,
  surfaceContainer = Color(0xFFEDE6D9),
  surfaceContainerHigh = Color(0xFFE7DFD0),
  outlineVariant = HairlineLight,
)

private val DarkColors = darkColorScheme(
  primary = ForestTealDark,
  onPrimary = Color(0xFF0C2621),
  primaryContainer = ForestTealContainerDark,
  onPrimaryContainer = Color(0xFFCDEBE4),
  secondary = TerracottaDark,
  onSecondary = Color(0xFF3D1A0C),
  secondaryContainer = TerracottaContainerDark,
  onSecondaryContainer = Color(0xFFFADCCF),
  background = CharcoalBackground,
  onBackground = PaperLightText,
  surface = CharcoalBackground,
  onSurface = PaperLightText,
  surfaceVariant = CharcoalSurface,
  onSurfaceVariant = PaperMutedDark,
  surfaceContainerLow = CharcoalSurface,
  surfaceContainer = CharcoalCard,
  surfaceContainerHigh = Color(0xFF2B302D),
  outlineVariant = HairlineDark,
)

private val AppShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
)

@Composable
fun OpenReaderTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = if (darkTheme) DarkColors else LightColors,
    typography = AppTypography,
    shapes = AppShapes,
    content = content,
  )
}
