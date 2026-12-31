package com.example.data.reader

import com.example.data.security.ArchiveSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class WebLookupEntry(
  val source: String,
  val title: String,
  val subtitle: String,
  val summary: String,
  val bytesTransferred: Long = 0L,
)

/**
 * Explicit, user-initiated Wiktionary and Wikipedia lookups over public HTTPS only.
 * No request is sent automatically; DNS is verified against private/loopback addresses
 * to prevent SSRF via hostnames resolving to internal services.
 */
object WebLookupClient {
  private const val USER_AGENT = "ReaderEX/1.0 (user-initiated dictionary lookup)"
  private const val MAX_RESPONSE_BYTES = 2L * 1024L * 1024L

  private val client: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .dns(object : Dns {
      override fun lookup(hostname: String): List<InetAddress> {
        val resolved = InetAddress.getAllByName(hostname).toList()
        OpdsUrlPolicy.verifyAddressesPublic(hostname, resolved)
        return resolved
      }
    })
    .build()

  suspend fun lookupWiktionary(query: String, langCode: String = "en"): Result<List<WebLookupEntry>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val lang = sanitizeLangCode(langCode)
        val encoded = encode(query.trim())
        val apiUrl = "https://$lang.wiktionary.org/w/api.php" +
          "?action=query&format=json&redirects=1&generator=search" +
          "&gsrsearch=$encoded&gsrlimit=3&prop=extracts&exintro=1&explaintext=1&exsentences=3"
        val (json, bytes) = fetchJson(apiUrl)
        val pages = json.optJSONObject("query")?.optJSONObject("pages")
        val entries = buildList<WebLookupEntry> {
          if (pages != null) {
            val keys = pages.keys().asSequence().toList().sorted()
            for (key in keys) {
              val page = pages.optJSONObject(key) ?: continue
              val title = page.optString("title").ifBlank { query.trim() }
              val extract = page.optString("extract").trim()
              if (extract.isNotBlank()) {
                add(
                  WebLookupEntry(
                    source = "Wiktionary",
                    title = title,
                    subtitle = "Wiktionary • ${lang.uppercase()}",
                    summary = extract.take(600),
                    bytesTransferred = bytes / maxOf(1, keys.size),
                  )
                )
              }
            }
          }
        }
        if (entries.isNotEmpty()) return@runCatching entries

        // Wiktionary often lacks the TextExtracts extension; fall back to REST definitions.
        val restUrl = "https://$lang.wiktionary.org/api/rest_v1/page/definition/$encoded"
        val (restJson, restBytes) = fetchJson(restUrl)
        val definitions = parseWiktionaryJson(query.trim(), lang, restJson.toString(), restBytes)
        require(definitions.isNotEmpty()) { "No Wiktionary definitions found for \"${query.trim()}\"." }
        definitions.take(4)
      }
    }

  /** Parses Wiktionary REST `/page/definition` JSON into selectable dictionary cards. */
  internal fun parseWiktionaryJson(
    query: String,
    langCode: String,
    json: String,
    bytesTransferred: Long = json.length.toLong(),
  ): List<WebLookupEntry> {
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
    val lang = sanitizeLangCode(langCode)
    val byLanguage = root.optJSONObject(lang) ?: root
    val out = mutableListOf<WebLookupEntry>()
    val keys = byLanguage.keys().asSequence().toList().sorted()
    for (key in keys) {
      val sections = byLanguage.optJSONArray(key) ?: continue
      for (i in 0 until sections.length()) {
        val section = sections.optJSONObject(i) ?: continue
        val partOfSpeech = section.optString("partOfSpeech", key).trim()
        val defs = section.optJSONArray("definitions") ?: continue
        for (j in 0 until defs.length()) {
          val defObj = defs.optJSONObject(j) ?: continue
          val plain = ArchiveSanitizer.htmlToPlainText(defObj.optString("definition")).trim()
          if (plain.isBlank()) continue
          out.add(
            WebLookupEntry(
              source = "Wiktionary",
              title = query,
              subtitle = partOfSpeech.ifBlank { lang.uppercase() },
              summary = plain.take(600),
              bytesTransferred = bytesTransferred / maxOf(1, defs.length()),
            )
          )
        }
      }
    }
    return out
  }

  suspend fun lookupWikipedia(query: String, langCode: String = "en"): Result<WebLookupEntry> =
    withContext(Dispatchers.IO) {
      runCatching {
        val lang = sanitizeLangCode(langCode)
        val encoded = encode(query.trim())
        val url = "https://$lang.wikipedia.org/api/rest_v1/page/summary/$encoded"
        val (json, bytes) = fetchJson(url)
        val title = json.optString("title").ifBlank { query.trim() }
        val subtitle = listOf(
          json.optString("description").trim(),
          "${lang.uppercase()} Wikipedia",
        ).filter { it.isNotBlank() }.distinct().joinToString(" • ")
        val summary = json.optString("extract").trim()
        require(summary.isNotBlank()) { "No Wikipedia summary found for \"${query.trim()}\"." }
        WebLookupEntry(
          source = "Wikipedia",
          title = title,
          subtitle = subtitle,
          summary = summary.take(800),
          bytesTransferred = bytes,
        )
      }
    }

  private fun sanitizeLangCode(raw: String): String {
    val code = raw.trim().lowercase().replace(Regex("[^a-z0-9-]"), "")
    return code.ifBlank { "en" }.take(16)
  }

  private fun encode(value: String): String =
    URLEncoder.encode(value, "UTF-8").replace("+", "%20")

  private fun fetchJson(rawUrl: String): Pair<JSONObject, Long> {
    val uri = OpdsUrlPolicy.validatePublicHttpsUrl(rawUrl).getOrThrow()
    val req = Request.Builder()
      .url(uri.toString())
      .header("User-Agent", USER_AGENT)
      .header("Accept", "application/json")
      .get()
      .build()
    client.newCall(req).execute().use { resp ->
      val body = resp.body ?: error("Empty response from ${uri.host}.")
      val contentLength = body.contentLength()
      require(contentLength <= MAX_RESPONSE_BYTES) { "Lookup response is too large." }
      val raw = body.string()
      require(raw.length.toLong() <= MAX_RESPONSE_BYTES) { "Lookup response is too large." }
      require(resp.isSuccessful) {
        "Lookup failed (HTTP ${resp.code}): ${runCatching { JSONObject(raw).optString("title") }.getOrNull().orEmpty()}"
      }
      return JSONObject(raw) to raw.toByteArray(Charsets.UTF_8).size.toLong()
    }
  }
}
