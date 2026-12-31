package com.example.data.reader

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.StringReader
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class OpdsFacetLink(
  val title: String,
  val href: String,
  val group: String = "",
)

data class OpdsLink(
  val href: String,
  val rel: String,
  val type: String,
) {
  val isAcquisition: Boolean
    get() = rel.startsWith("http://opds-spec.org/acquisition") ||
      type.contains("epub", ignoreCase = true) ||
      type.contains("pdf", ignoreCase = true) ||
      type.contains("fictionbook", ignoreCase = true) ||
      type.contains("fb2", ignoreCase = true) ||
      type.contains("comicbook", ignoreCase = true) ||
      type.contains("cbz", ignoreCase = true) ||
      type.contains("djvu", ignoreCase = true) ||
      type.contains("mobipocket", ignoreCase = true) ||
      type.contains("mobi", ignoreCase = true) ||
      type.contains("azw", ignoreCase = true)

  val formatLabel: String
    get() = when {
      type.contains("epub", ignoreCase = true) || href.endsWith(".epub", ignoreCase = true) -> "EPUB"
      type.contains("pdf", ignoreCase = true) || href.endsWith(".pdf", ignoreCase = true) -> "PDF"
      type.contains("fictionbook", ignoreCase = true) || type.contains("fb2", ignoreCase = true) || href.endsWith(".fb2", ignoreCase = true) -> "FB2"
      type.contains("comicbook", ignoreCase = true) || type.contains("cbz", ignoreCase = true) || href.endsWith(".cbz", ignoreCase = true) -> "CBZ"
      type.contains("djvu", ignoreCase = true) || href.endsWith(".djvu", ignoreCase = true) -> "DJVU"
      type.contains("mobipocket", ignoreCase = true) || href.endsWith(".mobi", ignoreCase = true) -> "MOBI"
      type.contains("azw", ignoreCase = true) || href.endsWith(".azw3", ignoreCase = true) -> "AZW3"
      type.contains("text/plain", ignoreCase = true) || href.endsWith(".txt", ignoreCase = true) -> "TXT"
      else -> "BOOK"
    }
}

data class OpdsEntry(
  val id: String,
  val title: String,
  val author: String,
  val summary: String,
  val acquisitionLinks: List<OpdsLink>,
  val navigationLink: OpdsLink? = null,
  val categories: List<String> = emptyList(),
  val language: String = "",
)

data class OpdsFeed(
  val title: String,
  val entries: List<OpdsEntry>,
  val nextPageUrl: String? = null,
  val prevPageUrl: String? = null,
  val searchUrlTemplate: String? = null,
  val facetLinks: List<OpdsFacetLink> = emptyList(),
)

/**
 * URL validation helper ensuring OPDS 1.2 requests stay strictly on public HTTPS endpoints
 * unless the user explicitly enables local loopback HTTP (for Calibre-Web / Kavita / Komga on-device).
 */
object OpdsUrlPolicy {
  fun validatePublicHttpsUrl(rawUrl: String): Result<URI> = runCatching {
    val uri = URI(rawUrl.trim())
    require(uri.scheme.equals("https", ignoreCase = true)) {
      "Only HTTPS OPDS URLs are allowed."
    }
    val host = uri.host?.lowercase()?.trim()
    require(!host.isNullOrBlank()) { "OPDS URL must include a valid host." }
    require(host != "localhost" && !host.endsWith(".localhost") && !host.endsWith(".local")) {
      "Local hostnames are blocked for remote catalog downloads."
    }
    require(uri.userInfo == null) { "Embedded URL credentials are not allowed." }
    if (isIpLiteral(host)) {
      val addr = InetAddress.getByName(host)
      require(!isPrivateOrReserved(addr)) { "Private or loopback IP addresses are blocked." }
    }
    uri
  }

