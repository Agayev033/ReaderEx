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
  onPrimaryContainer = Color(0xFF0D2B25),
  secondary = Terracotta,
  onSecondary = Color.White,
  secondaryContainer = TerracottaContainer,
  onSecondaryContainer = Color(0xFF3E180A),
  tertiary = GoldAmber,
  onTertiary = Color.White,
  background = IvoryBackground,
  onBackground = InkText,
  surface = IvoryBackground,
  onSurface = InkText,
  surfaceVariant = LinenSurface,
  onSurfaceVariant = InkMuted,
  surfaceContainerLowest = LinenCard,
  surfaceContainerLow = Color(0xFFF5EFE4),
  surfaceContainer = Color(0xFFEEE6D8),
  surfaceContainerHigh = Color(0xFFE7DEC9),
  outlineVariant = HairlineLight,
)

private val DarkColors = darkColorScheme(
  primary = ForestTealDark,
  onPrimary = Color(0xFF0B2520),
  primaryContainer = ForestTealContainerDark,
  onPrimaryContainer = Color(0xFFCDEEE6),
  secondary = TerracottaDark,
  onSecondary = Color(0xFF3C190B),
  secondaryContainer = TerracottaContainerDark,
  onSecondaryContainer = Color(0xFFFADCCF),
  tertiary = GoldAmberDark,
  onTertiary = Color(0xFF382300),
  background = CharcoalBackground,
  onBackground = PaperLightText,
  surface = CharcoalBackground,
  onSurface = PaperLightText,
  surfaceVariant = CharcoalSurface,
  onSurfaceVariant = PaperMutedDark,
  surfaceContainerLowest = Color(0xFF171A18),
  surfaceContainerLow = CharcoalSurface,
  surfaceContainer = CharcoalCard,
  surfaceContainerHigh = Color(0xFF2B312E),
  outlineVariant = HairlineDark,
)

private val AppShapes = Shapes(
  small = RoundedCornerShape(12.dp),
  medium = RoundedCornerShape(18.dp),
  large = RoundedCornerShape(24.dp),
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
