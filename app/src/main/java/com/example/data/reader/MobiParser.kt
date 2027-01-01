package com.example.data.reader

import com.example.data.security.ArchiveSanitizer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import kotlin.math.min

/**
 * Pure Kotlin MOBI / AZW3 (KF8) parser.
 *
 * Reads the Palm database record directory, MOBI/EXTH metadata (full title, author),
 * and decompresses PalmDOC LZ77 text records or decodes KF8 XHTML records. Produces
 * [ParsedBook] chapters using the shared [ArchiveSanitizer] HTML safeguards.
 */
object MobiParser {
  private const val MAX_FILE_BYTES = 60L * 1024L * 1024L
  private const val MAX_DECOMPRESSED_BYTES = ArchiveSanitizer.MAX_TOTAL_UNCOMPRESSED_BYTES
  private const val MAX_RECORDS = 8_000
  private const val CHAPTER_WORD_TARGET = 3_500

  private val CP1252: Charset = Charset.forName("windows-1252")
  private val UTF_16BE: Charset = Charset.forName("UTF-16BE")
  private val UTF_16LE: Charset = Charset.forName("UTF-16LE")

  fun parse(file: File, fallbackTitle: String): ParsedBook {
    require(file.isFile && file.length() in 128L..MAX_FILE_BYTES) {
      "MOBI/AZW3 file is empty or exceeds the 60 MB limit."
    }
    return parseBytes(file.readBytes(), fallbackTitle)
  }

  internal fun parseBytes(bytes: ByteArray, fallbackTitle: String): ParsedBook {
    require(bytes.size in 128..MAX_FILE_BYTES) {
      "MOBI/AZW3 file is empty or exceeds the 60 MB limit."
    }
    val recordCount = readU16(bytes, 76)
    require(recordCount in 2..MAX_RECORDS) { "Invalid MOBI/AZW3 Palm database record count ($recordCount)." }
    val dbName = String(bytes, 0, 31, CP1252).trim('\u0000', ' ')

    val offsets = LongArray(recordCount)
    val lengths = LongArray(recordCount)
    for (i in 0 until recordCount) {
      val entryPos = 78 + i * 8
      require(entryPos + 8 <= bytes.size) { "Corrupt MOBI/AZW3 record directory." }
      offsets[i] = readU32(bytes, entryPos)
    }
    for (i in 0 until recordCount) {
      val end = if (i + 1 < recordCount) offsets[i + 1] else bytes.size.toLong()
      lengths[i] = (end - offsets[i]).coerceAtLeast(0L)
    }
    require(offsets[0] + lengths[0] <= bytes.size) { "Corrupt MOBI/AZW3 Palm record directory." }

    val pdbRecord0 = readSlice(bytes, offsets[0], min(lengths[0], 4L * 1024L * 1024L))
    require(pdbRecord0.size >= 16) { "Corrupt MOBI/AZW3 PalmDOC header." }
    val compression = readU16(pdbRecord0, 0)
    val textRecordCount = readU16(pdbRecord0, 8).coerceAtMost(recordCount - 1)

    var title = dbName
    var author = ""
    var encoding = 1252
    var exthFlags = 0L
    if (pdbRecord0.size >= 20 && String(pdbRecord0, 16, min(4, pdbRecord0.size - 16), Charsets.US_ASCII) == "MOBI") {
      val mobiHeaderLength = readU32(pdbRecord0, 20).toInt()
      require(mobiHeaderLength in 24..pdbRecord0.size - 16) { "Corrupt MOBI/AZW3 header length." }
      encoding = readU32(pdbRecord0, 28).toInt()
      if (mobiHeaderLength >= 92) {
        val fullNameOffset = readU32(pdbRecord0, 84).toInt()
        val fullNameLength = readU32(pdbRecord0, 88).toInt()
        if (fullNameOffset >= 0 && fullNameLength > 0 && 16 + fullNameOffset + fullNameLength <= pdbRecord0.size) {
          val fullName = decodeText(pdbRecord0, 16 + fullNameOffset, fullNameLength, encoding)
          if (fullName.isNotBlank()) title = fullName
        }
      }
      if (mobiHeaderLength >= 132) exthFlags = readU32(pdbRecord0, 128)

      if ((exthFlags and 0x40L) != 0L) {
        val exthStart = 16 + mobiHeaderLength
        if (exthStart + 12 <= pdbRecord0.size &&
          String(pdbRecord0, exthStart, 4, Charsets.US_ASCII) == "EXTH"
        ) {
          val exthLength = readU32(pdbRecord0, exthStart + 4).toInt()
          val recordTotal = readU32(pdbRecord0, exthStart + 8).toInt()
          require(exthLength in 12..pdbRecord0.size - exthStart) { "Corrupt MOBI/AZW3 EXTH header." }
          var cursor = exthStart + 12
          for (i in 0 until recordTotal) {
            if (cursor + 8 > exthStart + exthLength) break
            val type = readU32(pdbRecord0, cursor)
            val recLen = readU32(pdbRecord0, cursor + 4).toInt()
            if (recLen < 8 || cursor + recLen > exthStart + exthLength) break
            val dataLen = recLen - 8
            val data = decodeText(pdbRecord0, cursor + 8, dataLen, encoding).trim()
            when (type) {
              100L, 503L -> if (data.isNotBlank()) title = data
              101L -> if (data.isNotBlank()) author = data
            }
            cursor += recLen
          }
        }
      }
    }

    require(compression != 2) {
      "HUFF/CDIC-compressed MOBI is not supported; export as AZW3/KF8 or uncompressed MOBI."
    }
    require(compression == 0 || compression == 1 || compression == 17480) {
      "Unsupported MOBI/AZW3 compression type ($compression)."
    }

    val rawBuilder = StringBuilder(64 * 1024)
    var totalBytes = 0L
    for (i in 1..textRecordCount) {
      if (i >= recordCount) break
      val rec = readSlice(bytes, offsets[i], min(lengths[i], MAX_DECOMPRESSED_BYTES - totalBytes))
      require(rec.isNotEmpty()) { "MOBI/AZW3 text record $i is empty." }
      totalBytes += rec.size
      require(totalBytes <= MAX_DECOMPRESSED_BYTES) { "MOBI/AZW3 decompressed text exceeds limit." }
      val chunk = when (compression) {
        17480 -> decodeText(rec, 0, rec.size, encoding)
        0 -> decodeText(rec, 0, rec.size, encoding)
        else -> {
          val inflated = decodePalmDoc(rec)
          decodeText(inflated, 0, inflated.size, encoding)
        }
      }
      rawBuilder.append(chunk)
    }
    val rawHtml = rawBuilder.toString()
    require(rawHtml.isNotBlank()) { "MOBI/AZW3 contains no readable text." }
    val chapters = buildChapters(rawHtml)
    require(chapters.isNotEmpty()) { "MOBI/AZW3 contains no readable chapters." }
    return ParsedBook(
      title = title.ifBlank { fallbackTitle },
      author = author,
      chapters = chapters,
    )
  }

