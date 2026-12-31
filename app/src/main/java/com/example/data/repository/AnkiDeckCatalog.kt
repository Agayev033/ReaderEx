package com.example.data.repository

import android.content.Context
import com.example.data.db.VocabEntity
import com.example.data.reader.OpdsUrlPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.util.concurrent.TimeUnit

data class DefaultAnkiDeck(
  val id: String,
  val title: String,
  val subtitle: String,
  val languageCode: String,
  val sourceLang: String,
  val targetLang: String,
  val cardCountEstimate: String,
  val formatLabel: String,
  val sourceRepo: String,
  val downloadUrl: String,
  val format: AnkiDeckFormat,
  val reverseSides: Boolean = false,
  val essential: Boolean = false,
)

/**
 * Curated directory of open-source, directly downloadable internet Anki & SM-2 flashcard decks
 * aligned with [com.example.ui.state.AppLanguageCatalog] default languages
 * (Turkish, Azerbaijani, Russian, English pinned first + top global languages).
 */
object AnkiDeckCatalog {
  val defaultDecks: List<DefaultAnkiDeck> = listOf(
    // Essential Default Languages (Turkish, Azerbaijani, Russian, English)
    DefaultAnkiDeck(
      id = "tr_1000_core",
      title = "Turkish 1000 Core Words",
      subtitle = "TR → EN frequency-ranked everyday Turkish vocabulary",
      languageCode = "tr",
      sourceLang = "tr",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/tr.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
      essential = true,
    ),
    DefaultAnkiDeck(
      id = "tr_idioms_tsv",
      title = "Turkish Extended Vocabulary",
      subtitle = "TR → EN Wiktionary vocabulary list",
      languageCode = "tr",
      sourceLang = "tr",
      targetLang = "en",
      cardCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "https://raw.githubusercontent.com/Vuizur/Wiktionary-Dictionaries/master/Turkish-English%20Wiktionary%20dictionary.tsv",
      format = AnkiDeckFormat.TURKISH_IDIOMS_TSV,
      essential = true,
    ),
    DefaultAnkiDeck(
      id = "az_1000_core",
      title = "Azerbaijani 1000 Core Words",
      subtitle = "AZ → EN high-frequency Azerbaijani deck",
      languageCode = "az",
      sourceLang = "az",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/az.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
      essential = true,
    ),
    DefaultAnkiDeck(
      id = "ru_1000_core",
      title = "Russian 1000 Core Words",
      subtitle = "RU → EN core Cyrillic vocabulary ranked by frequency",
      languageCode = "ru",
      sourceLang = "ru",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/ru.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
      essential = true,
    ),
    DefaultAnkiDeck(
      id = "en_tr_1000_core",
      title = "English → Turkish 1000 Words",
      subtitle = "EN → TR essential bilingual starter deck",
      languageCode = "en",
      sourceLang = "en",
      targetLang = "tr",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/tr.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
      reverseSides = true,
      essential = true,
    ),
    DefaultAnkiDeck(
      id = "en_az_1000_core",
      title = "English → Azerbaijani 1000 Words",
      subtitle = "EN → AZ essential bilingual starter deck",
      languageCode = "en",
      sourceLang = "en",
      targetLang = "az",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/az.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
      reverseSides = true,
      essential = true,
    ),
    DefaultAnkiDeck(
      id = "en_ru_1000_core",
      title = "English → Russian 1000 Words",
      subtitle = "EN → RU essential bilingual starter deck",
      languageCode = "en",
      sourceLang = "en",
      targetLang = "ru",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/ru.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
      reverseSides = true,
      essential = true,
    ),

    // Major Global & Regional Languages
    DefaultAnkiDeck(
      id = "es_1000_core",
      title = "Spanish 1000 Core Words",
      subtitle = "ES → EN most common Spanish words",
      languageCode = "es",
      sourceLang = "es",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/es.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "zh_hsk30_csv",
      title = "Chinese HSK 3.0 Complete Vocabulary",
      subtitle = "ZH → EN Hanzi + Pinyin + CC-CEDICT definitions",
      languageCode = "zh",
      sourceLang = "zh",
      targetLang = "en",
      cardCountEstimate = "5,000 cards",
      formatLabel = "CSV",
      sourceRepo = "ivankra/hsk30",
      downloadUrl = "https://raw.githubusercontent.com/ivankra/hsk30/master/hsk30.csv",
      format = AnkiDeckFormat.HSK30_CSV,
    ),
    DefaultAnkiDeck(
      id = "zh_1000_core",
      title = "Chinese 1000 Core Words",
      subtitle = "ZH → EN everyday Mandarin frequency list",
      languageCode = "zh",
      sourceLang = "zh",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/zh.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "hi_1000_core",
      title = "Hindi 1000 Core Words",
      subtitle = "HI → EN Devanagari high-frequency vocabulary",
      languageCode = "hi",
      sourceLang = "hi",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/hi.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "ar_1000_core",
      title = "Arabic 1000 Core Words",
      subtitle = "AR → EN everyday Arabic vocabulary",
      languageCode = "ar",
      sourceLang = "ar",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/ar.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "fr_1000_core",
      title = "French 1000 Core Words",
      subtitle = "FR → EN common French words",
      languageCode = "fr",
      sourceLang = "fr",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/fr.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "pt_1000_core",
      title = "Portuguese 1000 Core Words",
      subtitle = "PT → EN core Portuguese vocabulary",
      languageCode = "pt",
      sourceLang = "pt",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/pt.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "bn_1000_core",
      title = "Bengali 1000 Core Words",
      subtitle = "BN → EN high-frequency Bengali vocabulary",
      languageCode = "bn",
      sourceLang = "bn",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/bn.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "de_1000_core",
      title = "German 1000 Core Words",
      subtitle = "DE → EN core German vocabulary",
      languageCode = "de",
      sourceLang = "de",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/de.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "ja_jlpt_n5",
      title = "Japanese JLPT N5 Anki Deck",
      subtitle = "JA → EN Kanji + Hiragana reading + meaning",
      languageCode = "ja",
      sourceLang = "ja",
      targetLang = "en",
      cardCountEstimate = "~660 cards",
      formatLabel = "CSV",
      sourceRepo = "jamsinclair/open-anki-jlpt-decks",
      downloadUrl = "https://raw.githubusercontent.com/jamsinclair/open-anki-jlpt-decks/main/src/n5.csv",
      format = AnkiDeckFormat.JLPT_CSV,
    ),
    DefaultAnkiDeck(
      id = "ja_jlpt_n4",
      title = "Japanese JLPT N4 Anki Deck",
      subtitle = "JA → EN lower-intermediate Kanji + Kana + meaning",
      languageCode = "ja",
      sourceLang = "ja",
      targetLang = "en",
      cardCountEstimate = "~630 cards",
      formatLabel = "CSV",
      sourceRepo = "jamsinclair/open-anki-jlpt-decks",
      downloadUrl = "https://raw.githubusercontent.com/jamsinclair/open-anki-jlpt-decks/main/src/n4.csv",
      format = AnkiDeckFormat.JLPT_CSV,
    ),
    DefaultAnkiDeck(
      id = "ko_1000_core",
      title = "Korean 1000 Core Words",
      subtitle = "KO → EN Hangul high-frequency words",
      languageCode = "ko",
      sourceLang = "ko",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/ko.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "it_1000_core",
      title = "Italian 1000 Core Words",
      subtitle = "IT → EN everyday Italian vocabulary",
      languageCode = "it",
      sourceLang = "it",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/it.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "id_1000_core",
      title = "Indonesian 1000 Core Words",
      subtitle = "ID → EN everyday Indonesian vocabulary",
      languageCode = "id",
      sourceLang = "id",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/id.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "uk_1000_core",
      title = "Ukrainian 1000 Core Words",
      subtitle = "UK → EN everyday Ukrainian vocabulary",
      languageCode = "uk",
      sourceLang = "uk",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/uk.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "pl_1000_core",
      title = "Polish 1000 Core Words",
      subtitle = "PL → EN everyday Polish vocabulary",
      languageCode = "pl",
      sourceLang = "pl",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/pl.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "fa_1000_core",
      title = "Persian 1000 Core Words",
      subtitle = "FA → EN everyday Persian / Farsi words",
      languageCode = "fa",
      sourceLang = "fa",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/fa.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "vi_1000_core",
      title = "Vietnamese 1000 Core Words",
      subtitle = "VI → EN everyday Vietnamese vocabulary",
      languageCode = "vi",
      sourceLang = "vi",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/vi.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "ur_1000_core",
      title = "Urdu 1000 Core Words",
      subtitle = "UR → EN core Urdu vocabulary",
      languageCode = "ur",
      sourceLang = "ur",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/ur.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "uz_1000_core",
      title = "Uzbek 1000 Core Words",
      subtitle = "UZ → EN core Uzbek vocabulary",
      languageCode = "uz",
      sourceLang = "uz",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/uz.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "kk_1000_core",
      title = "Kazakh 1000 Core Words",
      subtitle = "KK → EN core Kazakh vocabulary",
      languageCode = "kk",
      sourceLang = "kk",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/kk.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
    DefaultAnkiDeck(
      id = "nl_1000_core",
      title = "Dutch 1000 Core Words",
      subtitle = "NL → EN core Dutch vocabulary",
      languageCode = "nl",
      sourceLang = "nl",
      targetLang = "en",
      cardCountEstimate = "~1,000 cards",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words/nl.json",
      format = AnkiDeckFormat.SMENIGAT_JSON,
    ),
  )

  fun forLanguage(code: String): List<DefaultAnkiDeck> {
    val norm = code.trim().lowercase()
    return if (norm.isEmpty() || norm == "all") defaultDecks
    else if (norm == "essential") defaultDecks.filter { it.essential }
    else defaultDecks.filter { it.languageCode == norm }
  }
}

object AnkiDeckDownloader {
  private const val MAX_DECK_BYTES = 25L * 1024L * 1024L

