package com.example.data.reader

import com.example.data.security.ArchiveSanitizer
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.InflaterInputStream
import kotlin.math.min

/**
 * Pure Kotlin DjVu text-layer (`TXTa` / `TXTz` IFF chunk) parser.
 *
 * Extracts selectable text from DjVu files with an OCR text layer and builds chapters
 * from page groups. Image-only DjVu files fail with a descriptive error; page rasterization
 * is provided by [NativeDjvuBridge] when libdjvulibre is bundled.
 */
object DjvuParser {
  private const val MAX_FILE_BYTES = 80L * 1024L * 1024L
  private const val MAX_CHUNK_BYTES = 16L * 1024L * 1024L
  private const val MAX_TEXT_BYTES = 40L * 1024L * 1024L
  private const val PAGES_PER_CHAPTER = 8

  fun parse(file: File, fallbackTitle: String): ParsedBook {
    require(file.isFile && file.length() in 32L..MAX_FILE_BYTES) {
      "DjVu file is empty or exceeds the 80 MB limit."
    }
    return parseBytes(file.readBytes(), fallbackTitle)
  }

  internal fun parseBytes(raw: ByteArray, fallbackTitle: String): ParsedBook {
    require(raw.size in 32..MAX_FILE_BYTES) {
      "DjVu file is empty or exceeds the 80 MB limit."
    }
    require(String(raw, 0, min(8, raw.size), Charsets.US_ASCII) == "AT&TFORM") {
      "Invalid DjVu file signature."
    }
    val formType = String(raw, 12, min(4, raw.size - 12), Charsets.US_ASCII)
    require(formType == "DJVU" || formType == "DJVM") {
      "Unsupported DjVu FORM type ($formType)."
    }

    val pageTexts = mutableListOf<String>()
    var totalTextBytes = 0L
    if (formType == "DJVM") {
      var cursor = 16
      while (cursor + 8 <= raw.size) {
        val id = String(raw, cursor, 4, Charsets.US_ASCII)
        val len = readU32(raw, cursor + 4).toLong()
        val bodyStart = cursor + 8L
        require(len >= 0 && bodyStart + len <= raw.size) { "Corrupt DjVu MULTI-PAGE FORM chunk." }
        if (id == "FORM" && len >= 4 &&
          String(raw, bodyStart.toInt(), 4, Charsets.US_ASCII) == "DJVU"
        ) {
          totalTextBytes += collectPageText(
            raw,
            bodyStart.toInt() + 4,
            (bodyStart + len).toInt(),
            pageTexts,
          )
        }
        cursor = alignedNext(bodyStart, len)
      }
    } else {
      totalTextBytes += collectPageText(raw, 16, raw.size, pageTexts)
    }
    require(totalTextBytes <= MAX_TEXT_BYTES) { "DjVu text layer exceeds size limit." }
    val nonBlankPages = pageTexts.map { it.trim() }.filter { it.isNotBlank() }
    require(nonBlankPages.isNotEmpty()) {
      "Image-only DjVu file has no OCR text layer; install libdjvulibre for page rendering."
    }

    val title = fallbackTitle.ifBlank {
      nonBlankPages.first().lineSequence().firstOrNull { it.length in 3..140 }?.trim() ?: "DjVu Document"
    }
    val chapters = buildChapters(nonBlankPages)
    return ParsedBook(title = title, author = "", chapters = chapters)
  }

  private fun collectPageText(
    raw: ByteArray,
    start: Int,
    end: Int,
    out: MutableList<String>,
  ): Long {
    var cursor = start
    var bytes = 0L
    var pageText = ""
    while (cursor + 8 <= end) {
      val id = String(raw, cursor, 4, Charsets.US_ASCII)
      val len = readU32(raw, cursor + 4).toLong()
      val bodyStart = cursor + 8L
      require(len >= 0 && bodyStart + len <= end) { "Corrupt DjVu page chunk ($id)." }
      require(len <= MAX_CHUNK_BYTES) { "DjVu chunk $id exceeds 16 MB limit." }
      if (id == "TXTa" || id == "TXTz") {
        val payload = raw.copyOfRange(bodyStart.toInt(), (bodyStart + len).toInt())
        val decoded = if (id == "TXTz") inflate(payload) else payload
        val text = parseTextChunk(decoded)
        if (text.isNotBlank()) {
          pageText = if (pageText.isBlank()) text else "$pageText\n\n$text"
        }
        bytes += text.length.toLong()
      }
      cursor = alignedNext(bodyStart, len)
    }
    if (pageText.isNotBlank()) out.add(pageText)
    return bytes
  }

