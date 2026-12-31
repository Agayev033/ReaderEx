package com.example.data.repository

import android.content.Context
import com.example.data.db.DictionaryEntryEntity
import com.example.data.reader.OpdsUrlPolicy
import com.example.data.reader.YomitanDictionaryParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.util.concurrent.TimeUnit

enum class DictionaryFormat {
  AUTO,
  WIKTIONARY_TSV,
  WEBSTERS_JSON,
  SIMPLE_JSON_OBJECT,
  JSON_ARRAY,
  YOMITAN_ZIP,
  GENERIC_TSV,
}

data class DefaultDictionary(
  val id: String,
  val title: String,
  val subtitle: String,
  val languageCode: String,
  val sourceLang: String,
  val targetLang: String,
  val entryCountEstimate: String,
  val formatLabel: String,
  val sourceRepo: String,
  val downloadUrl: String,
  val format: DictionaryFormat,
  val reverseSides: Boolean = false,
  val essential: Boolean = false,
)

/**
 * Curated directory of open-source, directly downloadable offline dictionaries aligned with all
 * 24 default languages in [com.example.ui.state.AppLanguageCatalog]
 * (Turkish, Azerbaijani, Russian, English pinned first + major global languages).
 */
object DefaultDictionaryCatalog {
  private const val VUIZUR_BASE = "https://raw.githubusercontent.com/Vuizur/Wiktionary-Dictionaries/master"
  private const val SMENIGAT_BASE = "https://raw.githubusercontent.com/SMenigat/thousand-most-common-words/master/words"

