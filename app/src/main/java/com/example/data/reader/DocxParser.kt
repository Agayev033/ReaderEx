package com.example.data.reader

import android.util.Xml
import com.example.data.security.ArchiveSanitizer
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader
import java.util.zip.ZipInputStream

/**
 * Pure Kotlin safe `.docx` (OOXML) parser extracting paragraphs and heading-delimited chapters
 * from `word/document.xml` with strict entry size caps and XXE disabled.
 */
object DocxParser {
  private const val MAX_FILE_BYTES = 50L * 1024L * 1024L

  fun parse(file: File, fallbackTitle: String): ParsedBook {
    require(file.isFile && file.length() in 16L..MAX_FILE_BYTES) {
      "DOCX file is empty or exceeds the 50 MB limit."
    }
    var documentXml: String? = null
    ZipInputStream(file.inputStream().buffered()).use { zip ->
      var entry = zip.nextEntry
      while (entry != null) {
        val name = entry.name.replace('\\', '/')
        require(!name.contains("..") && !name.startsWith("/")) { "Unsafe DOCX archive entry path." }
        if (name == "word/document.xml") {
          documentXml = readBoundedUtf8(zip, ArchiveSanitizer.MAX_SINGLE_ENTRY_BYTES)
          break
        }
        zip.closeEntry()
        entry = zip.nextEntry
      }
    }
    val xml = documentXml ?: throw IllegalArgumentException("Invalid DOCX: missing word/document.xml.")
    return parseDocumentXml(xml, fallbackTitle)
  }

  internal fun parseDocumentXml(xml: String, fallbackTitle: String): ParsedBook {
    val parser = Xml.newPullParser().apply {
      runCatching { setFeature("http://xmlpull.org/v1/features/process-namespaces", false) }
      runCatching { setFeature("http://xmlpull.org/v1/doc/features.html#process-docdecl", false) }
      setInput(StringReader(xml))
    }

    val sections = mutableListOf<Pair<String, MutableList<String>>>()
    var currentTitle = fallbackTitle
    var currentParas = mutableListOf<String>()

    var inParagraph = false
    var inText = false
    var isHeading = false
    val paraBuf = StringBuilder()

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      val localName = parser.name?.substringAfter(':') ?: ""
      when (event) {
        XmlPullParser.START_TAG -> {
          when (localName) {
            "p" -> {
              inParagraph = true
              isHeading = false
              paraBuf.clear()
            }
            "pStyle" -> if (inParagraph) {
              val style = parser.getAttributeValue(null, "val")
                ?: parser.getAttributeValue(null, "w:val")
                ?: (0 until parser.attributeCount).firstNotNullOfOrNull { idx ->
                  if (parser.getAttributeName(idx)?.substringAfter(':') == "val") parser.getAttributeValue(idx) else null
                }
                .orEmpty()
              if (style.contains("Heading", ignoreCase = true) || style.equals("Title", ignoreCase = true)) {
                isHeading = true
              }
            }
            "t" -> if (inParagraph) inText = true
            "tab" -> if (inParagraph) paraBuf.append(' ')
            "br" -> if (inParagraph) paraBuf.append('\n')
          }
        }
        XmlPullParser.TEXT -> if (inText) paraBuf.append(parser.text.orEmpty())
        XmlPullParser.END_TAG -> {
          when (localName) {
            "t" -> inText = false
            "p" -> {
              val text = paraBuf.toString().trim()
              if (text.isNotEmpty()) {
                if (isHeading && text.length <= 140) {
                  if (currentParas.isNotEmpty()) {
                    sections.add(currentTitle to currentParas)
                    currentParas = mutableListOf()
                  }
                  currentTitle = text
                } else {
                  currentParas.add(text)
                }
              }
              inParagraph = false
              inText = false
            }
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
    require(chapters.isNotEmpty()) { "DOCX contains no readable text." }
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
      require(total <= maxBytes) { "DOCX document.xml exceeds size limit." }
      out.write(buf, 0, read)
    }
    return String(out.toByteArray(), Charsets.UTF_8)
  }
}