  private val publicPinnedDns = object : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
      val resolved = Dns.SYSTEM.lookup(hostname)
      return resolved.filter { addr ->
        !addr.isAnyLocalAddress &&
          !addr.isLoopbackAddress &&
          !addr.isLinkLocalAddress &&
          !addr.isSiteLocalAddress &&
          !addr.isMulticastAddress
      }.ifEmpty {
        throw IllegalArgumentException("Blocked non-public IP address for host: $hostname")
      }
    }
  }

  private val client = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .dns(publicPinnedDns)
    .build()

  suspend fun downloadAndParseDeck(
    context: Context,
    deck: DefaultAnkiDeck,
  ): Result<Pair<List<VocabEntity>, Long>> = withContext(Dispatchers.IO) {
    downloadAndParseUrl(
      context = context,
      url = deck.downloadUrl,
      format = deck.format,
      sourceLang = deck.sourceLang,
      targetLang = deck.targetLang,
      deckTitle = deck.title,
      reverseSides = deck.reverseSides,
    )
  }

  suspend fun downloadAndParseUrl(
    context: Context,
    url: String,
    format: AnkiDeckFormat = AnkiDeckFormat.AUTO,
    sourceLang: String = "en",
    targetLang: String = "tr",
    deckTitle: String = "Online Anki Deck",
    reverseSides: Boolean = false,
  ): Result<Pair<List<VocabEntity>, Long>> = withContext(Dispatchers.IO) {
    runCatching {
      val validated = OpdsUrlPolicy.validatePublicHttpsUrl(url).getOrThrow()
      val request = Request.Builder()
        .url(validated.toString())
        .header("User-Agent", "ReaderEX-Android/1.0")
        .build()

      val bytes = client.newCall(request).execute().use { resp ->
        if (!resp.isSuccessful) error("HTTP ${resp.code}: could not fetch deck")
        val body = resp.body ?: error("Empty HTTP response body")
        val contentLength = body.contentLength()
        if (contentLength > MAX_DECK_BYTES) error("Deck exceeds 25 MB size limit.")
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        body.byteStream().use { input ->
          var read: Int
          while (input.read(buf).also { read = it } != -1) {
            total += read
            if (total > MAX_DECK_BYTES) error("Deck exceeds 25 MB size limit.")
            out.write(buf, 0, read)
          }
        }
        out.toByteArray()
      }

      val parsed = AnkiDeckParser.parseBytes(
        context = context,
        bytes = bytes,
        format = format,
        sourceLang = sourceLang,
        targetLang = targetLang,
        deckTitle = deckTitle,
        reverseSides = reverseSides,
      ).getOrThrow()
      parsed to bytes.size.toLong()
    }
  }
}
