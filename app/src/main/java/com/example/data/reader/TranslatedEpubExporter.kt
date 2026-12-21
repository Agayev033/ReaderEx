package com.example.data.reader

import com.example.data.db.ChapterTranslationEntity
import com.example.data.security.ArchiveSanitizer
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates standards-compliant EPUB 3 archives from translated chapters so users can
 * read translated books in any EPUB reader or re-import them back into Open Reader.
 */
object TranslatedEpubExporter {
  private const val MIMETYPE_CONTENT = "application/epub+zip"

  fun exportToBytes(
    bookTitle: String,
    author: String,
    targetLang: String,
    translatedChapters: List<ChapterTranslationEntity>,
  ): ByteArray {
    require(translatedChapters.isNotEmpty()) { "At least one translated chapter is required to export EPUB." }
    val sorted = translatedChapters.sortedBy { it.spineIndex }
    val lang = targetLang.trim().lowercase().ifBlank { "en" }.take(12)
    val safeTitle = "$bookTitle (${lang.uppercase()})"
    val bookUid = "urn:uuid:${UUID.nameUUIDFromBytes("$safeTitle|$author".toByteArray(Charsets.UTF_8))}"

    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
      // Per EPUB OCF 3.x spec, mimetype MUST be the very first entry and stored uncompressed.
      val mimeBytes = MIMETYPE_CONTENT.toByteArray(Charsets.US_ASCII)
      val crc = CRC32().apply { update(mimeBytes) }.value
      val mimeEntry = ZipEntry("mimetype").apply {
        method = ZipEntry.STORED
        size = mimeBytes.size.toLong()
        compressedSize = mimeBytes.size.toLong()
        this.crc = crc
      }
      zip.putNextEntry(mimeEntry)
      zip.write(mimeBytes)
      zip.closeEntry()

      writeUtf8Entry(zip, "META-INF/container.xml", buildContainerXml())
      writeUtf8Entry(zip, "OEBPS/styles.css", buildDefaultCss())
      writeUtf8Entry(zip, "OEBPS/content.opf", buildContentOpf(bookUid, safeTitle, author, lang, sorted))
      writeUtf8Entry(zip, "OEBPS/nav.xhtml", buildNavXhtml(safeTitle, lang, sorted))

      sorted.forEachIndexed { idx, ch ->
        val fileName = chapterFileName(idx)
        writeUtf8Entry(zip, "OEBPS/$fileName", buildChapterXhtml(ch.translatedTitle, ch.translatedText, lang))
      }
    }
    return out.toByteArray()
  }

  private fun chapterFileName(index: Int): String = "chapter_${"%03d".format(index + 1)}.xhtml"

  private fun writeUtf8Entry(zip: ZipOutputStream, name: String, content: String) {
    zip.putNextEntry(ZipEntry(name))
    zip.write(content.toByteArray(Charsets.UTF_8))
    zip.closeEntry()
  }

  private fun buildContainerXml(): String = """
    <?xml version="1.0" encoding="UTF-8"?>
    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
      <rootfiles>
        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
      </rootfiles>
    </container>
  """.trimIndent().trimStart()

  private fun buildDefaultCss(): String = """
    body { font-family: serif; line-height: 1.6; margin: 1.2em; }
    h1, h2 { line-height: 1.3; margin-bottom: 0.8em; }
    p { margin-top: 0; margin-bottom: 0.9em; }
  """.trimIndent()

  private fun buildContentOpf(
    uid: String,
    title: String,
    author: String,
    lang: String,
    chapters: List<ChapterTranslationEntity>,
  ): String {
    val manifestItems = buildString {
      appendLine("""    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""")
      appendLine("""    <item id="css" href="styles.css" media-type="text/css"/>""")
      chapters.indices.forEach { idx ->
        appendLine("""    <item id="ch_${idx + 1}" href="${chapterFileName(idx)}" media-type="application/xhtml+xml"/>""")
      }
    }.trimEnd()

    val spineItems = chapters.indices.joinToString("\n") { idx ->
      """    <itemref idref="ch_${idx + 1}"/>"""
    }

    val authorTag = if (author.isNotBlank()) {
      "    <dc:creator>${ArchiveSanitizer.escapeHtml(author)}</dc:creator>\n"
    } else ""

    return buildString {
      appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
      appendLine("""<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">""")
      appendLine("""  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">""")
      appendLine("""    <dc:identifier id="uid">${ArchiveSanitizer.escapeHtml(uid)}</dc:identifier>""")
      appendLine("""    <dc:title>${ArchiveSanitizer.escapeHtml(title)}</dc:title>""")
      append(authorTag)
      appendLine("""    <dc:language>${ArchiveSanitizer.escapeHtml(lang)}</dc:language>""")
      appendLine("""  </metadata>""")
      appendLine("""  <manifest>""")
      appendLine(manifestItems)
      appendLine("""  </manifest>""")
      appendLine("""  <spine>""")
      appendLine(spineItems)
      appendLine("""  </spine>""")
      append("""</package>""")
    }
  }

  private fun buildNavXhtml(
    title: String,
    lang: String,
    chapters: List<ChapterTranslationEntity>,
  ): String {
    val navLinks = chapters.mapIndexed { idx, ch ->
      """        <li><a href="${chapterFileName(idx)}">${ArchiveSanitizer.escapeHtml(ch.translatedTitle)}</a></li>"""
    }.joinToString("\n")

    return buildString {
      appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
      appendLine("""<!DOCTYPE html>""")
      appendLine("""<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="${ArchiveSanitizer.escapeHtml(lang)}">""")
      appendLine("""  <head>""")
      appendLine("""    <meta charset="utf-8"/>""")
      appendLine("""    <title>${ArchiveSanitizer.escapeHtml(title)}</title>""")
      appendLine("""  </head>""")
      appendLine("""  <body>""")
      appendLine("""    <nav epub:type="toc" id="toc">""")
      appendLine("""      <h1>Contents</h1>""")
      appendLine("""      <ol>""")
      appendLine(navLinks)
      appendLine("""      </ol>""")
      appendLine("""    </nav>""")
      appendLine("""  </body>""")
      append("""</html>""")
    }
  }

  private fun buildChapterXhtml(title: String, bodyText: String, lang: String): String {
    val safeBody = BookTranslationChunker.toSafeHtml(bodyText)
    return buildString {
      appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
      appendLine("""<!DOCTYPE html>""")
      appendLine("""<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="${ArchiveSanitizer.escapeHtml(lang)}">""")
      appendLine("""  <head>""")
      appendLine("""    <meta charset="utf-8"/>""")
      appendLine("""    <title>${ArchiveSanitizer.escapeHtml(title)}</title>""")
      appendLine("""    <link rel="stylesheet" type="text/css" href="styles.css"/>""")
      appendLine("""  </head>""")
      appendLine("""  <body>""")
      appendLine("""    <h1>${ArchiveSanitizer.escapeHtml(title)}</h1>""")
      appendLine("""    $safeBody""")
      appendLine("""  </body>""")
      append("""</html>""")
    }
  }
}