  fun validateOpdsUrl(rawUrl: String, allowLoopbackHttp: Boolean = false): Result<URI> = runCatching {
    val uri = URI(rawUrl.trim())
    val scheme = uri.scheme?.lowercase().orEmpty()
    val host = uri.host?.lowercase()?.trim()?.removePrefix("[")?.removeSuffix("]").orEmpty()
    require(host.isNotBlank()) { "OPDS URL must include a valid host." }
    require(uri.userInfo == null) { "Embedded URL credentials are not allowed." }
    if (allowLoopbackHttp && (scheme == "http" || scheme == "https") &&
      (host == "127.0.0.1" || host == "localhost" || host == "::1")
    ) {
      return@runCatching uri
    }
    validatePublicHttpsUrl(rawUrl).getOrThrow()
  }

  fun resolveSafeUrl(
    baseUrl: String,
    relativeOrAbsolute: String,
    allowLoopbackHttp: Boolean = false,
  ): String? {
    val trimmed = relativeOrAbsolute.trim()
    if (trimmed.isEmpty()) return null
    val resolved = runCatching { URI(baseUrl).resolve(trimmed).toString() }.getOrNull() ?: return null
    return validateOpdsUrl(resolved, allowLoopbackHttp).getOrNull()?.toString()
  }

  fun resolveTemplateUrl(
    baseUrl: String,
    rawTemplate: String,
    allowLoopbackHttp: Boolean = false,
  ): String? {
    val trimmed = rawTemplate.trim()
    if (!trimmed.contains("{searchTerms}")) return resolveSafeUrl(baseUrl, trimmed, allowLoopbackHttp)
    val sentinel = trimmed.replace("{searchTerms}", "__SEARCH_TERMS__")
    val safe = resolveSafeUrl(baseUrl, sentinel, allowLoopbackHttp) ?: return null
    return safe.replace("__SEARCH_TERMS__", "{searchTerms}")
  }

  fun verifyAddressesPublic(host: String, addresses: List<InetAddress>) {
    require(addresses.isNotEmpty()) { "Could not resolve host $host." }
    addresses.forEach { addr ->
      require(!isPrivateOrReserved(addr)) {
        "Blocked connection to non-public address for $host."
      }
    }
  }

  fun verifyResolvedHostAddresses(host: String) {
    verifyAddressesPublic(host, InetAddress.getAllByName(host).toList())
  }

  private fun isIpLiteral(host: String): Boolean {
    val bare = host.removePrefix("[").removeSuffix("]")
    return bare.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")) || bare.contains(':')
  }

  private fun isPrivateOrReserved(addr: InetAddress): Boolean {
    if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
      addr.isSiteLocalAddress || addr.isMulticastAddress
    ) {
      return true
    }
    return when (addr) {
      is Inet4Address -> {
        val b = addr.address
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF
        b0 == 0 || (b0 == 100 && b1 in 64..127)
      }
      is Inet6Address -> {
        val b0 = addr.address[0].toInt() and 0xFF
        (b0 and 0xFE) == 0xFC
      }
      else -> false
    }
  }
}

/**
 * Pure OPDS 1.2 Atom XML parser using XmlPullParser with DTD processing disabled.
 */
object OpdsParser {
  private const val MAX_ENTRIES = 120
  private val SUPPORTED_FORMATS = setOf("EPUB", "PDF", "FB2", "CBZ", "DJVU", "MOBI", "AZW3", "TXT")

  fun buildSearchUrl(
    template: String,
    query: String,
    allowLoopbackHttp: Boolean = false,
  ): String? {
    val cleanQuery = query.trim()
    if (cleanQuery.isEmpty() || !template.contains("{searchTerms}")) return null
    val encoded = URLEncoder.encode(cleanQuery, "UTF-8").replace("+", "%20")
    val candidate = template.replace("{searchTerms}", encoded)
    return OpdsUrlPolicy.validateOpdsUrl(candidate, allowLoopbackHttp).getOrNull()?.toString()
  }

