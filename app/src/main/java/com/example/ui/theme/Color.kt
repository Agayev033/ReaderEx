package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Warm Editorial Sanctuary Palette
val ForestTeal = Color(0xFF1E4D45)
val ForestTealDark = Color(0xFF66B8A8)
val ForestTealContainer = Color(0xFFD6EAE4)
val ForestTealContainerDark = Color(0xFF183832)

val Terracotta = Color(0xFFB85D3B)
val TerracottaDark = Color(0xFFE5A07D)
val TerracottaContainer = Color(0xFFF7E1D7)
val TerracottaContainerDark = Color(0xFF4B281B)

val IvoryBackground = Color(0xFFFBF8F3)
val LinenSurface = Color(0xFFF2ECE1)
val LinenCard = Color(0xFFFFFFFF)
val InkText = Color(0xFF1D1C18)
val InkMuted = Color(0xFF5E5A50)
val HairlineLight = Color(0xFFE2DACB)

val CharcoalBackground = Color(0xFF141615)
val CharcoalSurface = Color(0xFF1D201E)
val CharcoalCard = Color(0xFF232724)
val PaperLightText = Color(0xFFECE7DC)
val PaperMutedDark = Color(0xFFABA497)
val HairlineDark = Color(0xFF333835)

// Reader Themes
enum class ReaderThemeMode(
  val label: String,
  val bgHex: String,
  val fgHex: String,
  val bgColor: Color,
  val fgColor: Color,
  val accentHex: String,
) {
  LIGHT("Paper", "#FBF8F3", "#1D1C18", Color(0xFFFBF8F3), Color(0xFF1D1C18), "#1E4D45"),
  SEPIA("Sepia", "#F3E8D2", "#3A2E20", Color(0xFFF3E8D2), Color(0xFF3A2E20), "#8B5A2B"),
  DARK("Night", "#181B19", "#E6E0D3", Color(0xFF181B19), Color(0xFFE6E0D3), "#77C4B4"),
  AMOLED("AMOLED", "#000000", "#DCD7CA", Color(0xFF000000), Color(0xFFDCD7CA), "#77C4B4"),
}
