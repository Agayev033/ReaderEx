package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.ChapterTranslationEntity
import com.example.data.reader.EpubParser
import com.example.data.reader.TranslatedEpubExporter
import com.example.ui.state.ReaderAppearance
import com.example.ui.state.ReaderAppearanceStore
import com.example.ui.theme.ReaderThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenReaderEpubAndThemeTest {

  @Test
  fun translatedEpub_hasUncompressedMimetypeFirst_andRoundTripsViaEpubParser() {
    val chapters = listOf(
      ChapterTranslationEntity(
        bookId = "book-1",
        spineIndex = 1,
        sourceLang = "en",
        targetLang = "az",
        providerId = "local",
        translatedTitle = "Fəsil 2: Təbiət",
        translatedText = "İkinci fəsil mətni.\n\nTəmiz və aydın cümlələr.",
      ),
      ChapterTranslationEntity(
        bookId = "book-1",
        spineIndex = 0,
        sourceLang = "en",
        targetLang = "az",
        providerId = "local",
        translatedTitle = "Fəsil 1: Başlanğıc",
        translatedText = "Salam dünya <script>alert(1)</script> & dostlar.\n\nİkinci abzas.",
      ),
    )

    val bytes = TranslatedEpubExporter.exportToBytes(
      bookTitle = "Meditations",
      author = "Marcus Aurelius",
      targetLang = "az",
      translatedChapters = chapters,
    )

    // Verify EPUB OCF 3.x spec: mimetype is first entry and stored uncompressed.
    ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
      val first = zis.nextEntry
      assertEquals("mimetype", first?.name)
      assertEquals(ZipEntry.STORED, first?.method)
      val mimeBytes = zis.readBytes()
      assertEquals("application/epub+zip", String(mimeBytes, Charsets.US_ASCII))
    }

    // Verify round-trip parsing & chapter ordering & XHTML escaping.
    val tmpFile = File.createTempFile("translated_test", ".epub")
    try {
      tmpFile.writeBytes(bytes)
      val parsed = EpubParser.parse(tmpFile, "Fallback")
      assertEquals("Meditations (AZ)", parsed.title)
      assertEquals("Marcus Aurelius", parsed.author)
      assertEquals(2, parsed.chapters.size)
      assertEquals("Fəsil 1: Başlanğıc", parsed.chapters[0].title)
      assertEquals("Fəsil 2: Təbiət", parsed.chapters[1].title)
      assertFalse(parsed.chapters[0].sanitizedHtml.contains("<script>"))
      assertTrue(parsed.chapters[0].plainText.contains("Salam dünya"))
      assertTrue(parsed.chapters[0].plainText.contains("dostlar"))
    } finally {
      tmpFile.delete()
    }
  }

  @Test(expected = IllegalArgumentException::class)
  fun translatedEpub_rejectsEmptyChapterList() {
    TranslatedEpubExporter.exportToBytes(
      bookTitle = "Empty",
      author = "Unknown",
      targetLang = "es",
      translatedChapters = emptyList(),
    )
  }

  @Test
  fun readerAppearanceStore_persistsCustomColorsAndDarkOverride() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val custom = ReaderAppearance(
      themeMode = ReaderThemeMode.SEPIA,
      fontSizeSp = 22,
      lineHeight = 1.8f,
      horizontalPaddingPx = 32,
      fontFamilyCss = "sans-serif",
      paginatedMode = true,
      useCustomColors = true,
      customBgHex = "#102030",
      customFgHex = "#F5F2EA",
      customAccentHex = "#D97706",
    )

    ReaderAppearanceStore.saveAppearance(context, custom)
    val loaded = ReaderAppearanceStore.loadAppearance(context)
    assertEquals(ReaderThemeMode.SEPIA, loaded.themeMode)
    assertEquals(22, loaded.fontSizeSp)
    assertEquals(1.8f, loaded.lineHeight, 0.01f)
    assertEquals(32, loaded.horizontalPaddingPx)
    assertEquals("sans-serif", loaded.fontFamilyCss)
    assertTrue(loaded.paginatedMode)
    assertTrue(loaded.useCustomColors)
    assertEquals("#102030", loaded.effectiveBgHex)
    assertEquals("#F5F2EA", loaded.effectiveFgHex)
    assertEquals("#D97706", loaded.effectiveAccentHex)

    ReaderAppearanceStore.saveDarkAppThemeOverride(context, true)
    assertEquals(true, ReaderAppearanceStore.loadDarkAppThemeOverride(context))
    ReaderAppearanceStore.saveDarkAppThemeOverride(context, false)
    assertEquals(false, ReaderAppearanceStore.loadDarkAppThemeOverride(context))
    ReaderAppearanceStore.saveDarkAppThemeOverride(context, null)
    assertNull(ReaderAppearanceStore.loadDarkAppThemeOverride(context))
  }

  @Test
  fun readerAppearanceStore_jsonRoundTrip_andValidation() {
    val original = ReaderAppearance(
      themeMode = ReaderThemeMode.DARK,
      fontSizeSp = 20,
      lineHeight = 1.5f,
      horizontalPaddingPx = 28,
      fontFamilyCss = "monospace",
      paginatedMode = true,
      useCustomColors = true,
      customBgHex = "#0f172a",
      customFgHex = "#e2e8f0",
      customAccentHex = "#38bdf8",
    )

    val json = ReaderAppearanceStore.exportThemeJson(original)
    val imported = ReaderAppearanceStore.importThemeJson(json).getOrThrow()
    assertEquals(ReaderThemeMode.DARK, imported.themeMode)
    assertEquals(20, imported.fontSizeSp)
    assertEquals("monospace", imported.fontFamilyCss)
    assertTrue(imported.paginatedMode)
    assertTrue(imported.useCustomColors)
    assertEquals("#0F172A", imported.customBgHex)
    assertEquals("#E2E8F0", imported.customFgHex)
    assertEquals("#38BDF8", imported.customAccentHex)

    val badFormat = ReaderAppearanceStore.importThemeJson("""{"format":"wrong_v0"}""")
    assertTrue(badFormat.isFailure)

    val badHex = ReaderAppearanceStore.importThemeJson(
      """
      {
        "format": "open_reader_theme_v1",
        "customBgHex": "red",
        "customFgHex": "#FFFFFF",
        "customAccentHex": "#123456"
      }
      """.trimIndent()
    )
    assertTrue(badHex.isFailure)
  }
}
