package com.example.ui.state

import android.content.Context
import com.example.ui.theme.ReaderThemeMode
import org.json.JSONObject

/**
 * Persists ReaderAppearance and optional custom hex theme colors in local SharedPreferences
 * and supports validated JSON theme import/export.
 */
object ReaderAppearanceStore {
  private const val PREFS_NAME = "open_reader_appearance_prefs"
  private const val KEY_THEME_MODE = "theme_mode"
  private const val KEY_FONT_SIZE = "font_size_sp"
  private const val KEY_LINE_HEIGHT = "line_height"
  private const val KEY_HORIZONTAL_PADDING = "horizontal_padding_px"
  private const val KEY_FONT_FAMILY = "font_family_css"
  private const val KEY_PAGINATED = "paginated_mode"
  private const val KEY_CUSTOM_ENABLED = "custom_colors_enabled"
  private const val KEY_CUSTOM_BG = "custom_bg_hex"
  private const val KEY_CUSTOM_FG = "custom_fg_hex"
  private const val KEY_CUSTOM_ACCENT = "custom_accent_hex"
  private const val KEY_WRITING_MODE = "writing_mode"
  private const val KEY_READING_RULER = "reading_ruler_enabled"
  private const val KEY_BIONIC_READING = "bionic_reading_enabled"
  private const val KEY_APP_DARK_OVERRIDE = "app_dark_override" // -1=system, 0=light, 1=dark

  private val HEX_COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")

  fun isValidHexColor(hex: String): Boolean = HEX_COLOR_REGEX.matches(hex.trim())

  fun sanitizeWritingMode(raw: String?): String = when (raw?.trim()?.uppercase()) {
    "RTL" -> "RTL"
    "VERTICAL" -> "VERTICAL"
    else -> "LTR"
  }

  fun loadAppearance(context: Context): ReaderAppearance {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val themeName = prefs.getString(KEY_THEME_MODE, ReaderThemeMode.LIGHT.name)
    val mode = runCatching { ReaderThemeMode.valueOf(themeName ?: ReaderThemeMode.LIGHT.name) }
      .getOrDefault(ReaderThemeMode.LIGHT)
    val bg = prefs.getString(KEY_CUSTOM_BG, "#FBF7EF")?.takeIf(::isValidHexColor) ?: "#FBF7EF"
    val fg = prefs.getString(KEY_CUSTOM_FG, "#1E1C18")?.takeIf(::isValidHexColor) ?: "#1E1C18"
    val accent = prefs.getString(KEY_CUSTOM_ACCENT, "#1E4D45")?.takeIf(::isValidHexColor) ?: "#1E4D45"
    val fontFamily = prefs.getString(KEY_FONT_FAMILY, "Georgia, serif") ?: "Georgia, serif"

    return ReaderAppearance(
      themeMode = mode,
      fontSizeSp = prefs.getInt(KEY_FONT_SIZE, 18).coerceIn(13, 28),
      lineHeight = prefs.getFloat(KEY_LINE_HEIGHT, 1.65f).coerceIn(1.25f, 2.2f),
      horizontalPaddingPx = prefs.getInt(KEY_HORIZONTAL_PADDING, 24).coerceIn(12, 56),
      fontFamilyCss = sanitizeFontFamily(fontFamily),
      paginatedMode = prefs.getBoolean(KEY_PAGINATED, false),
      useCustomColors = prefs.getBoolean(KEY_CUSTOM_ENABLED, false),
      customBgHex = bg,
      customFgHex = fg,
      customAccentHex = accent,
      writingMode = sanitizeWritingMode(prefs.getString(KEY_WRITING_MODE, "LTR")),
      readingRulerEnabled = prefs.getBoolean(KEY_READING_RULER, false),
      bionicReadingEnabled = prefs.getBoolean(KEY_BIONIC_READING, false),
    )
  }

