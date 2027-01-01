package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.LocalModelManager
import com.example.data.audio.TtsManager
import com.example.data.reader.BionicTextTransformer
import com.example.data.reader.EpubParser
import com.example.data.reader.Fb2Parser
import com.example.data.reader.OpdsParser
import com.example.data.reader.YomitanDictionaryParser
import com.example.data.security.ArchiveSanitizer
import com.example.data.sync.WebDavSyncClient
import com.example.ui.state.ReaderAppearance
import com.example.ui.state.ReaderAppearanceStore
import com.example.ui.theme.ReaderThemeMode
import kotlinx.coroutines.runBlocking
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
class ReaderExBugfixAndReadestTest {

  @Test
  fun webDavSyncClient_handlesIpv6LoopbackAndPreservesQueryParams() {
    assertTrue(WebDavSyncClient.validateServerUrl("http://[::1]:8080/dav").isSuccess)
    assertTrue(WebDavSyncClient.isLocalEndpoint("http://[::1]:8080/dav"))

    val built = WebDavSyncClient.buildRemoteFileUrl(
      "https://cloud.example.com/dav/?token=abc123",
      "backup.enc.json",
    ).getOrThrow()
    assertEquals("https://cloud.example.com/dav/backup.enc.json?token=abc123", built)
  }

  @Test
  fun opdsParser_preservesEntityWhitespaceAndAcceptsFb2AndCbzLinks() {
    val xml = """
      <?xml version="1.0" encoding="utf-8"?>
      <feed xmlns="http://www.w3.org/2005/Atom">
        <title>Public Books &amp; Comics</title>
        <entry>
          <id>urn:book:1</id>
          <title>War &amp; Peace</title>
          <author><name>Leo Tolstoy</name></author>
          <link rel="http://opds-spec.org/acquisition" type="application/x-fictionbook+xml" href="/books/war.fb2"/>
          <link rel="http://opds-spec.org/acquisition" type="application/vnd.comicbook+zip" href="/books/war.cbz"/>
        </entry>
      </feed>
    """.trimIndent()

    val feed = OpdsParser.parse(xml, "https://catalog.example.org/opds/root.xml")
    assertEquals("Public Books & Comics", feed.title)
    assertEquals(1, feed.entries.size)
    assertEquals("War & Peace", feed.entries[0].title)
    assertEquals(
      listOf("FB2", "CBZ"),
      feed.entries[0].acquisitionLinks.map { it.formatLabel },
    )
    assertEquals(
      "https://catalog.example.org/books/war.fb2",
      feed.entries[0].acquisitionLinks[0].href,
    )
  }

  @Test
  fun archiveSanitizer_stripsSelfClosingScriptsMetaBaseAndUnquotedDangerousSchemes() {
    val raw = """
      <head><meta http-equiv="refresh" content="0;url=https://evil.example"/><base href="https://evil.example/"/></head>
      <p><script src="x.js"/><a href=javascript:alert(1)>Click</a> <a href="vbscript:msgbox(1)">VB</a>
      <ruby>本<rt>ほん</rt></ruby></p>
    """.trimIndent()
    val clean = ArchiveSanitizer.sanitizeHtml(raw)
    assertFalse(clean.contains("<script", ignoreCase = true))
    assertFalse(clean.contains("<meta", ignoreCase = true))
    assertFalse(clean.contains("<base", ignoreCase = true))
    assertFalse(clean.contains("javascript:", ignoreCase = true))
    assertFalse(clean.contains("vbscript:", ignoreCase = true))
    assertTrue(clean.contains("<ruby>本<rt>ほん</rt></ruby>"))
  }

  @Test
  fun epubParser_preservesPlusCharactersInManifestPaths() {
    val tempEpub = File.createTempFile("plus_href_", ".epub")
    try {
      ZipOutputStream(FileOutputStream(tempEpub)).use { zos ->
        zos.putNextEntry(ZipEntry("META-INF/container.xml"))
        zos.write(
          """
            <?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
          """.trimIndent().toByteArray(Charsets.UTF_8),
        )
        zos.closeEntry()

        zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
        zos.write(
          """
            <?xml version="1.0" encoding="utf-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>Plus Sign Book</dc:title>
                <dc:creator>Test Author</dc:creator>
              </metadata>
              <manifest>
                <item id="ch1" href="chapter+1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine><itemref idref="ch1"/></spine>
            </package>
          """.trimIndent().toByteArray(Charsets.UTF_8),
        )
        zos.closeEntry()

        zos.putNextEntry(ZipEntry("OEBPS/chapter+1.xhtml"))
        zos.write(
          """<html><body><h1>Chapter One</h1><p>Content inside chapter+1 file.</p></body></html>""".toByteArray(Charsets.UTF_8),
        )
        zos.closeEntry()
      }

      val parsed = EpubParser.parse(tempEpub, fallbackTitle = "Fallback")
      assertEquals("Plus Sign Book", parsed.title)
      assertEquals(1, parsed.chapters.size)
      assertEquals("Chapter One", parsed.chapters[0].title)
      assertTrue(parsed.chapters[0].plainText.contains("chapter+1"))
    } finally {
      tempEpub.delete()
    }
  }

  @Test
  fun fb2Parser_accumulatesEntitiesInsideBookTitle() {
    val xml = """
      <?xml version="1.0" encoding="utf-8"?>
      <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
        <description><title-info><book-title>Sense &amp; Sensibility</book-title></title-info></description>
        <body><section><title><p>Opening</p></title><p>The Dashwood family settled in Sussex.</p></section></body>
      </FictionBook>
    """.trimIndent()
    val parsed = Fb2Parser.parseXml(xml, fallbackTitle = "Fallback")
    assertEquals("Sense & Sensibility", parsed.title)
  }

