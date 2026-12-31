package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Warm Editorial Sanctuary Palette — Crafted for Eye Comfort
val ForestTeal = Color(0xFF1B4D43)
val ForestTealDark = Color(0xFF6FC2B0)
val ForestTealContainer = Color(0xFFD6ECE6)
val ForestTealContainerDark = Color(0xFF173A33)

val Terracotta = Color(0xFFB85A35)
val TerracottaDark = Color(0xFFE7A281)
val TerracottaContainer = Color(0xFFF8E1D5)
val TerracottaContainerDark = Color(0xFF4C2719)

val GoldAmber = Color(0xFFC88A32)
val GoldAmberDark = Color(0xFFE6B668)

val IvoryBackground = Color(0xFFFAF6EE)
val LinenSurface = Color(0xFFF3ECE0)
val LinenCard = Color(0xFFFFFDF9)
val InkText = Color(0xFF1C1B17)
val InkMuted = Color(0xFF5D594F)
val HairlineLight = Color(0xFFE3DAC9)

val CharcoalBackground = Color(0xFF121514)
val CharcoalSurface = Color(0xFF1A1E1C)
val CharcoalCard = Color(0xFF222724)
val PaperLightText = Color(0xFFEDE8DD)
val PaperMutedDark = Color(0xFFA9A295)
val HairlineDark = Color(0xFF313734)

// Reader Themes
enum class ReaderThemeMode(
  val label: String,
  val bgHex: String,
  val fgHex: String,
  val bgColor: Color,
  val fgColor: Color,
  val accentHex: String,
) {
  LIGHT("Paper", "#FAF6EE", "#1C1B17", Color(0xFFFAF6EE), Color(0xFF1C1B17), "#1B4D43"),
  SEPIA("Sepia", "#F3E8D2", "#3A2E20", Color(0xFFF3E8D2), Color(0xFF3A2E20), "#8B5A2B"),
  DARK("Night", "#171A18", "#E6E0D3", Color(0xFF171A18), Color(0xFFE6E0D3), "#6FC2B0"),
  AMOLED("AMOLED", "#000000", "#DCD7CA", Color(0xFF000000), Color(0xFFDCD7CA), "#6FC2B0"),
  EINK("E-Ink", "#FFFFFF", "#000000", Color(0xFFFFFFFF), Color(0xFF000000), "#000000"),
}