  private fun inflate(payload: ByteArray): ByteArray {
    return InflaterInputStream(ByteArrayInputStream(payload)).use { inp ->
      val out = ByteArrayOutputStreamBounded(MAX_CHUNK_BYTES.toInt())
      val buf = ByteArray(16 * 1024)
      while (true) {
        val n = inp.read(buf)
        if (n == -1) break
        out.write(buf, 0, n)
      }
      out.toByteArray()
    }
  }

  /**
   * Decodes DjVu TXTa payload. Supports both the 3-byte BE `text_size` + UTF-8 text layout
   * and the 4-byte BE `text_size` + little-endian word-position table + UTF-8 text layout.
   */
  private fun parseTextChunk(data: ByteArray): String {
    if (data.size < 4) return ""
    val size3 = ((data[0].toInt() and 0xFF) shl 16) or
      ((data[1].toInt() and 0xFF) shl 8) or (data[2].toInt() and 0xFF)
    if (size3 >= 1 && 3 + size3 <= data.size && data.size - (3 + size3) <= 1) {
      return cleanDjvuText(String(data, 3, size3, Charsets.UTF_8))
    }
    val textSize = readU32(data, 0).toInt()
    require(textSize in 1..data.size - 4) { "Corrupt DjVu text chunk length." }
    val limit = 4 + textSize
    var count = 0
    var lastPos = -1
    while (4 + 4 * (count + 1) <= limit) {
      val pos = readU32LE(data, 4 + 4 * count)
      val textLen = textSize - 4 * (count + 1)
      if (pos < lastPos || pos > textLen) break
      lastPos = pos
      count++
    }
    val textStart = 4 + 4 * count
    val textEnd = min(limit, data.size)
    if (textStart >= textEnd) return ""
    return cleanDjvuText(String(data, textStart, textEnd - textStart, Charsets.UTF_8))
  }

  private fun cleanDjvuText(raw: String): String =
    raw.replace('\u0000', ' ').replace(Regex("[ \\t]+"), " ").trim()

  private fun buildChapters(pages: List<String>): List<ParsedChapter> {
    val out = mutableListOf<ParsedChapter>()
    for ((start, _) in pages.withIndex().filter { it.index % PAGES_PER_CHAPTER == 0 }) {
      val slice = pages.drop(start).take(PAGES_PER_CHAPTER)
      val cleanPages = slice.map { p ->
        p.split(Regex("\\n\\s*\\n"))
          .map { it.replace(Regex("\\s+"), " ").trim() }
          .filter { it.isNotEmpty() }
      }
      val heading = cleanPages.first().firstOrNull { it.length in 3..120 && !it.endsWith(".") }
      val title = heading ?: "Pages ${start + 1}–${start + slice.size}"
      val html = buildString {
        append("<h2>").append(ArchiveSanitizer.escapeHtml(title)).append("</h2>\n")
        cleanPages.forEach { paras ->
          paras.forEach { append("<p>").append(ArchiveSanitizer.escapeHtml(it)).append("</p>\n") }
        }
      }.trim()
      val plain = cleanPages.flatten().joinToString("\n\n")
      out.add(
        ParsedChapter(
          spineIndex = out.size,
          title = title,
          sanitizedHtml = html,
          plainText = plain,
          wordCount = plain.split(Regex("\\s+")).count { it.isNotBlank() },
        )
      )
    }
    return out
  }

  private fun alignedNext(bodyStart: Long, length: Long): Int =
    (bodyStart + length + (length and 1L)).toInt()

  private fun readU32(bytes: ByteArray, offset: Int): Long =
    ByteBuffer.wrap(bytes, offset, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL

  private fun readU32LE(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or
      ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
      ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
      ((bytes[offset + 3].toInt() and 0xFF) shl 24)

  private class ByteArrayOutputStreamBounded(private val maxBytes: Int) {
    private val out = java.io.ByteArrayOutputStream()
    fun write(buf: ByteArray, off: Int, len: Int) {
      require(out.size() + len <= maxBytes) { "DjVu compressed text exceeds 16 MB limit." }
      out.write(buf, off, len)
    }
    fun toByteArray(): ByteArray = out.toByteArray()
  }
}