  fun parse(
    xmlText: String,
    baseUrl: String,
    allowLoopbackHttp: Boolean = false,
  ): OpdsFeed {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    runCatching { parser.setFeature("http://xmlpull.org/v1/doc/features.html#process-docdecl", false) }
    parser.setInput(StringReader(xmlText))

    var feedTitle = ""
    var nextPageUrl: String? = null
    var prevPageUrl: String? = null
    var searchUrlTemplate: String? = null
    val facetLinks = mutableListOf<OpdsFacetLink>()
    val entries = mutableListOf<OpdsEntry>()

    var inEntry = false
    var inAuthor = false
    var entryId = ""
    var entryTitle = ""
    var entryAuthor = ""
    var entrySummary = ""
    var entryLanguage = ""
    val entryCategories = mutableListOf<String>()
    val textBuf = StringBuilder()
    val entryAcqLinks = mutableListOf<OpdsLink>()
    var entryNavLink: OpdsLink? = null

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      when (event) {
        XmlPullParser.START_TAG -> {
          val tag = parser.name.orEmpty().lowercase()
          textBuf.setLength(0)
          when (tag) {
            "entry" -> {
              inEntry = true
              entryId = ""
              entryTitle = ""
              entryAuthor = ""
              entrySummary = ""
              entryLanguage = ""
              entryCategories.clear()
              entryAcqLinks.clear()
              entryNavLink = null
            }
            "author" -> if (inEntry) inAuthor = true
            "category" -> if (inEntry) {
              val label = parser.getAttributeValue(null, "label")?.trim().orEmpty()
              val term = parser.getAttributeValue(null, "term")?.trim().orEmpty()
              val cat = label.ifBlank { term }
              if (cat.isNotBlank() && cat !in entryCategories && entryCategories.size < 6) {
                entryCategories.add(cat)
              }
            }
            "link" -> {
              val rawHref = parser.getAttributeValue(null, "href").orEmpty()
              val rel = parser.getAttributeValue(null, "rel").orEmpty()
              val type = parser.getAttributeValue(null, "type").orEmpty()
              val title = parser.getAttributeValue(null, "title").orEmpty()
              val facetGroup = parser.getAttributeValue("http://opds-spec.org/2010/catalog", "facetGroup")
                ?: parser.getAttributeValue(null, "opds:facetGroup")
                ?: ""

              if (!inEntry && rel.equals("search", ignoreCase = true) && rawHref.contains("{searchTerms}")) {
                val safeTemplate = OpdsUrlPolicy.resolveTemplateUrl(baseUrl, rawHref, allowLoopbackHttp)
                if (safeTemplate != null && searchUrlTemplate == null) {
                  searchUrlTemplate = safeTemplate
                }
              } else {
                val safeHref = OpdsUrlPolicy.resolveSafeUrl(baseUrl, rawHref, allowLoopbackHttp)
                if (safeHref != null) {
                  val link = OpdsLink(href = safeHref, rel = rel, type = type)
                  if (inEntry) {
                    if (link.isAcquisition && link.formatLabel in SUPPORTED_FORMATS) {
                      entryAcqLinks.add(link)
                    } else if (entryNavLink == null && type.contains("atom+xml", ignoreCase = true)) {
                      entryNavLink = link
                    }
                  } else {
                    when {
                      rel.equals("next", ignoreCase = true) -> nextPageUrl = safeHref
                      rel.equals("previous", ignoreCase = true) || rel.equals("prev", ignoreCase = true) -> prevPageUrl = safeHref
                      rel.contains("facet", ignoreCase = true) -> {
                        if (title.isNotBlank() && facetLinks.size < 20) {
                          facetLinks.add(OpdsFacetLink(title = title.trim(), href = safeHref, group = facetGroup.trim()))
                        }
                      }
                    }
                  }
                }
              }
            }
          }
        }
        XmlPullParser.TEXT -> {
          textBuf.append(parser.text.orEmpty())
        }
        XmlPullParser.END_TAG -> {
          val name = parser.name.orEmpty().lowercase()
          val text = textBuf.toString().trim()
          textBuf.setLength(0)
          if (text.isNotEmpty()) {
            if (!inEntry) {
              if (name == "title" && feedTitle.isEmpty()) {
                feedTitle = text
              }
            } else {
              when {
                inAuthor && name == "name" -> {
                  entryAuthor = if (entryAuthor.isBlank()) text else "$entryAuthor, $text"
                }
                name == "id" -> if (entryId.isEmpty()) entryId = text
                name == "title" -> if (entryTitle.isEmpty()) entryTitle = text
                name == "language" -> if (entryLanguage.isEmpty()) entryLanguage = text
                name == "summary" || name == "content" -> {
                  if (entrySummary.length < 400) {
                    entrySummary = if (entrySummary.isBlank()) text else "$entrySummary $text"
                  }
                }
              }
            }
          }
          if (name == "author") inAuthor = false
          if (name == "entry" && inEntry) {
            inEntry = false
            val cleanTitle = entryTitle.trim()
            if (cleanTitle.isNotEmpty() && entries.size < MAX_ENTRIES && (entryAcqLinks.isNotEmpty() || entryNavLink != null)) {
              entries.add(
                OpdsEntry(
                  id = entryId.ifBlank { cleanTitle + entries.size },
                  title = cleanTitle,
                  author = entryAuthor.trim(),
                  summary = entrySummary.trim().take(280),
                  acquisitionLinks = entryAcqLinks.toList(),
                  navigationLink = entryNavLink,
                  categories = entryCategories.toList(),
                  language = entryLanguage.trim(),
                )
              )
            }
          }
        }
      }
      event = parser.next()
    }
    return OpdsFeed(
      title = feedTitle.ifBlank { "OPDS Catalog" },
      entries = entries,
      nextPageUrl = nextPageUrl,
      prevPageUrl = prevPageUrl,
      searchUrlTemplate = searchUrlTemplate,
      facetLinks = facetLinks,
    )
  }
}