  private fun readSlice(bytes: ByteArray, offset: Long, length: Long): ByteArray {
    require(length >= 0 && offset + length <= bytes.size) { "MOBI/AZW3 record exceeds file bounds." }
    return bytes.copyOfRange(offset.toInt(), (offset + length).toInt())
  }

  private fun decodeText(bytes: ByteArray, offset: Int, length: Int, encoding: Int): String {
    if (length <= 0 || offset + length > bytes.size) return ""
    val slice = bytes.copyOfRange(offset, offset + length)
    val utf16be = slice.size >= 2 && slice[0] == 0xFE.toByte() && slice[1] == 0xFF.toByte()
    val utf16le = slice.size >= 2 && slice[0] == 0xFF.toByte() && slice[1] == 0xFE.toByte()
    val utf8Bom = slice.size >= 3 && slice[0] == 0xEF.toByte() && slice[1] == 0xBB.toByte() && slice[2] == 0xBF.toByte()
    val isUtf16 = encoding == 1200 || utf16be || utf16le
    var end = slice.size
    if (isUtf16) {
      while (end >= 2 && slice[end - 1] == 0.toByte() && slice[end - 2] == 0.toByte()) end -= 2
    } else {
      while (end > 0 && slice[end - 1] == 0.toByte()) end--
    }
    val clean = slice.copyOfRange(0, end)
    val charset = when {
      encoding == 65001 || utf8Bom -> Charsets.UTF_8
      utf16be -> UTF_16BE
      encoding == 1200 || utf16le -> UTF_16LE
      else -> CP1252
    }
    val text = String(clean, charset)
    return if (text.startsWith("\uFEFF")) text.drop(1) else text
  }

