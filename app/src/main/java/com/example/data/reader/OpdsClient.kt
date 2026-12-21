package com.example.data.reader

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.StringReader
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit

data class OpdsLink(
  val href: String,
  val rel: String,
  val type: String,
) {
  val isAcquisition: Boolean
    get() = rel.startsWith("http://opds-spec.org/acquisition") ||
      type.contains("epub", ignoreCase = true) ||
      type.contains("pdf", ignoreCase = true)

  val formatLabel: String
    get() = when {
      type.contains("epub", ignoreCase = true) || href.endsWith(".epub", ignoreCase = true) -> "EPUB"
      type.contains("pdf", ignoreCase = true) || href.endsWith(".pdf", ignoreCase = true) -> "PDF"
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
)

data class OpdsFeed(
  val title: String,
  val entries: List<OpdsEntry>,
  val nextPageUrl: String? = null,
)

/**
 * URL validation helper ensuring OPDS 1.2 requests stay strictly on public HTTPS endpoints
 * and never follow links into local/private network services or dangerous schemes.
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

  fun resolveSafeUrl(baseUrl: String, relativeOrAbsolute: String): String? {
    val trimmed = relativeOrAbsolute.trim()
    if (trimmed.isEmpty()) return null
    val resolved = runCatching { URI(baseUrl).resolve(trimmed).toString() }.getOrNull() ?: return null
    return validatePublicHttpsUrl(resolved).getOrNull()?.toString()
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
        // Block 100.64.0.0/10 (CGNAT) and 0.0.0.0/8
        b0 == 0 || (b0 == 100 && b1 in 64..127)
      }
      is Inet6Address -> {
        val b0 = addr.address[0].toInt() and 0xFF
        // Block Unique Local Addresses fc00::/7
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

  fun parse(xmlText: String, baseUrl: String): OpdsFeed {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    runCatching { parser.setFeature("http://xmlpull.org/v1/doc/features.html#process-docdecl", false) }
    parser.setInput(StringReader(xmlText))

    var feedTitle = "OPDS Catalog"
    var nextPageUrl: String? = null
    val entries = mutableListOf<OpdsEntry>()

    var inEntry = false
    var inAuthor = false
    var currentTag = ""
    var entryId = ""
    var entryTitle = ""
    var entryAuthor = ""
    var entrySummary = ""
    val entryAcqLinks = mutableListOf<OpdsLink>()
    var entryNavLink: OpdsLink? = null

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      when (event) {
        XmlPullParser.START_TAG -> {
          currentTag = parser.name.orEmpty().lowercase()
          when (currentTag) {
            "entry" -> {
              inEntry = true
              entryId = ""
              entryTitle = ""
              entryAuthor = ""
              entrySummary = ""
              entryAcqLinks.clear()
              entryNavLink = null
            }
            "author" -> if (inEntry) inAuthor = true
            "link" -> {
              val rawHref = parser.getAttributeValue(null, "href").orEmpty()
              val rel = parser.getAttributeValue(null, "rel").orEmpty()
              val type = parser.getAttributeValue(null, "type").orEmpty()
              val safeHref = OpdsUrlPolicy.resolveSafeUrl(baseUrl, rawHref)
              if (safeHref != null) {
                val link = OpdsLink(href = safeHref, rel = rel, type = type)
                if (inEntry) {
                  if (link.isAcquisition && (link.formatLabel == "EPUB" || link.formatLabel == "PDF" || link.formatLabel == "TXT")) {
                    entryAcqLinks.add(link)
                  } else if (entryNavLink == null && type.contains("atom+xml", ignoreCase = true)) {
                    entryNavLink = link
                  }
                } else if (rel.equals("next", ignoreCase = true)) {
                  nextPageUrl = safeHref
                }
              }
            }
          }
        }
        XmlPullParser.TEXT -> {
          val text = parser.text.orEmpty().trim()
          if (text.isNotEmpty()) {
            if (!inEntry) {
              if (currentTag == "title" && feedTitle == "OPDS Catalog") {
                feedTitle = text
              }
            } else {
              when {
                inAuthor && currentTag == "name" -> {
                  entryAuthor = if (entryAuthor.isBlank()) text else "$entryAuthor, $text"
                }
                currentTag == "id" -> entryId += text
                currentTag == "title" -> entryTitle += text
                currentTag == "summary" || currentTag == "content" -> {
                  if (entrySummary.length < 400) {
                    entrySummary = if (entrySummary.isBlank()) text else "$entrySummary $text"
                  }
                }
              }
            }
          }
        }
        XmlPullParser.END_TAG -> {
          val name = parser.name.orEmpty().lowercase()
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
                )
              )
            }
          }
          currentTag = ""
        }
      }
      event = parser.next()
    }
    return OpdsFeed(title = feedTitle, entries = entries, nextPageUrl = nextPageUrl)
  }
}

/**
 * Read-only HTTPS OPDS 1.2 network client with redirect validation and strict byte caps.
 */
class OpdsNetworkClient {
  private val client = OkHttpClient.Builder()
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

  suspend fun fetchFeed(rawUrl: String): Result<Pair<OpdsFeed, Long>> = withContext(Dispatchers.IO) {
    runCatching {
      val bodyBytes = fetchBytesWithSafeRedirects(rawUrl, MAX_FEED_BYTES, "application/atom+xml, application/xml, text/xml")
      val xmlText = String(bodyBytes, Charsets.UTF_8)
      OpdsParser.parse(xmlText, rawUrl) to bodyBytes.size.toLong()
    }
  }

  suspend fun downloadBookToFile(rawUrl: String, destFile: File): Result<Long> = withContext(Dispatchers.IO) {
    runCatching {
      val bytes = fetchBytesWithSafeRedirects(rawUrl, MAX_BOOK_BYTES, "application/epub+zip, application/pdf, text/plain, */*")
      destFile.writeBytes(bytes)
      bytes.size.toLong()
    }
  }

  private fun fetchBytesWithSafeRedirects(startUrl: String, maxBytes: Long, accept: String): ByteArray {
    var currentUrl = startUrl
    repeat(MAX_REDIRECTS + 1) {
      val uri = OpdsUrlPolicy.validatePublicHttpsUrl(currentUrl).getOrThrow()
      val request = Request.Builder()
        .url(uri.toString())
        .header("Accept", accept)
        .header("User-Agent", "OpenReader-OPDS/1.0")
        .get()
        .build()

      client.newCall(request).execute().use { resp ->
        if (resp.code in 301..308) {
          val location = resp.header("Location") ?: error("Redirect without Location header.")
          currentUrl = OpdsUrlPolicy.resolveSafeUrl(uri.toString(), location)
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
          val out = java.io.ByteArrayOutputStream()
          val buf = ByteArray(8192)
          var total = 0L
          while (true) {
            val read = input.read(buf)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
              error("Download exceeded safe limit (${maxBytes / (1024 * 1024)} MB).")
            }
            out.write(buf, 0, read)
          }
          return out.toByteArray()
        }
      }
    }
    error("Too many redirects.")
  }

  companion object {
    const val MAX_FEED_BYTES = 2L * 1024L * 1024L
    const val MAX_BOOK_BYTES = 50L * 1024L * 1024L
    private const val MAX_REDIRECTS = 3

    val CURATED_PUBLIC_DOMAIN_FEEDS = listOf(
      "Standard Ebooks" to "https://standardebooks.org/feeds/opds",
      "Project Gutenberg" to "https://m.gutenberg.org/ebooks.opds/",
    )
  }
}