/**
 * Read-only OPDS 1.2 network client with redirect validation, optional Basic Auth,
 * opt-in loopback HTTP support, and strict byte caps.
 */
class OpdsNetworkClient {
  private val publicClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .followRedirects(false)
    .followSslRedirects(false)
    .dns(object : okhttp3.Dns {
      override fun lookup(hostname: String): List<InetAddress> {
        val addresses = okhttp3.Dns.SYSTEM.lookup(hostname)
        OpdsUrlPolicy.verifyAddressesPublic(hostname, addresses)
        return addresses
      }
    })
    .build()

  private val loopbackClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .followRedirects(false)
    .followSslRedirects(false)
    .dns(object : okhttp3.Dns {
      override fun lookup(hostname: String): List<InetAddress> {
        val bare = hostname.removePrefix("[").removeSuffix("]").lowercase()
        val addresses = okhttp3.Dns.SYSTEM.lookup(hostname)
        if (bare != "localhost" && bare != "127.0.0.1" && bare != "::1") {
          OpdsUrlPolicy.verifyAddressesPublic(hostname, addresses)
        }
        return addresses
      }
    })
    .build()

  suspend fun fetchFeed(
    rawUrl: String,
    username: String = "",
    password: String = "",
    allowLoopbackHttp: Boolean = false,
  ): Result<Pair<OpdsFeed, Long>> = withContext(Dispatchers.IO) {
    runCatching {
      val out = java.io.ByteArrayOutputStream()
      val (finalUrl, size) = streamWithSafeRedirects(
        startUrl = rawUrl,
        maxBytes = MAX_FEED_BYTES,
        accept = "application/atom+xml, application/xml, text/xml",
        sink = out,
        username = username,
        password = password,
        allowLoopbackHttp = allowLoopbackHttp,
      )
      val xmlText = String(out.toByteArray(), Charsets.UTF_8)
      OpdsParser.parse(xmlText, finalUrl, allowLoopbackHttp) to size
    }
  }