  @Test
  fun yomitanParser_sortsBanksNaturallyAndRejectsTraversalEntries() {
    val tempZip = File.createTempFile("yomitan_order_", ".zip")
    try {
      ZipOutputStream(FileOutputStream(tempZip)).use { zos ->
        zos.putNextEntry(ZipEntry("term_bank_10.json"))
        zos.write("""[["tenth","て","n","",1,["def10"],10,""]]""".toByteArray(Charsets.UTF_8))
        zos.closeEntry()

        zos.putNextEntry(ZipEntry("term_bank_2.json"))
        zos.write("""[["second","に","n","",1,["def2"],2,""]]""".toByteArray(Charsets.UTF_8))
        zos.closeEntry()

        zos.putNextEntry(ZipEntry("sub/../ignored_entry.json"))
        zos.write("{}".toByteArray(Charsets.UTF_8))
        zos.closeEntry()
      }

      val entries = YomitanDictionaryParser.parseZip(tempZip)
      assertEquals(listOf("second", "tenth"), entries.map { it.headword })
    } finally {
      tempZip.delete()
    }
  }

  @Test
  fun ttsManager_splitsCjkSentencesChunksLongTextAndResetsSleepTimerOnStop() {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val cjk = TtsManager.splitSentences("こんにちは世界。元気ですか！次の文？")
    assertEquals(3, cjk.size)

    val longParagraph = List(600) { "reading" }.joinToString(" ")
    val chunks = TtsManager.splitSentences(longParagraph)
    assertTrue(chunks.size >= 2)
    assertTrue(chunks.all { it.length <= 3200 })

    val manager = TtsManager(context)
    manager.setSleepTimer(15)
    assertEquals(15, manager.state.value.sleepMinutesRemaining)
    manager.stop()
    assertEquals(0, manager.state.value.sleepMinutesRemaining)
    manager.shutdown()
  }

  @Test
  fun localModelManager_rejectsInvalidSha256BeforeDownloading() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val result = LocalModelManager.downloadFromHttpsUrl(
      context = context,
      rawUrl = "https://huggingface.co/example/model.gguf",
      deviceRamMb = 8192L,
      expectedSha256 = "not-a-valid-sha256",
    )
    assertTrue(result.isFailure)
    assertTrue(result.exceptionOrNull()?.message?.contains("64 hex", ignoreCase = true) == true)
  }

  @Test
  fun bionicTextTransformer_boldsWordStemsWhilePreservingTagsEntitiesAndRuby() {
    val input = """<p>Reading &amp; <ruby>漢字<rt>かんじ</rt></ruby> <code>println</code> carefully.</p>"""
    val out = BionicTextTransformer.applyToHtml(input)
    assertTrue(out.contains("<b>Read</b>ing"))
    assertTrue(out.contains("<b>caref</b>ully"))
    assertTrue(out.contains("&amp;"))
    assertTrue(out.contains("<ruby>漢字<rt>かんじ</rt></ruby>"))
    assertTrue(out.contains("<code>println</code>"))
  }

  @Test
  fun readerAppearanceStore_persistsEinkRulerAndBionicSettings() {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val updated = ReaderAppearance(
      themeMode = ReaderThemeMode.EINK,
      readingRulerEnabled = true,
      bionicReadingEnabled = true,
    )
    ReaderAppearanceStore.saveAppearance(context, updated)
    val loaded = ReaderAppearanceStore.loadAppearance(context)
    assertEquals(ReaderThemeMode.EINK, loaded.themeMode)
    assertTrue(loaded.readingRulerEnabled)
    assertTrue(loaded.bionicReadingEnabled)

    val json = ReaderAppearanceStore.exportThemeJson(updated)
    val imported = ReaderAppearanceStore.importThemeJson(json).getOrThrow()
    assertEquals(ReaderThemeMode.EINK, imported.themeMode)
    assertTrue(imported.readingRulerEnabled)
    assertTrue(imported.bionicReadingEnabled)
  }

  @Test
  fun exportManager_rejectsOutOfRangeIterationsOnDecrypt() {
    val encrypted = com.example.data.reader.ExportManager.encryptBackup("""{"books":[]}""", "secret123")
    val lowIter = org.json.JSONObject(encrypted).apply { put("iterations", 1) }.toString()
    val highIter = org.json.JSONObject(encrypted).apply { put("iterations", 9_999_999) }.toString()
    assertTrue(runCatching { com.example.data.reader.ExportManager.decryptBackup(lowIter, "secret123") }.isFailure)
    assertTrue(runCatching { com.example.data.reader.ExportManager.decryptBackup(highIter, "secret123") }.isFailure)
  }

  @Test
  fun exportManager_rejectsInvalidSaltAndIvOnDecrypt() {
    val encrypted = com.example.data.reader.ExportManager.encryptBackup("""{"books":[]}""", "secret123")
    val shortSalt = org.json.JSONObject(encrypted).apply {
      put("salt", android.util.Base64.encodeToString(ByteArray(4), android.util.Base64.NO_WRAP))
    }.toString()
    val shortIv = org.json.JSONObject(encrypted).apply {
      put("iv", android.util.Base64.encodeToString(ByteArray(4), android.util.Base64.NO_WRAP))
    }.toString()
    assertTrue(runCatching { com.example.data.reader.ExportManager.decryptBackup(shortSalt, "secret123") }.isFailure)
    assertTrue(runCatching { com.example.data.reader.ExportManager.decryptBackup(shortIv, "secret123") }.isFailure)
  }
}
