package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.audio.TtsManager
import com.example.data.reader.CbzParser
import com.example.data.reader.Fb2Parser
import com.example.data.reader.YomitanDictionaryParser
import com.example.data.security.ArchiveSanitizer
import com.example.ui.state.ReaderAppearance
import com.example.ui.state.ReaderAppearanceStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenReaderFormatsAndCjkTest {

  @Test
  fun fb2Parser_extractsMetadataSectionsAndEscapesHtml() {
    val xml = """
      <?xml version="1.0" encoding="utf-8"?>
      <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
        <description>
          <title-info>
            <author><first-name>Ada</first-name><last-name>Lovelace</last-name></author>
            <book-title>Notes on Engines</book-title>
          </title-info>
        </description>
        <body>
          <section>
            <title><p>Chapter One</p></title>
            <p>The analytical engine weaves algebraic patterns.</p>
            <p>Unsafe &lt;script&gt;alert(1)&lt;/script&gt; text stays escaped.</p>
          </section>
          <section>
            <title><p>Chapter Two</p></title>
            <p>Second chapter content with clear prose.</p>
          </section>
        </body>
      </FictionBook>
    """.trimIndent()

    val parsed = Fb2Parser.parseXml(xml, fallbackTitle = "Fallback")
    assertEquals("Notes on Engines", parsed.title)
    assertEquals("Ada Lovelace", parsed.author)
    assertEquals(2, parsed.chapters.size)
    assertEquals("Chapter One", parsed.chapters[0].title)
    assertFalse(parsed.chapters[0].sanitizedHtml.contains("<script>"))
    assertTrue(parsed.chapters[0].sanitizedHtml.contains("&lt;script&gt;"))
    assertTrue(parsed.chapters.sumOf { it.wordCount } >= 15)
  }

  @Test
  fun cbzParser_filtersNonImagesAndSortsNaturally() {
    val tempZip = File.createTempFile("test_comic_", ".cbz")
    try {
      ZipOutputStream(FileOutputStream(tempZip)).use { zos ->
        listOf(
          "page10.jpg",
          "page2.jpg",
          "page1.png",
          "__MACOSX/._page1.png",
          ".hidden.jpg",
          "notes.txt",
        ).forEach { name ->
          zos.putNextEntry(ZipEntry(name))
          zos.write(byteArrayOf(1, 2, 3))
          zos.closeEntry()
        }
      }
      val pages = CbzParser.listPageEntries(tempZip)
      assertEquals(listOf("page1.png", "page2.jpg", "page10.jpg"), pages)
    } finally {
      tempZip.delete()
    }
  }

  @Test
  fun yomitanParser_parsesIndexAndStructuredGlossary() {
    val tempZip = File.createTempFile("test_yomitan_", ".zip")
    try {
      ZipOutputStream(FileOutputStream(tempZip)).use { zos ->
        zos.putNextEntry(ZipEntry("index.json"))
        zos.write("""{"title":"Mini JMDict","format":3}""".toByteArray(Charsets.UTF_8))
        zos.closeEntry()

        zos.putNextEntry(ZipEntry("term_bank_1.json"))
        val bank = """
          [
            ["本", "ほん", "n", "", 10, ["book", "volume"], 1, ""],
            ["読む", "よむ", "v5m", "", 9, [{"type":"structured-content","content":["to read",{"tag":"span","content":"aloud"}]}], 2, ""]
          ]
        """.trimIndent()
        zos.write(bank.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
      }

      val entries = YomitanDictionaryParser.parseZip(tempZip)
      assertEquals(2, entries.size)
      assertEquals("Mini JMDict", entries[0].sourceName)
      assertEquals("本", entries[0].headword)
      assertEquals("ほん", entries[0].phonetic)
      assertEquals("book; volume", entries[0].definition)
      assertEquals("読む", entries[1].headword)
      assertTrue(entries[1].definition.contains("to read"))
      assertTrue(entries[1].definition.contains("aloud"))
    } finally {
      tempZip.delete()
    }
  }

  @Test
  fun archiveSanitizer_preservesRubyTagsWhileStrippingScripts() {
    val raw = """<p onclick="evil()">Read <ruby>漢字<rt>かんじ</rt></ruby><script>alert(1)</script></p>"""
    val clean = ArchiveSanitizer.sanitizeHtml(raw)
    assertTrue(clean.contains("<ruby>"))
    assertTrue(clean.contains("<rt>"))
    assertTrue(clean.contains("かんじ"))
    assertFalse(clean.contains("<script"))
    assertFalse(clean.contains("onclick"))
  }

  @Test
  fun readerAppearanceStore_persistsAndRoundTripsWritingMode() {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val vertical = ReaderAppearance(writingMode = "VERTICAL")
    ReaderAppearanceStore.saveAppearance(context, vertical)
    assertEquals("VERTICAL", ReaderAppearanceStore.loadAppearance(context).writingMode)

    val json = ReaderAppearanceStore.exportThemeJson(ReaderAppearance(writingMode = "RTL"))
    val imported = ReaderAppearanceStore.importThemeJson(json).getOrThrow()
    assertEquals("RTL", imported.writingMode)

    assertEquals("LTR", ReaderAppearanceStore.sanitizeWritingMode("INVALID"))
  }

  @Test
  fun ttsManager_buildBilingualSegmentsAlternatesLanguages() {
    val segs = TtsManager.buildBilingualSegments(
      originalText = "First sentence.\n\nSecond paragraph.",
      translatedText = "Birinci cümlə.\n\nİkinci abzas.",
      origLangTag = "en",
      transLangTag = "az",
    )
    assertEquals(4, segs.size)
    assertEquals("First sentence.", segs[0].text)
    assertEquals("en", segs[0].languageTag)
    assertEquals("Birinci cümlə.", segs[1].text)
    assertEquals("az", segs[1].languageTag)
    assertEquals("Second paragraph.", segs[2].text)
    assertEquals("İkinci abzas.", segs[3].text)
  }
}