  val defaultDictionaries: List<DefaultDictionary> = listOf(
    // Essential Default Languages (Turkish, Azerbaijani, Russian, English)
    DefaultDictionary(
      id = "tr_en_wiktionary",
      title = "Turkish → English Wiktionary",
      subtitle = "Comprehensive offline TR–EN definitions, glosses & morphology",
      languageCode = "tr",
      sourceLang = "tr",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Turkish-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
      essential = true,
    ),
    DefaultDictionary(
      id = "tr_idioms_dict",
      title = "Ottoman Turkish → English Wiktionary",
      subtitle = "Historical TR / Ottoman literary definitions & glosses",
      languageCode = "tr",
      sourceLang = "ota",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Ottoman%20Turkish-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
      essential = true,
    ),
    DefaultDictionary(
      id = "tr_core_compact",
      title = "Turkish Core Dictionary (Compact)",
      subtitle = "Fast lightweight TR→EN starter lookup list",
      languageCode = "tr",
      sourceLang = "tr",
      targetLang = "en",
      entryCountEstimate = "~1,000 words",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "$SMENIGAT_BASE/tr.json",
      format = DictionaryFormat.JSON_ARRAY,
      essential = true,
    ),
    DefaultDictionary(
      id = "az_en_wiktionary",
      title = "Azerbaijani → English Wiktionary",
      subtitle = "Offline AZ–EN Wiktionary dictionary with definitions",
      languageCode = "az",
      sourceLang = "az",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Azerbaijani-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
      essential = true,
    ),
    DefaultDictionary(
      id = "az_core_compact",
      title = "Azerbaijani Core Dictionary (Compact)",
      subtitle = "Fast lightweight AZ→EN starter lookup list",
      languageCode = "az",
      sourceLang = "az",
      targetLang = "en",
      entryCountEstimate = "~1,000 words",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "$SMENIGAT_BASE/az.json",
      format = DictionaryFormat.JSON_ARRAY,
      essential = true,
    ),
    DefaultDictionary(
      id = "ru_en_wiktionary",
      title = "Russian → English Wiktionary",
      subtitle = "Offline RU–EN Cyrillic definitions & grammatical notes",
      languageCode = "ru",
      sourceLang = "ru",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Russian-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
      essential = true,
    ),
    DefaultDictionary(
      id = "ru_core_compact",
      title = "Russian Core Dictionary (Compact)",
      subtitle = "Fast lightweight RU→EN starter lookup list",
      languageCode = "ru",
      sourceLang = "ru",
      targetLang = "en",
      entryCountEstimate = "~1,000 words",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "$SMENIGAT_BASE/ru.json",
      format = DictionaryFormat.JSON_ARRAY,
      essential = true,
    ),
    DefaultDictionary(
      id = "en_websters_compact",
      title = "Webster's English Dictionary",
      subtitle = "Classic monolingual English definitions (Project Gutenberg)",
      languageCode = "en",
      sourceLang = "en",
      targetLang = "en",
      entryCountEstimate = "100,000+ (capped 15k)",
      formatLabel = "JSON",
      sourceRepo = "matthewreagan/WebstersEnglishDictionary",
      downloadUrl = "https://raw.githubusercontent.com/matthewreagan/WebstersEnglishDictionary/master/dictionary_compact.json",
      format = DictionaryFormat.WEBSTERS_JSON,
      essential = true,
    ),

    // Major Global & Regional Languages (remaining 20 default languages)
    DefaultDictionary(
      id = "es_en_wiktionary",
      title = "Spanish → English Wiktionary",
      subtitle = "Offline ES–EN definitions & glosses",
      languageCode = "es",
      sourceLang = "es",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Spanish-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "zh_en_wiktionary",
      title = "Chinese → English Wiktionary",
      subtitle = "Offline ZH–EN character & compound definitions",
      languageCode = "zh",
      sourceLang = "zh",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Chinese-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "hi_en_wiktionary",
      title = "Hindi → English Wiktionary",
      subtitle = "Offline HI–EN Devanagari dictionary",
      languageCode = "hi",
      sourceLang = "hi",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Hindi-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "ar_en_wiktionary",
      title = "Arabic → English Wiktionary",
      subtitle = "Offline AR–EN Arabic script definitions",
      languageCode = "ar",
      sourceLang = "ar",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Arabic-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "fr_en_wiktionary",
      title = "French → English Wiktionary",
      subtitle = "Offline FR–EN definitions & usage notes",
      languageCode = "fr",
      sourceLang = "fr",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/French-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "pt_en_wiktionary",
      title = "Portuguese → English Wiktionary",
      subtitle = "Offline PT–EN definitions & glosses",
      languageCode = "pt",
      sourceLang = "pt",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Portuguese-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "bn_en_wiktionary",
      title = "Bengali → English Wiktionary",
      subtitle = "Offline BN–EN Bengali script definitions",
      languageCode = "bn",
      sourceLang = "bn",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Bengali-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "de_en_wiktionary",
      title = "German → English Wiktionary",
      subtitle = "Offline DE–EN definitions & inflections",
      languageCode = "de",
      sourceLang = "de",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/German-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "ja_en_wiktionary",
      title = "Japanese → English Wiktionary",
      subtitle = "Offline JA–EN Kanji & Kana definitions",
      languageCode = "ja",
      sourceLang = "ja",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Japanese-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "ko_en_wiktionary",
      title = "Korean → English Wiktionary",
      subtitle = "Offline KO–EN Hangul dictionary entries",
      languageCode = "ko",
      sourceLang = "ko",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Korean-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "it_en_wiktionary",
      title = "Italian → English Wiktionary",
      subtitle = "Offline IT–EN definitions & glosses",
      languageCode = "it",
      sourceLang = "it",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Italian-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "id_en_wiktionary",
      title = "Indonesian → English Wiktionary",
      subtitle = "Offline ID–EN everyday & literary dictionary",
      languageCode = "id",
      sourceLang = "id",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Indonesian-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "uk_en_wiktionary",
      title = "Ukrainian → English Wiktionary",
      subtitle = "Offline UK–EN Cyrillic dictionary",
      languageCode = "uk",
      sourceLang = "uk",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Ukrainian-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "pl_en_wiktionary",
      title = "Polish → English Wiktionary",
      subtitle = "Offline PL–EN definitions & notes",
      languageCode = "pl",
      sourceLang = "pl",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Polish-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "fa_en_wiktionary",
      title = "Persian → English Wiktionary",
      subtitle = "Offline FA–EN Persian / Farsi dictionary",
      languageCode = "fa",
      sourceLang = "fa",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Persian-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "vi_en_wiktionary",
      title = "Vietnamese → English Wiktionary",
      subtitle = "Offline VI–EN dictionary with diacritics",
      languageCode = "vi",
      sourceLang = "vi",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Vietnamese-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "ur_en_wiktionary",
      title = "Urdu → English Wiktionary",
      subtitle = "Offline UR–EN Urdu script definitions",
      languageCode = "ur",
      sourceLang = "ur",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Urdu-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "uz_en_wiktionary",
      title = "Uzbek → English Wiktionary",
      subtitle = "Offline UZ–EN Uzbek dictionary",
      languageCode = "uz",
      sourceLang = "uz",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Uzbek-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "kk_en_wiktionary",
      title = "Kazakh → English Wiktionary",
      subtitle = "Offline KK–EN Kazakh dictionary",
      languageCode = "kk",
      sourceLang = "kk",
      targetLang = "en",
      entryCountEstimate = "Wiktionary",
      formatLabel = "TSV",
      sourceRepo = "Vuizur/Wiktionary-Dictionaries",
      downloadUrl = "$VUIZUR_BASE/Kazakh-English%20Wiktionary%20dictionary.tsv",
      format = DictionaryFormat.WIKTIONARY_TSV,
    ),
    DefaultDictionary(
      id = "nl_en_wiktionary",
      title = "Dutch → English Core Dictionary",
      subtitle = "Offline NL–EN high-frequency starter dictionary",
      languageCode = "nl",
      sourceLang = "nl",
      targetLang = "en",
      entryCountEstimate = "~1,000 words",
      formatLabel = "JSON",
      sourceRepo = "SMenigat/thousand-most-common-words",
      downloadUrl = "$SMENIGAT_BASE/nl.json",
      format = DictionaryFormat.JSON_ARRAY,
    ),
  ) + buildReverseCompactDictionaries()

