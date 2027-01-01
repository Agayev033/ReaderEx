package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AndroidDeviceTier
import com.example.data.ai.NativeLlamaBridge
import com.example.data.ai.RecommendedGgufCatalog
import com.example.data.audio.LocalSpeechAndTtsClients
import com.example.data.audio.LocalVoiceCatalog
import com.example.data.audio.NativeSherpaBridge
import com.example.data.audio.VoiceModelKind
import com.example.data.db.AppDatabase
import com.example.data.db.NotebookEntity
import android.content.Intent
import com.example.data.reader.DjvuParser
import com.example.data.reader.DocumentImporter
import com.example.data.reader.DocxParser
import com.example.data.reader.ImportResult
import com.example.data.reader.MobiParser
import com.example.data.reader.NativeDjvuBridge
import com.example.data.reader.OdtParser
import com.example.data.reader.OpdsParser
import com.example.data.reader.QuoteCardGenerator
import com.example.data.reader.RtfParser
import com.example.data.reader.WebLookupClient
import com.example.data.rust.RustCoreBridge
import com.example.data.repository.AnkiDeckCatalog
import com.example.data.repository.AnkiDeckDownloader
import com.example.data.repository.AnkiDeckFormat
import com.example.data.repository.AnkiDeckParser
import com.example.data.repository.DefaultDictionaryCatalog
import com.example.data.repository.DefaultDictionaryDownloader
import com.example.data.repository.DictionaryDeckParser
import com.example.data.repository.DictionaryFormat
import com.example.data.sync.KoReaderSyncClient
import com.example.data.sync.S3SyncClient
import com.example.ui.components.DownloadableAnkiDecksSection
import com.example.ui.components.DownloadableDictionariesSection
import com.example.ui.components.InkPoint
import com.example.ui.components.InkSerializer
import com.example.ui.components.InkStroke
import com.example.ui.state.AppLanguageCatalog
import com.example.ui.state.AppLanguageStore
import com.example.ui.state.ReaderAppearance
import com.example.ui.theme.ReaderThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReaderExAllFeaturesTest {

  @get:Rule
  val composeRule = createComposeRule()

  @Test
  fun mobiParser_parsesUncompressedPalmDocHtmlChapters() {
    val htmlText = "<html><body><h1>Chapter One</h1><p>Merhaba dunya from MOBI.</p></body></html>"
    val textBytes = htmlText.toByteArray(Charsets.UTF_8)

    val rec0 = ByteBuffer.allocate(132).order(ByteOrder.BIG_ENDIAN).apply {
      putShort(1) // uncompressed PalmDOC
      putShort(0)
      putInt(textBytes.size)
      putShort(1) // 1 text record
      putShort(4096)
      putInt(0)
      put("MOBI".toByteArray(Charsets.US_ASCII))
      putInt(116)
      putInt(65001) // UTF-8
    }.array()

    val headerSize = 78 + 2 * 8
    val rec0Offset = headerSize
    val rec1Offset = rec0Offset + rec0.size

    val out = ByteArrayOutputStream()
    val hdr = ByteArray(78)
    "Sample Mobi Book".toByteArray(Charsets.US_ASCII).copyInto(hdr, 0)
    ByteBuffer.wrap(hdr).order(ByteOrder.BIG_ENDIAN).putShort(76, 2)
    out.write(hdr)

    val dir = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN).apply {
      putInt(rec0Offset); putInt(0)
      putInt(rec1Offset); putInt(0)
    }.array()
    out.write(dir)
    out.write(rec0)
    out.write(textBytes)

    val parsed = MobiParser.parseBytes(out.toByteArray(), fallbackTitle = "Fallback Mobi")
    assertEquals("Sample Mobi Book", parsed.title)
    assertTrue(parsed.chapters.isNotEmpty())
    assertTrue(parsed.chapters.first().plainText.contains("Merhaba dunya"))
  }

  @Test
  fun mobiParser_decodesPalmdocLz77OverlappingCopiesAndUtf16Le() {
    val html = "<html><body><p>ABABAB</p></body></html>"
    val utf16 = html.toByteArray(Charsets.UTF_16LE)
    val marker = "ABABAB".toByteArray(Charsets.UTF_16LE)
    val splitAt = (0..utf16.size - marker.size).first { utf16.copyOfRange(it, it + marker.size).contentEquals(marker) }
    val literalPrefix = utf16.copyOfRange(0, splitAt + 4) // "<html><body><p>AB" (2 UTF-16 chars "AB")
    val literalSuffix = utf16.copyOfRange(splitAt + marker.size, utf16.size)

    fun literalRuns(data: ByteArray): ByteArray = ByteArrayOutputStream().apply {
      var pos = 0
      while (pos < data.size) {
        val n = minOf(8, data.size - pos)
        write(n)
        write(data, pos, n)
        pos += n
      }
    }.toByteArray()

    // distance = 4 bytes (2 UTF-16 chars), length = 8 bytes -> "AB" x 3, overlapping copy.
    val pair = (4 shl 3) or (8 - 3)
    val compressed = literalRuns(literalPrefix) +
      byteArrayOf(0x80.toByte(), pair.toByte()) +
      literalRuns(literalSuffix)

    val rec0 = ByteBuffer.allocate(132).order(ByteOrder.BIG_ENDIAN).apply {
      putShort(1) // PalmDOC LZ77 compression
      putShort(0)
      putInt(compressed.size)
      putShort(1) // 1 text record
      putShort(4096)
      putInt(0)
      put("MOBI".toByteArray(Charsets.US_ASCII))
      putInt(116) // MOBI header length
      putInt(2) // MOBI book type
      putInt(1200) // UTF-16LE text encoding
    }.array()

    val headerSize = 78 + 2 * 8
    val rec0Offset = headerSize
    val rec1Offset = rec0Offset + rec0.size
    val out = ByteArrayOutputStream()
    val hdr = ByteArray(78)
    "Utf16 Mobi Book".toByteArray(Charsets.US_ASCII).copyInto(hdr, 0)
    ByteBuffer.wrap(hdr).order(ByteOrder.BIG_ENDIAN).putShort(76, 2)
    out.write(hdr)
    out.write(
      ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN).apply {
        putInt(rec0Offset); putInt(0)
        putInt(rec1Offset); putInt(0)
      }.array(),
    )
    out.write(rec0)
    out.write(compressed)

    val parsed = MobiParser.parseBytes(out.toByteArray(), fallbackTitle = "Fallback")
    assertEquals("Utf16 Mobi Book", parsed.title)
    assertTrue(
      "Expected decoded overlapping LZ77 UTF-16LE text, got: ${parsed.chapters.firstOrNull()?.plainText}",
      parsed.chapters.any { it.plainText.contains("ABABAB") },
    )
  }

  @Test
  fun djvuParser_extractsEmbeddedTxtChunks() {
    val textPayload = "Salama Azarbeycan from DjVu text layer."
    val txtBytes = textPayload.toByteArray(Charsets.UTF_8)
    val txtaPayloadLen = 3 + txtBytes.size
    val paddedTxtaLen = txtaPayloadLen + (txtaPayloadLen % 2)
    val chunkSize = 8 + paddedTxtaLen
    val formPayloadLen = 4 + chunkSize

    val bb = ByteBuffer.allocate(4 + 8 + formPayloadLen).order(ByteOrder.BIG_ENDIAN)
    bb.put("AT&T".toByteArray(Charsets.US_ASCII))
    bb.put("FORM".toByteArray(Charsets.US_ASCII))
    bb.putInt(formPayloadLen)
    bb.put("DJVU".toByteArray(Charsets.US_ASCII))
    bb.put("TXTa".toByteArray(Charsets.US_ASCII))
    bb.putInt(txtaPayloadLen)
    bb.put(((txtBytes.size shr 16) and 0xFF).toByte())
    bb.put(((txtBytes.size shr 8) and 0xFF).toByte())
    bb.put((txtBytes.size and 0xFF).toByte())
    bb.put(txtBytes)
    if (txtaPayloadLen % 2 != 0) bb.put(0.toByte())

    val parsed = DjvuParser.parseBytes(bb.array(), fallbackTitle = "DjVu Test")
    assertEquals("DjVu Test", parsed.title)
    assertEquals(1, parsed.chapters.size)
    assertEquals(textPayload, parsed.chapters.first().plainText)
  }

  @Test
  fun notebookDbAndInkSerializer_roundTripCleanly() = runBlocking {
    val strokes = listOf(
      InkStroke(
        colorHex = "#1E4D45",
        strokeWidthDp = 4f,
        points = listOf(InkPoint(0.1f, 0.2f), InkPoint(0.8f, 0.9f)),
      )
    )
    val encoded = InkSerializer.encode(strokes)
    val decoded = InkSerializer.decode(encoded)
    assertEquals(1, decoded.size)
    assertEquals("#1E4D45", decoded[0].colorHex)
    assertEquals(2, decoded[0].points.size)

    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val nb = NotebookEntity(
        id = "nb1",
        bookId = null,
        title = "Study Notes",
        markdownContent = "# Chapter 1\n- Key idea",
        inkStrokesJson = encoded,
      )
      db.notebookDao().upsert(nb)
      val rows = db.notebookDao().getAllOnce().firstOrNull { it.id == "nb1" }
      assertNotNull(rows)
      assertEquals("Study Notes", rows?.title)
      assertEquals(1, InkSerializer.decode(rows!!.inkStrokesJson).size)
    } finally {
      db.close()
    }
  }

  @Test
  fun quoteCardGenerator_rendersStylizedBitmap() {
    val bmp = QuoteCardGenerator.renderToBitmap(
      quote = "Kitab bilik mənbəyidir.",
      bookTitle = "Bakı Gecələri",
      author = "ReaderEX",
      chapterTitle = "Fəsil 1",
      appearance = ReaderAppearance(themeMode = ReaderThemeMode.SEPIA),
    )
    assertEquals(1080, bmp.width)
    assertEquals(1350, bmp.height)
    bmp.recycle()
  }

  @Test
  fun koReaderAndS3Sync_hashAndSigV4AndWebLookupWork() {
    assertEquals("900150983cd24fb0d6963f7d28e17f72", KoReaderSyncClient.md5Hex("abc"))

    val uri = URI("https://s3.us-east-1.amazonaws.com/my-bucket/readerex/backup.enc.json")
    val req = S3SyncClient.buildSignedRequest(
      method = "PUT",
      targetUri = uri,
      region = "us-east-1",
      accessKeyId = "AKIAIOSFODNN7EXAMPLE",
      secretAccessKey = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
      payload = "{\"v\":2}".toByteArray(),
      timestamp = Date(1_700_000_000_000L),
    )
    val auth = req.header("Authorization").orEmpty()
    assertTrue(auth.startsWith("AWS4-HMAC-SHA256 Credential=AKIAIOSFODNN7EXAMPLE/"))
    assertTrue(auth.contains("/us-east-1/s3/aws4_request"))

    val wiktJson = """
      {"en":[{"partOfSpeech":"Noun","language":"English","definitions":[{"definition":"<i>reading</i> comprehension"}]}]}
    """.trimIndent()
    val entries = WebLookupClient.parseWiktionaryJson("reading", "en", wiktJson, wiktJson.length.toLong())
    assertEquals(1, entries.size)
    assertEquals("Noun", entries[0].subtitle)
    assertTrue(entries[0].summary.contains("reading comprehension"))
  }

  @Test
  fun opdsParser_handlesExtendedFormatsOpenSearchAndFacets() {
    val xml = """
      <?xml version="1.0" encoding="utf-8"?>
      <feed xmlns="http://www.w3.org/2005/Atom" xmlns:opds="http://opds-spec.org/2010/catalog">
        <title>Test OPDS Catalog</title>
        <link rel="search" type="application/atom+xml" href="https://catalog.example.org/search?q={searchTerms}" />
        <link rel="http://opds-spec.org/facet" title="Turkish" href="https://catalog.example.org/tr" opds:facetGroup="Languages" />
        <entry>
          <id>urn:book:1</id>
          <title>Classic Text</title>
          <author><name>Author One</name></author>
          <link rel="http://opds-spec.org/acquisition" type="image/vnd.djvu" href="https://catalog.example.org/book.djvu" />
          <link rel="http://opds-spec.org/acquisition" type="application/x-mobipocket-ebook" href="https://catalog.example.org/book.mobi" />
        </entry>
      </feed>
    """.trimIndent()

    val feed = OpdsParser.parse(xml, "https://catalog.example.org/opds.xml")
    assertEquals("https://catalog.example.org/search?q={searchTerms}", feed.searchUrlTemplate)
    assertEquals(1, feed.facetLinks.size)
    assertEquals(1, feed.entries.size)
    val fmts = feed.entries.first().acquisitionLinks.map { it.formatLabel }.toSet()
    assertTrue("DJVU" in fmts)
    assertTrue("MOBI" in fmts)
  }

  @Test
  fun localSpeechCatalogAndGgufDeviceRecommender_matchDeviceHardwareSpecs() {
    assertTrue(LocalVoiceCatalog.CURATED_VOICE_MODELS.any { it.kind == VoiceModelKind.LOCAL_ASR && it.name.contains("Parakeet") })
    assertTrue(LocalVoiceCatalog.CURATED_VOICE_MODELS.any { it.kind == VoiceModelKind.LOCAL_TTS && it.name.contains("Kokoro") })
    assertTrue(LocalSpeechAndTtsClients.isLoopbackUrl("http://127.0.0.1:8000/v1"))
    assertEquals("https://api.openai.com/v1", LocalSpeechAndTtsClients.validateEndpointUrl("https://api.openai.com/v1/"))

    val context = ApplicationProvider.getApplicationContext<Context>()
    val entryProfile = RecommendedGgufCatalog.inspectDeviceSpecs(
      context = context,
      ramMb = 4_096L,
      freeStorageBytes = 8L * 1024 * 1024 * 1024,
      cpuCoresOverride = 4,
      vulkanOverride = false,
    )
    assertEquals(AndroidDeviceTier.ENTRY_4GB, entryProfile.deviceTier)
    val entryPick = RecommendedGgufCatalog.primaryRecommendation(entryProfile)
    assertEquals(AndroidDeviceTier.ENTRY_4GB, entryPick.deviceTier)
    assertTrue(RecommendedGgufCatalog.models.size >= 15)
    assertTrue(RecommendedGgufCatalog.models.all { it.directDownloadUrl.startsWith("https://huggingface.co/") && it.directDownloadUrl.endsWith(".gguf") })

    val flagshipProfile = RecommendedGgufCatalog.inspectDeviceSpecs(
      context = context,
      ramMb = 16_384L,
      freeStorageBytes = 32L * 1024 * 1024 * 1024,
      cpuCoresOverride = 8,
      vulkanOverride = true,
    )
    assertEquals(AndroidDeviceTier.FLAGSHIP_12GB, flagshipProfile.deviceTier)
    assertEquals(AndroidDeviceTier.FLAGSHIP_12GB, RecommendedGgufCatalog.primaryRecommendation(flagshipProfile).deviceTier)
    assertFalse(NativeLlamaBridge.isAvailable())
  }

  @Test
  fun appLanguagesCatalog_contains24LanguagesWithTrAzRuEssential() {
    val codes = AppLanguageCatalog.languages.map { it.code }
    assertEquals(24, codes.size)
    assertTrue(codes.take(4) == listOf("tr", "az", "ru", "en"))

    val context = ApplicationProvider.getApplicationContext<Context>()
    AppLanguageStore.saveLanguageCode(context, "az")
    assertEquals("az", AppLanguageStore.loadSavedLanguageCode(context))
    assertEquals("Kitabxana", AppLanguageCatalog.stringsFor("az").libraryTitle)
    assertEquals("Kitaplık", AppLanguageCatalog.stringsFor("tr").libraryTitle)
    assertEquals("Библиотека", AppLanguageCatalog.stringsFor("ru").libraryTitle)
    assertEquals("tr", AppLanguageCatalog.resolveEffectiveCode(AppLanguageCatalog.SYSTEM_CODE, Locale.forLanguageTag("tr-TR")))
  }

  @Test
  fun ankiCatalogAndParsers_coverDefaultLanguagesAndParseApkgJsonCsvTsv() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val catalogLangs = AnkiDeckCatalog.defaultDecks.map { it.languageCode }.toSet()
    AppLanguageCatalog.languages.forEach { lang ->
      assertTrue("Missing default Anki deck for ${lang.code}", lang.code in catalogLangs)
    }
    assertTrue(AnkiDeckCatalog.defaultDecks.all { it.downloadUrl.startsWith("https://") })

    // 1. SMenigat JSON (forward + reversed for EN -> AZ)
    val smenigatJson = """[{"rank":1,"targetWord":"kitab","englishWord":"book"},{"rank":2,"targetWord":"oxumaq","englishWord":"to read"}]"""
    val fwd = AnkiDeckParser.parseBytes(context, smenigatJson.toByteArray(), AnkiDeckFormat.SMENIGAT_JSON, "az", "en", "AZ Core").getOrThrow()
    assertEquals(2, fwd.size)
    assertEquals("kitab", fwd[0].word)
    assertEquals("book", fwd[0].translation)

    val rev = AnkiDeckParser.parseBytes(context, smenigatJson.toByteArray(), AnkiDeckFormat.SMENIGAT_JSON, "en", "az", "EN->AZ", reverseSides = true).getOrThrow()
    assertEquals("book", rev[0].word)
    assertEquals("kitab", rev[0].translation)

    // 2. JLPT CSV (quoted comma in meaning)
    val jlptCsv = "expression,reading,meaning,tags\n本,ほん,\"book, volume\",n5\n"
    val jlpt = AnkiDeckParser.parseBytes(context, jlptCsv.toByteArray(), AnkiDeckFormat.JLPT_CSV, "ja", "en", "JLPT N5").getOrThrow()
    assertEquals(1, jlpt.size)
    assertEquals("本", jlpt[0].word)
    assertEquals("ほん", jlpt[0].phonetic)
    assertEquals("book, volume", jlpt[0].translation)

    // 3. Turkish idioms TSV
    val trTsv = "göz atmak\tto glance at quickly\tKitaba kısaca göz attı."
    val idioms = AnkiDeckParser.parseBytes(context, trTsv.toByteArray(), AnkiDeckFormat.TURKISH_IDIOMS_TSV, "tr", "tr", "Turkish Idioms").getOrThrow()
    assertEquals(1, idioms.size)
    assertEquals("göz atmak", idioms[0].word)
    assertTrue(idioms[0].context.contains("göz attı"))

    // 4. Genuine .apkg (ZIP containing SQLite collection.anki2)
    val tmpDb = File.createTempFile("test_anki_", ".sqlite", context.cacheDir)
    try {
      SQLiteDatabase.openOrCreateDatabase(tmpDb, null).use { db ->
        db.execSQL("CREATE TABLE notes (id INTEGER PRIMARY KEY, flds TEXT)")
        db.execSQL("INSERT INTO notes (id, flds) VALUES (1, ?)", arrayOf("<b>merhaba</b>\u001Fhello\u001FMerhaba arkadaşım[sound:hi.mp3]"))
      }
      val zipOut = ByteArrayOutputStream()
      ZipOutputStream(zipOut).use { zos ->
        zos.putNextEntry(ZipEntry("collection.anki2"))
        zos.write(tmpDb.readBytes())
        zos.closeEntry()
      }
      val apkgCards = AnkiDeckParser.parseBytes(context, zipOut.toByteArray(), AnkiDeckFormat.AUTO, "tr", "en", "Custom APKG").getOrThrow()
      assertEquals(1, apkgCards.size)
      assertEquals("merhaba", apkgCards[0].word)
      assertEquals("hello", apkgCards[0].translation)
      assertEquals("Merhaba arkadaşım", apkgCards[0].context)
    } finally {
      tmpDb.delete()
    }

    // Reject insecure HTTP custom URL
    val httpFail = AnkiDeckDownloader.downloadAndParseUrl(context, "http://example.com/deck.apkg")
    assertTrue(httpFail.isFailure)
  }

  @Test
  fun downloadableAnkiSection_filtersByEssentialAndTriggersDownloadCallback() {
    var clickedDeckId: String? = null
    composeRule.setContent {
      DownloadableAnkiDecksSection(
        preferredLangCode = "tr",
        downloadingDeckId = null,
        onDownloadDeck = { clickedDeckId = it.id },
        onDownloadCustomUrl = { _, _, _ -> },
      )
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("anki_online_store_card").assertIsDisplayed()
    composeRule.onNodeWithTag("download_anki_tr_1000_core").performClick()
    composeRule.waitForIdle()
    assertEquals("tr_1000_core", clickedDeckId)
  }

  @Test
  fun unifiedLocalePacks_andAndroidStringResources_coverAll24Languages() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val requiredKeys = AppLanguageCatalog.allLocaleKeys
    assertEquals(151, requiredKeys.size)

    AppLanguageCatalog.languages.forEach { lang ->
      val raw = context.assets.open("locales/${lang.code}.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
      val json = org.json.JSONObject(raw)
      requiredKeys.forEach { key ->
        val value = json.optString(key, "")
        assertTrue("Locale ${lang.code} missing or blank key: $key", value.isNotBlank())
      }
      if (lang.code != "en") {
        assertTrue(
          "Locale ${lang.code} nav_library should be localized",
          json.getString("nav_library") != "Library" || lang.code == "de" || lang.code == "fr",
        )
        assertTrue(
          "Locale ${lang.code} settings_title should be localized",
          json.getString("settings_title") != "Settings & Privacy",
        )
      }
      val qualifier = when (lang.code) {
        "en" -> "values"
        "zh" -> "values-zh-rCN"
        else -> "values-${lang.code}"
      }
      val stringsXml = listOf(
        File("src/main/res/$qualifier/strings.xml"),
        File("app/src/main/res/$qualifier/strings.xml"),
      ).firstOrNull { it.isFile }
      assertNotNull("Missing Android strings.xml for ${lang.code} ($qualifier)", stringsXml)
    }

    assertTrue(AppLanguageCatalog.isRtl("ar"))
    assertTrue(AppLanguageCatalog.isRtl("fa"))
    assertTrue(AppLanguageCatalog.isRtl("ur"))
    assertFalse(AppLanguageCatalog.isRtl("tr"))
    assertFalse(AppLanguageCatalog.isRtl("az"))
    assertFalse(AppLanguageCatalog.isRtl("ru"))
  }

  @Test
  fun dictionaryCatalogAndParsers_coverAll24LanguagesAndParseTsvJson() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val coveredLangs = DefaultDictionaryCatalog.defaultDictionaries.map { it.languageCode }.toSet()
    AppLanguageCatalog.languages.forEach { lang ->
      assertTrue("Missing default dictionary for ${lang.code}", lang.code in coveredLangs)
    }
    assertTrue(DefaultDictionaryCatalog.defaultDictionaries.all { it.downloadUrl.startsWith("https://") })

    // 1. Wiktionary TSV with HTML markup
    val tsv = "kitap\t<i>noun</i> book<br/>volume\nmerhaba\thello\n"
    val tsvEntries = DictionaryDeckParser.parseBytes(context, tsv.toByteArray(), DictionaryFormat.WIKTIONARY_TSV, "tr", "TR-EN Wiktionary").getOrThrow()
    assertEquals(2, tsvEntries.size)
    assertEquals("kitap", tsvEntries[0].headword)
    assertEquals("noun book volume", tsvEntries[0].definition)

    // 2. Webster's JSON object
    val websters = """{"serenity":"The state of being calm and peaceful.","tome":"A large, heavy, scholarly book."}"""
    val webEntries = DictionaryDeckParser.parseBytes(context, websters.toByteArray(), DictionaryFormat.AUTO, "en", "Webster's").getOrThrow()
    assertEquals(2, webEntries.size)
    assertEquals("serenity", webEntries[0].headword)

    // 3. Compact SMenigat JSON array (forward and reverse sides)
    val arrJson = """[{"targetWord":"kitab","englishWord":"book"}]"""
    val arrEntries = DictionaryDeckParser.parseBytes(context, arrJson.toByteArray(), DictionaryFormat.AUTO, "az", "AZ Compact").getOrThrow()
    assertEquals(1, arrEntries.size)
    assertEquals("kitab", arrEntries[0].headword)
    assertEquals("book", arrEntries[0].definition)

    val revEntries = DictionaryDeckParser.parseBytes(
      context,
      arrJson.toByteArray(),
      DictionaryFormat.JSON_ARRAY,
      sourceLang = "en",
      sourceName = "EN→AZ Compact",
      reverseSides = true,
    ).getOrThrow()
    assertEquals(1, revEntries.size)
    assertEquals("book", revEntries[0].headword)
    assertEquals("kitab", revEntries[0].definition)

    // Bidirectional coverage: 28 base + 23 EN->[Lang] reverse compact dictionaries = 51
    assertEquals(51, DefaultDictionaryCatalog.defaultDictionaries.size)
    val nonEnglishCodes = AppLanguageCatalog.languages.map { it.code }.filter { it != "en" }
    for (code in nonEnglishCodes) {
      val rev = DefaultDictionaryCatalog.defaultDictionaries.find { it.id == "en_${code}_compact" }
      assertTrue("Missing reverse EN->$code dictionary", rev != null)
      assertTrue("Expected reverseSides=true for en_${code}_compact", rev!!.reverseSides)
      assertEquals("en", rev.sourceLang)
      assertEquals(code, rev.targetLang)
    }

    // Reject insecure HTTP custom dictionary URL
    val httpFail = DefaultDictionaryDownloader.downloadAndParseUrl(context, "http://example.com/dict.tsv")
    assertTrue(httpFail.isFailure)
  }

  @Test
  fun downloadableDictionariesSection_rendersAndTriggersDownloadCallback() {
    var clickedDictId: String? = null
    composeRule.setContent {
      DownloadableDictionariesSection(
        preferredLangCode = "az",
        downloadingDictionaryId = null,
        onDownloadDictionary = { clickedDictId = it.id },
        onDownloadCustomUrl = { _, _, _ -> },
      )
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("dictionary_online_store_card").assertIsDisplayed()
    composeRule.onNodeWithTag("download_dict_az_en_wiktionary").performClick()
    composeRule.waitForIdle()
    assertEquals("az_en_wiktionary", clickedDictId)
  }

  @Test
  fun documentImporter_routesMobiAzw3AndDjvuParsers() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val importer = DocumentImporter(context)

    val badMobi = File(context.cacheDir, "sample_bad.mobi").apply { writeBytes("not a mobi".toByteArray()) }
    val mobiRes = importer.importDownloadedFile(badMobi, "sample_bad.mobi", "MOBI") { null }
    assertTrue("Expected MobiParser failure rather than TXT fallback, got $mobiRes", mobiRes is ImportResult.Failure)
    assertTrue((mobiRes as ImportResult.Failure).reason.contains("MOBI", ignoreCase = true))

    val badAzw3 = File(context.cacheDir, "sample_bad.azw3").apply { writeBytes("not an azw3".toByteArray()) }
    val azwRes = importer.importDownloadedFile(badAzw3, "sample_bad.azw3", "") { null }
    assertTrue("Expected AZW3 extension detection to route to MobiParser, got $azwRes", azwRes is ImportResult.Failure)

    val badDjvu = File(context.cacheDir, "sample_bad.djvu").apply { writeBytes("not a djvu".toByteArray()) }
    val djvuRes = importer.importDownloadedFile(badDjvu, "sample_bad.djvu", "DJVU") { null }
    assertTrue("Expected DjvuParser failure rather than TXT fallback, got $djvuRes", djvuRes is ImportResult.Failure)
    assertTrue((djvuRes as ImportResult.Failure).reason.contains("DjVu", ignoreCase = true))

    badMobi.delete()
    badAzw3.delete()
    badDjvu.delete()
  }

  @Test
  fun readerMediaService_isRegisteredWithMediaPlaybackType() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val intent = Intent("android.media.browse.MediaBrowserService").setPackage(context.packageName)
    val resolved = context.packageManager.resolveService(intent, 0)
    assertNotNull("ReaderMediaService must be declared in AndroidManifest.xml", resolved)
    assertEquals("com.example.data.audio.ReaderMediaService", resolved!!.serviceInfo.name)
    assertTrue(resolved.serviceInfo.exported)
  }

  @Test
  fun nativeBridges_degradeGracefullyWithoutBundledSoFiles() {
    assertFalse(RustCoreBridge.isNativeAvailable())
    assertEquals(0f, RustCoreBridge.computeProgress(0, 0, 0.5f), 1e-4f)
    assertEquals(0.375f, RustCoreBridge.computeProgress(1, 4, 0.5f), 1e-4f)
    assertEquals(1f, RustCoreBridge.computeProgress(10, 4, 1f), 1e-4f)
    assertTrue(RustCoreBridge.statusSummary().isNotBlank())

    assertFalse(NativeDjvuBridge.isAvailable())
    assertTrue(NativeDjvuBridge.runtimeStatusLabel().isNotBlank())

    assertFalse(NativeSherpaBridge.isAvailable())
    assertTrue(NativeSherpaBridge.runtimeStatusLabel().isNotBlank())

    assertFalse(NativeLlamaBridge.isAvailable())
    assertTrue(NativeLlamaBridge.runtimeStatusLabel().isNotBlank())
  }

  @Test
  fun docxOdtRtfParsers_andDocumentImporter_extractChaptersCorrectly() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val importer = DocumentImporter(context)

    // 1. DOCX
    val docxFile = File(context.cacheDir, "sample_test.docx")
    val docxXml = """
      <?xml version="1.0" encoding="UTF-8"?>
      <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
        <w:body>
          <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Chapter One</w:t></w:r></w:p>
          <w:p><w:r><w:t>Hello from DOCX world.</w:t></w:r></w:p>
        </w:body>
      </w:document>
    """.trimIndent()
    ZipOutputStream(docxFile.outputStream()).use { zos ->
      zos.putNextEntry(ZipEntry("word/document.xml"))
      zos.write(docxXml.toByteArray(Charsets.UTF_8))
      zos.closeEntry()
    }
    val docxRes = importer.importDownloadedFile(docxFile, "sample_test.docx", "") { null }
    assertTrue("Expected DOCX Success, got $docxRes", docxRes is ImportResult.Success)
    val docxChapters = (docxRes as ImportResult.Success).chapters
    assertEquals("DOCX", docxRes.book.format)
    assertEquals("Chapter One", docxChapters[0].title)
    assertTrue(docxChapters[0].plainText.contains("Hello from DOCX world."))

    // 2. ODT
    val odtFile = File(context.cacheDir, "sample_test.odt")
    val odtXml = """
      <?xml version="1.0" encoding="UTF-8"?>
      <office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0">
        <office:body><office:text>
          <text:h text:outline-level="1">Opening</text:h>
          <text:p>Hello from ODT document.</text:p>
        </office:text></office:body>
      </office:document-content>
    """.trimIndent()
    ZipOutputStream(odtFile.outputStream()).use { zos ->
      zos.putNextEntry(ZipEntry("content.xml"))
      zos.write(odtXml.toByteArray(Charsets.UTF_8))
      zos.closeEntry()
    }
    val odtRes = importer.importDownloadedFile(odtFile, "sample_test.odt", "") { null }
    assertTrue("Expected ODT Success, got $odtRes", odtRes is ImportResult.Success)
    val odtChapters = (odtRes as ImportResult.Success).chapters
    assertEquals("ODT", odtRes.book.format)
    assertEquals("Opening", odtChapters[0].title)
    assertTrue(odtChapters[0].plainText.contains("Hello from ODT document."))

    // 3. RTF
    val rtfFile = File(context.cacheDir, "sample_test.rtf").apply {
      writeText("""{\rtf1\ansi{\fonttbl{\f0 Arial;}}Caf\'e9\par Reading \u8212? Notes}""", Charsets.ISO_8859_1)
    }
    val rtfRes = importer.importDownloadedFile(rtfFile, "sample_test.rtf", "") { null }
    assertTrue("Expected RTF Success, got $rtfRes", rtfRes is ImportResult.Success)
    val rtfText = (rtfRes as ImportResult.Success).chapters[0].plainText
    assertEquals("RTF", rtfRes.book.format)
    assertTrue("Expected Café in '$rtfText'", rtfText.contains("Café"))
    assertTrue("Expected em-dash in '$rtfText'", rtfText.contains("—"))
    assertFalse("fonttbl must be skipped: '$rtfText'", rtfText.contains("Arial"))

    docxFile.delete()
    odtFile.delete()
    rtfFile.delete()
  }

  @Test
  fun rustCoreBridge_allSixCrateFallbacks_matchDomainContracts() {
    // 1. reader-core
    assertEquals(0.375f, RustCoreBridge.computeProgress(1, 4, 0.5f), 1e-4f)
    assertEquals(0f, RustCoreBridge.computeProgress(-2, 0, 0.5f), 1e-4f)

    // 2. application-core
    assertEquals(3L, RustCoreBridge.maxAllowedSpineIndex(0, 3L, 10L))
    assertEquals(3L, RustCoreBridge.maxAllowedSpineIndex(1, 3L, 10L))
    assertEquals(9L, RustCoreBridge.maxAllowedSpineIndex(2, 3L, 10L))

    // 3. stats-core
    assertEquals(2L, RustCoreBridge.estimateRemainingMinutes(1000L, 0.5f, 250))
    assertNull(RustCoreBridge.estimateRemainingMinutes(1000L, 1.0f, 250))
    assertNull(RustCoreBridge.estimateRemainingMinutes(0L, 0.2f, 250))

    // 4. vocabulary-core
    assertEquals(1, RustCoreBridge.computeNextSm2IntervalDays(0, 0, 2.5f, 4))
    assertEquals(6, RustCoreBridge.computeNextSm2IntervalDays(1, 1, 2.5f, 4))
    assertEquals(15, RustCoreBridge.computeNextSm2IntervalDays(2, 6, 2.5f, 4))
    assertEquals(1, RustCoreBridge.computeNextSm2IntervalDays(4, 20, 2.5f, 0))

    // 5. model-manager
    val small = RustCoreBridge.estimateModelMemory(2_400L * 1024L * 1024L, 4096, 12_288L)
    assertTrue(small.fitsComfortably)
    assertTrue(small.estimatedTotalMb > 2_400L)
    val huge = RustCoreBridge.estimateModelMemory(9_000L * 1024L * 1024L, 8192, 12_288L)
    assertFalse(huge.fitsComfortably)

    // 6. security-core
    assertTrue(RustCoreBridge.isOutboundAllowed(isLocal = true, userConsented = false))
    assertFalse(RustCoreBridge.isOutboundAllowed(isLocal = false, userConsented = false))
    assertTrue(RustCoreBridge.isOutboundAllowed(isLocal = false, userConsented = true))
  }

  @Test
  fun nativeSherpaBridge_resolvesModelDirs_andFailsSafelyWithoutNativeLibs() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val modelDir = File(context.cacheDir, "sherpa_unit_model").apply {
      deleteRecursively()
      mkdirs()
    }
    val onnxFile = File(modelDir, "model.onnx").apply { writeBytes(byteArrayOf(1, 2, 3)) }
    val tokensFile = File(modelDir, "tokens.txt").apply { writeText("a 0\nb 1\n") }
    val outWav = File(context.cacheDir, "sherpa_out.wav").apply { delete() }

    assertEquals(modelDir, NativeSherpaBridge.resolveModelDirectory(modelDir.absolutePath))
    assertEquals(modelDir, NativeSherpaBridge.resolveModelDirectory(onnxFile.absolutePath))
    assertNull(NativeSherpaBridge.resolveModelDirectory(File(context.cacheDir, "archive.tar.bz2").absolutePath))

    // No native .so in Robolectric JVM — must return false/null safely without throwing
    assertFalse(NativeSherpaBridge.synthesizeToWav(modelDir, "Hello", outWav))
    assertNull(NativeSherpaBridge.transcribeWav(modelDir, outWav))

    tokensFile.delete()
    assertNull(NativeSherpaBridge.resolveModelDirectory(modelDir.absolutePath))
    modelDir.deleteRecursively()
    outWav.delete()
  }
}