  fun saveAppearance(context: Context, appearance: ReaderAppearance) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit()
      .putString(KEY_THEME_MODE, appearance.themeMode.name)
      .putInt(KEY_FONT_SIZE, appearance.fontSizeSp.coerceIn(13, 28))
      .putFloat(KEY_LINE_HEIGHT, appearance.lineHeight.coerceIn(1.25f, 2.2f))
      .putInt(KEY_HORIZONTAL_PADDING, appearance.horizontalPaddingPx.coerceIn(12, 56))
      .putString(KEY_FONT_FAMILY, sanitizeFontFamily(appearance.fontFamilyCss))
      .putBoolean(KEY_PAGINATED, appearance.paginatedMode)
      .putBoolean(KEY_CUSTOM_ENABLED, appearance.useCustomColors)
      .putString(KEY_CUSTOM_BG, appearance.customBgHex.takeIf(::isValidHexColor) ?: "#FBF7EF")
      .putString(KEY_CUSTOM_FG, appearance.customFgHex.takeIf(::isValidHexColor) ?: "#1E1C18")
      .putString(KEY_CUSTOM_ACCENT, appearance.customAccentHex.takeIf(::isValidHexColor) ?: "#1E4D45")
      .putString(KEY_WRITING_MODE, sanitizeWritingMode(appearance.writingMode))
      .putBoolean(KEY_READING_RULER, appearance.readingRulerEnabled)
      .putBoolean(KEY_BIONIC_READING, appearance.bionicReadingEnabled)
      .apply()
  }

  fun loadDarkAppThemeOverride(context: Context): Boolean? {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return when (prefs.getInt(KEY_APP_DARK_OVERRIDE, -1)) {
      0 -> false
      1 -> true
      else -> null
    }
  }

  fun saveDarkAppThemeOverride(context: Context, value: Boolean?) {
    val encoded = when (value) {
      false -> 0
      true -> 1
      null -> -1
    }
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putInt(KEY_APP_DARK_OVERRIDE, encoded)
      .apply()
  }

  fun exportThemeJson(appearance: ReaderAppearance): String = JSONObject().apply {
    put("format", "open_reader_theme_v1")
    put("themeMode", appearance.themeMode.name)
    put("fontSizeSp", appearance.fontSizeSp)
    put("lineHeight", appearance.lineHeight.toDouble())
    put("horizontalPaddingPx", appearance.horizontalPaddingPx)
    put("fontFamilyCss", sanitizeFontFamily(appearance.fontFamilyCss))
    put("paginatedMode", appearance.paginatedMode)
    put("useCustomColors", appearance.useCustomColors)
    put("customBgHex", appearance.customBgHex)
    put("customFgHex", appearance.customFgHex)
    put("customAccentHex", appearance.customAccentHex)
    put("writingMode", sanitizeWritingMode(appearance.writingMode))
    put("readingRulerEnabled", appearance.readingRulerEnabled)
    put("bionicReadingEnabled", appearance.bionicReadingEnabled)
  }.toString(2)

  fun importThemeJson(jsonText: String): Result<ReaderAppearance> = runCatching {
    val obj = JSONObject(jsonText)
    require(obj.optString("format") == "open_reader_theme_v1") {
      "Unsupported theme file format."
    }
    val modeName = obj.optString("themeMode", ReaderThemeMode.LIGHT.name)
    val mode = runCatching { ReaderThemeMode.valueOf(modeName) }.getOrDefault(ReaderThemeMode.LIGHT)
    val bg = obj.optString("customBgHex", "#FBF7EF").trim()
    val fg = obj.optString("customFgHex", "#1E1C18").trim()
    val accent = obj.optString("customAccentHex", "#1E4D45").trim()
    require(isValidHexColor(bg) && isValidHexColor(fg) && isValidHexColor(accent)) {
      "Theme colors must be valid #RRGGBB hex codes."
    }
    ReaderAppearance(
      themeMode = mode,
      fontSizeSp = obj.optInt("fontSizeSp", 18).coerceIn(13, 28),
      lineHeight = obj.optDouble("lineHeight", 1.65).toFloat().coerceIn(1.25f, 2.2f),
      horizontalPaddingPx = obj.optInt("horizontalPaddingPx", 24).coerceIn(12, 56),
      fontFamilyCss = sanitizeFontFamily(obj.optString("fontFamilyCss", "Georgia, serif")),
      paginatedMode = obj.optBoolean("paginatedMode", false),
      useCustomColors = obj.optBoolean("useCustomColors", false),
      customBgHex = bg.uppercase(),
      customFgHex = fg.uppercase(),
      customAccentHex = accent.uppercase(),
      writingMode = sanitizeWritingMode(obj.optString("writingMode", "LTR")),
      readingRulerEnabled = obj.optBoolean("readingRulerEnabled", false),
      bionicReadingEnabled = obj.optBoolean("bionicReadingEnabled", false),
    )
  }

  private fun sanitizeFontFamily(raw: String): String = when (raw.trim()) {
    "Georgia, serif", "sans-serif", "monospace" -> raw.trim()
    else -> "Georgia, serif"
  }
}