  private fun buildReverseCompactDictionaries(): List<DefaultDictionary> {
    val pairs = listOf(
      Triple("tr", "Turkish", true),
      Triple("az", "Azerbaijani", true),
      Triple("ru", "Russian", true),
      Triple("es", "Spanish", false),
      Triple("zh", "Chinese", false),
      Triple("hi", "Hindi", false),
      Triple("ar", "Arabic", false),
      Triple("fr", "French", false),
      Triple("pt", "Portuguese", false),
      Triple("bn", "Bengali", false),
      Triple("de", "German", false),
      Triple("ja", "Japanese", false),
      Triple("ko", "Korean", false),
      Triple("it", "Italian", false),
      Triple("id", "Indonesian", false),
      Triple("uk", "Ukrainian", false),
      Triple("pl", "Polish", false),
      Triple("fa", "Persian", false),
      Triple("vi", "Vietnamese", false),
      Triple("ur", "Urdu", false),
      Triple("uz", "Uzbek", false),
      Triple("kk", "Kazakh", false),
      Triple("nl", "Dutch", false),
    )
    return pairs.map { (code, name, isEssential) ->
      DefaultDictionary(
        id = "en_${code}_compact",
        title = "English → $name Dictionary (Compact)",
        subtitle = "Fast offline EN→${code.uppercase()} lookup list",
        languageCode = code,
        sourceLang = "en",
        targetLang = code,
        entryCountEstimate = "~1,000 words",
        formatLabel = "JSON",
        sourceRepo = "SMenigat/thousand-most-common-words",
        downloadUrl = "$SMENIGAT_BASE/$code.json",
        format = DictionaryFormat.JSON_ARRAY,
        reverseSides = true,
        essential = isEssential,
      )
    }
  }

  fun forLanguage(code: String): List<DefaultDictionary> {
    val norm = code.trim().lowercase()
    return when {
      norm.isEmpty() || norm == "all" -> defaultDictionaries
      norm == "essential" -> defaultDictionaries.filter { it.essential }
      else -> defaultDictionaries.filter { it.languageCode == norm }
    }
  }
}

object DictionaryDeckParser {
  const val DEFAULT_MAX_ENTRIES = 15_000
  private val HTML_TAG_REGEX = Regex("<[^>]+>")
  private val BREAK_TAG_REGEX = Regex("(?i)<br\\s*/?>|</?(?:p|div|li|tr)>")
  private val WHITESPACE_REGEX = Regex("\\s+")

