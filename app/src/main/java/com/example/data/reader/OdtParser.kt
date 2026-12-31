package com.example.data.reader

import android.util.Xml
import com.example.data.security.ArchiveSanitizer
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader
import java.util.zip.ZipInputStream

/**
 * Pure Kotlin safe `.odt` (OpenDocument Text) parser extracting headings and paragraphs
 * from `content.xml` with strict entry size caps and XXE disabled.
 */
object OdtParser {
  private const val MAX_FILE_BYTES = 50L * 1024L * 1024L

  fun parse(file: File, fallbackTitle: String): ParsedBook {
    require(file.isFile && file.length() in 16L..MAX_FILE_BYTES) {
      "ODT file is empty or exceeds the 50 MB limit."
    }
    var contentXml: String? = null
    ZipInputStream(file.inputStream().buffered()).use { zip ->
      var entry = zip.nextEntry
      while (entry != null) {
        val name = entry.name.replace('\\', '/')
        require(!name.contains("..") && !name.startsWith("/")) { "Unsafe ODT archive entry path." }
        if (name == "content.xml") {
          contentXml = readBoundedUtf8(zip, ArchiveSanitizer.MAX_SINGLE_ENTRY_BYTES)
          break
        }
        zip.closeEntry()
        entry = zip.nextEntry
      }
    }
    val xml = contentXml ?: throw IllegalArgumentException("Invalid ODT: missing content.xml.")
    return parseContentXml(xml, fallbackTitle)
  }

  internal fun parseContentXml(xml: String, fallbackTitle: String): ParsedBook {
    val parser = Xml.newPullParser().apply {
      runCatching { setFeature("http://xmlpull.org/v1/features/process-namespaces", false) }
      runCatching { setFeature("http://xmlpull.org/v1/doc/features.html#process-docdecl", false) }
      setInput(StringReader(xml))
    }

    val sections = mutableListOf<Pair<String, MutableList<String>>>()
    var currentTitle = fallbackTitle
    var currentParas = mutableListOf<String>()

    var blockDepth = 0
    var currentIsHeading = false
    val buf = StringBuilder()

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      val localName = parser.name?.substringAfter(':') ?: ""
      when (event) {
        XmlPullParser.START_TAG -> {
          when (localName) {
            "h" -> {
              blockDepth++
              if (blockDepth == 1) {
                currentIsHeading = true
                buf.clear()
              }
            }
            "p" -> {
              blockDepth++
              if (blockDepth == 1) {
                currentIsHeading = false
                buf.clear()
              }
            }
            "line-break" -> if (blockDepth > 0) buf.append('\n')
            "tab" -> if (blockDepth > 0) buf.append(' ')
            "s" -> if (blockDepth > 0) buf.append(' ')
          }
        }
        XmlPullParser.TEXT -> if (blockDepth > 0) buf.append(parser.text.orEmpty())
        XmlPullParser.END_TAG -> {
          if (localName == "h" || localName == "p") {
            if (blockDepth == 1) {
              val text = buf.toString().trim()
              if (text.isNotEmpty()) {
                if (currentIsHeading && text.length <= 140) {
                  if (currentParas.isNotEmpty()) {
                    sections.add(currentTitle to currentParas)
                    currentParas = mutableListOf()
                  }
                  currentTitle = text
                } else {
                  currentParas.add(text)
                }
              }
            }
            blockDepth = (blockDepth - 1).coerceAtLeast(0)
          }
        }
      }
      event = parser.next()
    }
    if (currentParas.isNotEmpty()) sections.add(currentTitle to currentParas)

    val chapters = sections.mapIndexed { idx, (title, paras) ->
      val plain = paras.joinToString("\n\n")
      val html = paras.joinToString("\n") { p ->
        "<p>${ArchiveSanitizer.escapeHtml(p).replace("\n", "<br/>")}</p>"
      }
      val wc = plain.split(Regex("\\s+")).count { it.isNotBlank() }
      ParsedChapter(idx, title.ifBlank { "Section ${idx + 1}" }, html, plain, wc)
    }
    require(chapters.isNotEmpty()) { "ODT contains no readable text." }
    return ParsedBook(title = fallbackTitle, author = "", chapters = chapters)
  }

  private fun readBoundedUtf8(zip: ZipInputStream, maxBytes: Long): String {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    var total = 0L
    while (true) {
      val read = zip.read(buf)
      if (read <= 0) break
      total += read
      require(total <= maxBytes) { "ODT content.xml exceeds size limit." }
      out.write(buf, 0, read)
    }
    return String(out.toByteArray(), Charsets.UTF_8)
  }
}
