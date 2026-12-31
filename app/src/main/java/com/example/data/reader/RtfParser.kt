package com.example.data.reader

import com.example.data.security.ArchiveSanitizer
import java.io.File

/**
 * Pure Kotlin RTF (Rich Text Format) decoder extracting readable text while skipping
 * metadata destinations (`fonttbl`, `colortbl`, `stylesheet`, `info`, `pict`, etc.)
 * and decoding `\par`, `\line`, `\tab`, `\'xx`, and `\uN?` escapes.
 */
object RtfParser {
  private const val MAX_FILE_BYTES = 25L * 1024L * 1024L
  private val SKIPPED_DESTINATIONS = setOf(
    "fonttbl", "colortbl", "stylesheet", "info", "pict", "object",
    "header", "footer", "headerl", "headerr", "footerl", "footerr",
    "generator", "themedata", "colorschememapping", "latentstyles", "xmlnstbl",
  )

  fun parse(file: File, fallbackTitle: String): ParsedBook {
    require(file.isFile && file.length() in 6L..MAX_FILE_BYTES) {
      "RTF file is empty or exceeds the 25 MB limit."
    }
    return parseString(file.readText(Charsets.ISO_8859_1), fallbackTitle)
  }

  internal fun parseString(rtf: String, fallbackTitle: String): ParsedBook {
    val trimmed = rtf.trimStart()
    require(trimmed.startsWith("{\\rtf")) { "Invalid RTF header: expected {\\rtf." }

    val out = StringBuilder()
    var skipDepth = 0
    var depth = 0
    var i = 0
    val len = rtf.length
    var ucSkip = 1
    val ucStack = ArrayDeque<Int>()
    var skipNextChars = 0

    while (i < len) {
      val c = rtf[i]
      if (skipNextChars > 0 && c != '\\' && c != '{' && c != '}') {
        skipNextChars--
        i++
        continue
      }
      when (c) {
        '{' -> {
          depth++
          ucStack.addLast(ucSkip)
          if (skipDepth > 0) skipDepth++
          i++
        }
        '}' -> {
          if (skipDepth > 0) skipDepth--
          depth = (depth - 1).coerceAtLeast(0)
          ucSkip = if (ucStack.isNotEmpty()) ucStack.removeLast() else 1
          i++
        }
        '\\' -> {
          if (i + 1 >= len) break
          val next = rtf[i + 1]
          when {
            next == '\\' || next == '{' || next == '}' -> {
              if (skipDepth == 0) out.append(next)
              i += 2
            }
            next == '*' -> {
              if (skipDepth == 0) skipDepth = 1
              i += 2
            }
            next == '\'' && i + 3 < len -> {
              val hex = rtf.substring(i + 2, i + 4)
              val byteVal = hex.toIntOrNull(16)
              if (byteVal != null && skipDepth == 0) {
                out.append(byteVal.toChar())
              }
              i += 4
            }
            next == '~' -> {
              if (skipDepth == 0) out.append(' ')
              i += 2
            }
            next == '-' || next == '_' -> {
              i += 2
            }
            next == '\n' || next == '\r' -> {
              if (skipDepth == 0) out.append('\n')
              i += 2
            }
            next.isLetter() -> {
              var j = i + 1
              while (j < len && rtf[j].isLetter()) j++
              val word = rtf.substring(i + 1, j)
              var k = j
              var hasNum = false
              var numSign = 1
              var numVal = 0
              if (k < len && rtf[k] == '-') {
                numSign = -1
                k++
              }
              while (k < len && rtf[k].isDigit()) {
                hasNum = true
                numVal = numVal * 10 + (rtf[k] - '0')
                k++
              }
              val param = if (hasNum) numSign * numVal else 0
              if (k < len && rtf[k] == ' ') k++ // consume single trailing delimiter space

              if (word in SKIPPED_DESTINATIONS && skipDepth == 0) {
                skipDepth = 1
              } else if (skipDepth == 0) {
                when (word) {
                  "par", "line" -> out.append("\n\n")
                  "tab" -> out.append('\t')
                  "uc" -> if (hasNum) ucSkip = param.coerceIn(0, 8)
                  "u" -> if (hasNum) {
                    val code = if (param < 0) param + 65536 else param
                    if (code in 0..0x10FFFF) out.appendCodePoint(code)
                    skipNextChars = ucSkip
                  }
                  "emdash" -> out.append('—')
                  "endash" -> out.append('–')
                  "lquote" -> out.append('‘')
                  "rquote" -> out.append('’')
                  "ldblquote" -> out.append('“')
                  "rdblquote" -> out.append('”')
                }
              }
              i = k
            }
            else -> i += 2
          }
        }
        '\r', '\n' -> i++
        else -> {
          if (skipDepth == 0) out.append(c)
          i++
        }
      }
    }

    val clean = out.toString()
      .replace(Regex("\n{3,}"), "\n\n")
      .trim()
    require(clean.isNotEmpty()) { "RTF contains no readable text." }

    val paras = clean.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
    val html = paras.joinToString("\n") { p ->
      "<p>${ArchiveSanitizer.escapeHtml(p).replace("\n", "<br/>")}</p>"
    }
    val wc = clean.split(Regex("\\s+")).count { it.isNotBlank() }
    return ParsedBook(
      title = fallbackTitle,
      author = "",
      chapters = listOf(ParsedChapter(0, fallbackTitle, html, clean, wc)),
    )
  }
}