  fun stripMarkup(raw: String): String =
    raw
      .replace(BREAK_TAG_REGEX, " ")
      .replace(HTML_TAG_REGEX, "")
      .replace("&nbsp;", " ")
      .replace("&amp;", "&")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .replace("\\n", " ")
      .replace(WHITESPACE_REGEX, " ")
      .trim()

  suspend fun parseBytes(
    context: Context,
    bytes: ByteArray,
    format: DictionaryFormat,
    sourceLang: String,
    sourceName: String,
    maxEntries: Int = DEFAULT_MAX_ENTRIES,
    reverseSides: Boolean = false,
  ): Result<List<DictionaryEntryEntity>> = withContext(Dispatchers.IO) {
    runCatching {
      require(bytes.isNotEmpty()) { "Dictionary file is empty." }
      val effective = if (format == DictionaryFormat.AUTO) detectFormat(bytes) else format
      val parsed = when (effective) {
        DictionaryFormat.YOMITAN_ZIP -> {
          val temp = File.createTempFile("dict_dl_", ".zip", context.cacheDir)
          try {
            temp.writeBytes(bytes)
            YomitanDictionaryParser.parseZip(temp, sourceName).take(maxEntries)
          } finally {
            temp.delete()
          }
        }
        DictionaryFormat.WEBSTERS_JSON, DictionaryFormat.SIMPLE_JSON_OBJECT -> {
          parseJsonObject(String(bytes, Charsets.UTF_8), sourceLang, sourceName, maxEntries)
        }
        DictionaryFormat.JSON_ARRAY -> {
          parseJsonArray(String(bytes, Charsets.UTF_8), sourceLang, sourceName, maxEntries, reverseSides)
        }
        DictionaryFormat.WIKTIONARY_TSV, DictionaryFormat.GENERIC_TSV, DictionaryFormat.AUTO -> {
          parseTsv(String(bytes, Charsets.UTF_8), sourceLang, sourceName, maxEntries)
        }
      }
      require(parsed.isNotEmpty()) { "No valid dictionary entries found." }
      parsed
    }
  }

  private fun detectFormat(bytes: ByteArray): DictionaryFormat {
    if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
      return DictionaryFormat.YOMITAN_ZIP
    }
    val head = String(bytes.copyOf(bytes.size.coerceAtMost(512)), Charsets.UTF_8).trimStart()
    return when {
      head.startsWith("[") -> DictionaryFormat.JSON_ARRAY
      head.startsWith("{") -> DictionaryFormat.SIMPLE_JSON_OBJECT
      else -> DictionaryFormat.WIKTIONARY_TSV
    }
  }

  private fun parseTsv(
    text: String,
    sourceLang: String,
    sourceName: String,
    maxEntries: Int,
  ): List<DictionaryEntryEntity> {
    val out = ArrayList<DictionaryEntryEntity>(minOf(maxEntries, 1024))
    for (rawLine in text.lineSequence()) {
      if (out.size >= maxEntries) break
      val line = rawLine.trim()
      if (line.isEmpty() || line.startsWith("#")) continue
      val firstTab = line.indexOf('\t')
      if (firstTab <= 0) continue
      val parts = line.split('\t', limit = 3)
      val headword = stripMarkup(parts[0]).take(140)
      val defRaw = parts.getOrNull(1).orEmpty()
      val extraRaw = parts.getOrNull(2).orEmpty()
      val definition = stripMarkup(if (extraRaw.isNotBlank() && defRaw.length < 180) "$defRaw — $extraRaw" else defRaw)
        .take(600)
      val phonetic = if (parts.size >= 3 && defRaw.length >= 180) stripMarkup(extraRaw).take(120) else ""
      if (headword.isNotEmpty() && definition.isNotEmpty()) {
        out.add(
          DictionaryEntryEntity(
            headword = headword,
            phonetic = phonetic,
            definition = definition,
            language = sourceLang,
            sourceName = sourceName,
          )
        )
      }
    }
    return out
  }

  private fun parseJsonObject(
    text: String,
    sourceLang: String,
    sourceName: String,
    maxEntries: Int,
  ): List<DictionaryEntryEntity> {
    val obj = JSONObject(text.trim())
    val out = ArrayList<DictionaryEntryEntity>(minOf(maxEntries, 1024))
    val keys = obj.keys()
    while (keys.hasNext() && out.size < maxEntries) {
      val key = keys.next()
      val hw = stripMarkup(key).take(140)
      val defVal = obj.optString(key, "")
      val def = stripMarkup(defVal).take(600)
      if (hw.isNotEmpty() && def.isNotEmpty()) {
        out.add(
          DictionaryEntryEntity(
            headword = hw,
            definition = def,
            language = sourceLang,
            sourceName = sourceName,
          )
        )
      }
    }
    return out
  }

  private fun parseJsonArray(
    text: String,
    sourceLang: String,
    sourceName: String,
    maxEntries: Int,
    reverseSides: Boolean = false,
  ): List<DictionaryEntryEntity> {
    val arr = JSONArray(text.trim())
    val out = ArrayList<DictionaryEntryEntity>(minOf(arr.length(), maxEntries))
    for (i in 0 until arr.length()) {
      if (out.size >= maxEntries) break
      val obj = arr.optJSONObject(i) ?: continue
      val rawWord = stripMarkup(
        obj.optString("word")
          .ifBlank { obj.optString("headword") }
          .ifBlank { obj.optString("targetWord") }
      ).take(140)
      val rawDef = stripMarkup(
        obj.optString("definition")
          .ifBlank { obj.optString("meaning") }
          .ifBlank { obj.optString("englishWord") }
      ).take(600)
      val hw = if (reverseSides) rawDef.take(140) else rawWord
      val def = if (reverseSides) rawWord.take(600) else rawDef
      val phonetic = stripMarkup(obj.optString("phonetic")).take(120)
      val lang = obj.optString("lang").trim().ifBlank { sourceLang }
      if (hw.isNotEmpty() && def.isNotEmpty()) {
        out.add(
          DictionaryEntryEntity(
            headword = hw,
            phonetic = phonetic,
            definition = def,
            language = lang,
            sourceName = sourceName,
          )
        )
      }
    }
    return out
  }
}

