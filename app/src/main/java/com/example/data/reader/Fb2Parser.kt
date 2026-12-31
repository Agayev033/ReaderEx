package com.example.data.reader

import com.example.data.security.ArchiveSanitizer
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader

/**
 * Pure Kotlin FictionBook 2 (.fb2) XML parser extracting metadata, sections, escaped HTML, and plain text.
 * Disables external entities implicitly by using XmlPullParser without DTD expansion.
 */
object Fb2Parser {
  fun parse(fb2File: File, fallbackTitle: String): ParsedBook {
    require(fb2File.length() <= ArchiveSanitizer.MAX_SINGLE_ENTRY_BYTES) { "FB2 file exceeds size limit." }
    val xml = fb2File.readText(Charsets.UTF_8)
    require(xml.length <= ArchiveSanitizer.MAX_SINGLE_ENTRY_BYTES) { "FB2 file exceeds size limit." }
    return parseXml(xml, fallbackTitle)
  }

  internal fun parseXml(xml: String, fallbackTitle: String): ParsedBook {
    val factory = XmlPullParserFactory.newInstance().apply {
      isNamespaceAware = false
      runCatching { setFeature("http://xmlpull.org/v1/doc/features.html#process-docdecl", false) }
    }
    val parser = factory.newPullParser().apply {
      setInput(StringReader(xml))
    }

    var inTitleInfo = false
    var inAuthor = false
    var inBookTitle = false
    var inFirstName = false
    var inLastName = false
    var inBody = false
    var bodyIndex = 0
    var sectionDepth = 0
    var inSectionTitle = false
    var inParagraph = false

    var bookTitle = ""
    val curBookTitle = StringBuilder()
    val authors = mutableListOf<String>()
    var curFirst = ""
    var curLast = ""

    val chapters = mutableListOf<ParsedChapter>()
    var curSectionTitle = StringBuilder()
    var curSectionParagraphs = mutableListOf<String>()
    var curParagraph = StringBuilder()

    fun flushSection() {
      if (curSectionParagraphs.isEmpty()) return
      val heading = curSectionTitle.toString().trim().ifBlank { "Chapter ${chapters.size + 1}" }
      val plain = curSectionParagraphs.joinToString("\n\n").trim()
      if (plain.isNotBlank()) {
        val html = buildString {
          append("<h2>").append(ArchiveSanitizer.escapeHtml(heading)).append("</h2>\n")
          curSectionParagraphs.forEach { p ->
            append("<p>").append(ArchiveSanitizer.escapeHtml(p)).append("</p>\n")
          }
        }.trim()
        val wc = plain.split(Regex("\\s+")).count { it.isNotBlank() }
        chapters.add(
          ParsedChapter(
            spineIndex = chapters.size,
            title = heading,
            sanitizedHtml = html,
            plainText = plain,
            wordCount = wc,
          )
        )
      }
      curSectionTitle = StringBuilder()
      curSectionParagraphs = mutableListOf()
    }

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      when (event) {
        XmlPullParser.START_TAG -> {
          when (parser.name.lowercase()) {
            "title-info" -> inTitleInfo = true
            "author" -> if (inTitleInfo) {
              inAuthor = true
              curFirst = ""
              curLast = ""
            }
            "book-title" -> if (inTitleInfo) {
              inBookTitle = true
              curBookTitle.setLength(0)
            }
            "first-name" -> if (inAuthor) inFirstName = true
            "last-name" -> if (inAuthor) inLastName = true
            "body" -> {
              // Skip notes body if main body already yielded chapters
              bodyIndex++
              if (bodyIndex == 1) inBody = true
            }
            "section" -> if (inBody) {
              if (sectionDepth >= 1 && curSectionParagraphs.isNotEmpty()) {
                flushSection()
              }
              sectionDepth++
            }
            "title" -> if (inBody && sectionDepth >= 1) inSectionTitle = true
            "p", "v" -> if (inBody) {
              inParagraph = true
              curParagraph = StringBuilder()
            }
          }
        }
        XmlPullParser.TEXT -> {
          val text = parser.text.orEmpty()
          if (inBookTitle && bookTitle.isBlank()) curBookTitle.append(text)
          if (inFirstName) curFirst += text
          if (inLastName) curLast += text
          if (inBody && inParagraph) {
            curParagraph.append(text)
          } else if (inBody && inSectionTitle) {
            curSectionTitle.append(text)
          }
        }
        XmlPullParser.END_TAG -> {
          when (parser.name.lowercase()) {
            "title-info" -> inTitleInfo = false
            "author" -> if (inAuthor) {
              val full = listOf(curFirst.trim(), curLast.trim()).filter { it.isNotEmpty() }.joinToString(" ")
              if (full.isNotEmpty()) authors.add(full)
              inAuthor = false
            }
            "book-title" -> if (inBookTitle) {
              if (bookTitle.isBlank()) {
                bookTitle = curBookTitle.toString().replace(Regex("\\s+"), " ").trim()
              }
              inBookTitle = false
            }
            "first-name" -> inFirstName = false
            "last-name" -> inLastName = false
            "title" -> if (inSectionTitle) {
              if (curSectionTitle.isNotEmpty()) curSectionTitle.append(" ")
              inSectionTitle = false
            }
            "p", "v" -> if (inParagraph) {
              val line = curParagraph.toString().replace(Regex("\\s+"), " ").trim()
              if (line.isNotEmpty()) {
                if (inSectionTitle) {
                  if (curSectionTitle.isNotEmpty()) curSectionTitle.append(" ")
                  curSectionTitle.append(line)
                } else {
                  curSectionParagraphs.add(line)
                }
              }
              inParagraph = false
            }
            "section" -> if (inBody) {
              if (curSectionParagraphs.isNotEmpty()) flushSection()
              sectionDepth = (sectionDepth - 1).coerceAtLeast(0)
            }
            "body" -> if (inBody) {
              if (curSectionParagraphs.isNotEmpty()) flushSection()
              inBody = false
            }
          }
        }
      }
      event = parser.next()
    }

    if (chapters.isEmpty()) {
      throw IllegalArgumentException("Invalid or empty FB2 book (no readable text sections).")
    }

    return ParsedBook(
      title = bookTitle.ifBlank { fallbackTitle },
      author = authors.distinct().joinToString(", "),
      chapters = chapters,
    )
  }
}