  suspend fun downloadBookToFile(
    rawUrl: String,
    destFile: File,
    username: String = "",
    password: String = "",
    allowLoopbackHttp: Boolean = false,
  ): Result<Long> = withContext(Dispatchers.IO) {
    runCatching {
      var total = 0L
      try {
        destFile.outputStream().buffered().use { out ->
          val (_, written) = streamWithSafeRedirects(
            startUrl = rawUrl,
            maxBytes = MAX_BOOK_BYTES,
            accept = "application/epub+zip, application/pdf, application/x-fictionbook+xml, application/vnd.comicbook+zip, image/vnd.djvu, application/x-mobipocket-ebook, text/plain, */*",
            sink = out,
            username = username,
            password = password,
            allowLoopbackHttp = allowLoopbackHttp,
          )
          total = written
        }
        total
      } catch (t: Throwable) {
        destFile.delete()
        throw t
      }
    }
  }

  private fun streamWithSafeRedirects(
    startUrl: String,
    maxBytes: Long,
    accept: String,
    sink: java.io.OutputStream,
    username: String,
    password: String,
    allowLoopbackHttp: Boolean,
  ): Pair<String, Long> {
    var currentUrl = startUrl
    val activeClient = if (allowLoopbackHttp) loopbackClient else publicClient
    val authHeader = if (username.isNotBlank() || password.isNotBlank()) {
      Credentials.basic(username.trim(), password)
    } else null

    repeat(MAX_REDIRECTS + 1) {
      val uri = OpdsUrlPolicy.validateOpdsUrl(currentUrl, allowLoopbackHttp).getOrThrow()
      val request = Request.Builder()
        .url(uri.toString())
        .header("Accept", accept)
        .header("User-Agent", "ReaderEX-OPDS/1.0")
        .apply { if (authHeader != null) header("Authorization", authHeader) }
        .get()
        .build()

      activeClient.newCall(request).execute().use { resp ->
        if (resp.code in REDIRECT_CODES) {
          val location = resp.header("Location") ?: error("Redirect without Location header.")
          currentUrl = OpdsUrlPolicy.resolveSafeUrl(uri.toString(), location, allowLoopbackHttp)
            ?: error("Blocked unsafe redirect target.")
          return@use
        }
        if (!resp.isSuccessful) {
          error("Catalog returned HTTP ${resp.code}.")
        }
        val body = resp.body ?: error("Empty response body.")
        val declaredLen = body.contentLength()
        if (declaredLen > maxBytes) {
          error("File exceeds safe limit (${maxBytes / (1024 * 1024)} MB).")
        }
        body.byteStream().use { input ->
          val buf = ByteArray(8192)
          var total = 0L
          while (true) {
            val read = input.read(buf)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
              error("Download exceeded safe limit (${maxBytes / (1024 * 1024)} MB).")
            }
            sink.write(buf, 0, read)
          }
          sink.flush()
          return uri.toString() to total
        }
      }
    }
    error("Too many redirects.")
  }

  companion object {
    const val MAX_FEED_BYTES = 2L * 1024L * 1024L
    const val MAX_BOOK_BYTES = 50L * 1024L * 1024L
    private const val MAX_REDIRECTS = 3
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    val CURATED_PUBLIC_DOMAIN_FEEDS = listOf(
      "Standard Ebooks" to "https://standardebooks.org/feeds/opds",
      "Project Gutenberg" to "https://m.gutenberg.org/ebooks.opds/",
      "Feedbooks Public" to "https://catalog.feedbooks.com/publicdomain/browse/top.atom",
      "Internet Archive" to "https://bookserver.archive.org/",
      "Global Digital Library" to "https://api.digitallibrary.io/opds/v1.2/en",
      "Unglue.it" to "https://unglue.it/api/opds/",
      "Local Calibre / Kavita" to "http://127.0.0.1:8083/opds",
    )
  }
}