object DefaultDictionaryDownloader {
  private const val MAX_DICT_BYTES = 40L * 1024L * 1024L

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
    .readTimeout(90, TimeUnit.SECONDS)
    .dns(publicPinnedDns)
    .build()

  suspend fun downloadAndParseDictionary(
    context: Context,
    dictionary: DefaultDictionary,
  ): Result<Pair<List<DictionaryEntryEntity>, Long>> = withContext(Dispatchers.IO) {
    downloadAndParseUrl(
      context = context,
      url = dictionary.downloadUrl,
      format = dictionary.format,
      sourceLang = dictionary.sourceLang,
      sourceName = dictionary.title,
      reverseSides = dictionary.reverseSides,
    )
  }

  suspend fun downloadAndParseUrl(
    context: Context,
    url: String,
    format: DictionaryFormat = DictionaryFormat.AUTO,
    sourceLang: String = "en",
    sourceName: String = "Online Dictionary",
    reverseSides: Boolean = false,
  ): Result<Pair<List<DictionaryEntryEntity>, Long>> = withContext(Dispatchers.IO) {
    runCatching {
      val validated = OpdsUrlPolicy.validatePublicHttpsUrl(url).getOrThrow()
      val request = Request.Builder()
        .url(validated.toString())
        .header("User-Agent", "ReaderEX-Android/1.0")
        .build()

      val bytes = client.newCall(request).execute().use { resp ->
        if (!resp.isSuccessful) error("HTTP ${resp.code}: could not download dictionary")
        val body = resp.body ?: error("Empty HTTP response body")
        val contentLength = body.contentLength()
        if (contentLength > MAX_DICT_BYTES) error("Dictionary exceeds 40 MB size limit.")
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16_384)
        var total = 0L
        body.byteStream().use { input ->
          var read: Int
          while (input.read(buf).also { read = it } != -1) {
            total += read
            if (total > MAX_DICT_BYTES) error("Dictionary exceeds 40 MB size limit.")
            out.write(buf, 0, read)
          }
        }
        out.toByteArray()
      }

      val parsed = DictionaryDeckParser.parseBytes(
        context = context,
        bytes = bytes,
        format = format,
        sourceLang = sourceLang,
        sourceName = sourceName,
        reverseSides = reverseSides,
      ).getOrThrow()
      parsed to bytes.size.toLong()
    }
  }
}