  /** PalmDOC LZ77 stream decompression (compression type 1). */
  private fun decodePalmDoc(src: ByteArray): ByteArray {
    val out = java.io.ByteArrayOutputStream(src.size * 2)
    var i = 0
    while (i < src.size) {
      val c = src[i++].toInt() and 0xFF
      when {
        c == 0 -> out.write(0)
        c <= 8 -> {
          val n = min(c, src.size - i)
          out.write(src, i, n)
          i += n
        }
        c <= 0x7F -> out.write(c)
        c <= 0xBF -> {
          if (i >= src.size) break
          val b2 = src[i++].toInt() and 0xFF
          // 14 bits below the `10` prefix: 11-bit distance + 3-bit (length - 3).
          val pair = ((c shl 8) or b2) and 0x3FFF
          val distance = pair shr 3
          val length = (pair and 0x07) + 3
          if (distance <= 0 || distance > out.size()) {
            repeat(length) { out.write(32) }
          } else {
            // PalmDOC LZ77 copies a sliding window with `distance` bytes of lag;
            // overlapping copies (length > distance) repeat that window periodically.
            val start = out.size() - distance
            val history = out.toByteArray()
            repeat(length) { out.write(history[start + (it % distance)].toInt() and 0xFF) }
          }
        }
        else -> {
          out.write(32)
          out.write(c xor 0x80)
        }
      }
      require(out.size() <= MAX_DECOMPRESSED_BYTES) { "MOBI decompression exceeds limit." }
    }
    return out.toByteArray()
  }

  private fun buildChapters(rawHtml: String): List<ParsedChapter> {
    val sanitized = ArchiveSanitizer.sanitizeHtml(rawHtml)
    val headingSplit = Regex("(?is)(?=<h[1-6]\\b[>\\s]|<div[^>]*class=[\"'][^\"']*chapter[^\"']*[\"'][^>]*>)")
    val rawSections = sanitized.split(headingSplit).map { it.trim() }.filter { it.isNotBlank() }
    val candidates = if (rawSections.size > 1) rawSections else sanitized.split(Regex("\\f+"))
    val out = mutableListOf<ParsedChapter>()
    candidates.filter { it.isNotBlank() }.forEach { section ->
      val plain = ArchiveSanitizer.htmlToPlainText(section)
      if (plain.isBlank()) return@forEach
      val headingMatch = Regex("(?is)<h[1-6]\\b[^>]*>(.*?)</h[1-6]>").find(section)
      val heading = headingMatch?.let { ArchiveSanitizer.htmlToPlainText(it.groupValues[1]).take(120) }
      val paragraphs = plain.split(Regex("\\n\\s*\\n|\\n")).map { it.trim() }.filter { it.isNotEmpty() }
      val chunked = chunkParagraphs(paragraphs)
      for ((idx, chunk) in chunked.withIndex()) {
        val title = when {
          !heading.isNullOrBlank() && chunked.size == 1 -> heading
          !heading.isNullOrBlank() -> "$heading (Part ${idx + 1})"
          else -> "Chapter ${out.size + 1}"
        }
        val safeHtml = buildString {
          append("<h2>").append(ArchiveSanitizer.escapeHtml(title)).append("</h2>\n")
          chunk.forEach { append("<p>").append(ArchiveSanitizer.escapeHtml(it)).append("</p>\n") }
        }
        val fullPlain = chunk.joinToString("\n\n")
        out.add(
          ParsedChapter(
            spineIndex = out.size,
            title = title,
            sanitizedHtml = safeHtml.trim(),
            plainText = fullPlain,
            wordCount = fullPlain.split(Regex("\\s+")).count { it.isNotBlank() },
          )
        )
      }
    }
    return out
  }

  private fun chunkParagraphs(paragraphs: List<String>): List<List<String>> {
    if (paragraphs.isEmpty()) return emptyList()
    val chunks = mutableListOf<List<String>>()
    var current = mutableListOf<String>()
    var words = 0
    for (p in paragraphs) {
      val count = p.split(Regex("\\s+")).count { it.isNotBlank() }
      if (words + count > CHAPTER_WORD_TARGET && current.isNotEmpty()) {
        chunks.add(current)
        current = mutableListOf()
        words = 0
      }
      current.add(p)
      words += count
    }
    if (current.isNotEmpty()) chunks.add(current)
    return chunks
  }

  private fun readU16(bytes: ByteArray, offset: Int): Int =
    ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

  private fun readU32(bytes: ByteArray, offset: Int): Long =
    ByteBuffer.wrap(bytes, offset, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
}
