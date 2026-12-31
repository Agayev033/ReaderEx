package com.example.data.reader

import com.example.data.security.ArchiveSanitizer
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader
import java.util.zip.ZipFile

data class ParsedChapter(
  val spineIndex: Int,
  val title: String,
  val sanitizedHtml: String,
  val plainText: String,
  val wordCount: Int,
)

data class ParsedBook(
  val title: String,
  val author: String,
  val chapters: List<ParsedChapter>,
)

/**
 * Pure Kotlin EPUB 2/3 parser enforcing Zip-Slip and decompression limits via [ArchiveSanitizer].
 */
object EpubParser {
  fun parse(epubFile: File, fallbackTitle: String): ParsedBook {
    ZipFile(epubFile).use { zip ->
      val entryCount = zip.size()
      require(entryCount <= ArchiveSanitizer.MAX_ENTRY_COUNT) {
        "EPUB contains too many entries ($entryCount)"
      }
      var totalBytes = 0L

      fun readEntryText(entryPath: String): String? {
        val normalized = entryPath.removePrefix("/").replace('\\', '/')
        val entry = zip.getEntry(normalized)
          ?: zip.entries().asSequence().firstOrNull { it.name.equals(normalized, ignoreCase = true) }
          ?: return null
        val bytes = zip.getInputStream(entry).use { input ->
          val buffer = ByteArray(8192)
          val out = java.io.ByteArrayOutputStream()
          var read: Int
          while (input.read(buffer).also { read = it } != -1) {
            if (out.size().toLong() + read > ArchiveSanitizer.MAX_SINGLE_ENTRY_BYTES) {
              throw IllegalArgumentException("EPUB entry exceeds size limit: ${entry.name}")
            }
            totalBytes += read
            if (totalBytes > ArchiveSanitizer.MAX_TOTAL_UNCOMPRESSED_BYTES) {
              throw IllegalArgumentException("EPUB exceeds safe uncompressed limit")
            }
            out.write(buffer, 0, read)
          }
          out.toByteArray()
        }
        return String(bytes, Charsets.UTF_8)
      }

      val containerXml = readEntryText("META-INF/container.xml")
        ?: throw IllegalArgumentException("Invalid EPUB: missing META-INF/container.xml")
      val opfPath = extractOpfPath(containerXml)
        ?: throw IllegalArgumentException("Invalid EPUB: missing rootfile full-path")
      val opfDir = opfPath.substringBeforeLast('/', "")
      val opfXml = readEntryText(opfPath)
        ?: throw IllegalArgumentException("Invalid EPUB: missing OPF manifest at $opfPath")

      val opfData = parseOpf(opfXml)
      val chapters = mutableListOf<ParsedChapter>()
      opfData.spineIds.forEachIndexed { idx, idRef ->
        val href = opfData.manifest[idRef] ?: return@forEachIndexed
        val resolved = resolveRelative(opfDir, href.substringBefore('#'))
        val rawHtml = readEntryText(resolved) ?: return@forEachIndexed
        val sanitized = ArchiveSanitizer.sanitizeHtml(rawHtml)
        val plain = ArchiveSanitizer.htmlToPlainText(rawHtml)
        if (plain.isNotBlank()) {
          val heading = extractHeading(sanitized) ?: "Chapter ${chapters.size + 1}"
          val wc = plain.split(Regex("\\s+")).count { it.isNotBlank() }
          chapters.add(
            ParsedChapter(
              spineIndex = chapters.size,
              title = heading.take(90),
              sanitizedHtml = sanitized,
              plainText = plain,
              wordCount = wc,
            )
          )
        }
      }

      require(chapters.isNotEmpty()) { "EPUB contains no readable text chapters" }
      return ParsedBook(
        title = opfData.title.ifBlank { fallbackTitle },
        author = opfData.author,
        chapters = chapters,
      )
    }
  }

  private fun newParser(xml: String): XmlPullParser {
    val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
    return factory.newPullParser().apply { setInput(StringReader(xml)) }
  }

  private fun extractOpfPath(containerXml: String): String? {
    val parser = newParser(containerXml)
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      if (event == XmlPullParser.START_TAG && parser.name == "rootfile") {
        val fullPath = parser.getAttributeValue(null, "full-path")
        if (!fullPath.isNullOrBlank()) return fullPath
      }
      event = parser.next()
    }
    return null
  }

  private data class OpfData(
    val title: String,
    val author: String,
    val manifest: Map<String, String>,
    val spineIds: List<String>,
  )

  private fun parseOpf(opfXml: String): OpfData {
    val parser = newParser(opfXml)
    var title = ""
    var author = ""
    val manifest = mutableMapOf<String, String>()
    val spine = mutableListOf<String>()
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      if (event == XmlPullParser.START_TAG) {
        when (parser.name.lowercase()) {
          "title" -> if (title.isBlank()) title = parser.nextText().trim()
          "creator" -> if (author.isBlank()) author = parser.nextText().trim()
          "item" -> {
            val id = parser.getAttributeValue(null, "id")
            val href = parser.getAttributeValue(null, "href")
            val mediaType = parser.getAttributeValue(null, "media-type") ?: ""
            if (!id.isNullOrBlank() && !href.isNullOrBlank() &&
              (mediaType.contains("html") || mediaType.contains("xml") || mediaType.isBlank())
            ) {
              manifest[id] = java.net.URLDecoder.decode(href.replace("+", "%2B"), "UTF-8")
            }
          }
          "itemref" -> {
            val idRef = parser.getAttributeValue(null, "idref")
            if (!idRef.isNullOrBlank()) spine.add(idRef)
          }
        }
      }
      event = parser.next()
    }
    return OpfData(title, author, manifest, spine)
  }

  private fun resolveRelative(baseDir: String, href: String): String {
    if (baseDir.isBlank()) return href.removePrefix("/")
    val parts = "$baseDir/$href".split('/').toMutableList()
    val out = ArrayDeque<String>()
    for (p in parts) {
      when {
        p.isEmpty() || p == "." -> {}
        p == ".." -> if (out.isNotEmpty()) out.removeLast()
        else -> out.addLast(p)
      }
    }
    return out.joinToString("/")
  }

  private fun extractHeading(html: String): String? {
    val match = Regex("(?is)<h[1-3][^>]*>(.*?)</h[1-3]>").find(html) ?: return null
    return ArchiveSanitizer.htmlToPlainText(match.groupValues[1]).takeIf { it.isNotBlank() }
  }
}
