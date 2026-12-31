package com.example.data.reader

import kotlin.math.ceil

/**
 * Applies Bionic-style leading-stem bold emphasis to plain text nodes inside already-sanitized HTML.
 * Preserves HTML tags, HTML entities, code blocks, and `<ruby>...</ruby>` furigana structures untouched.
 */
object BionicTextTransformer {
  fun applyToHtml(sanitizedHtml: String): String {
    if (sanitizedHtml.isBlank()) return sanitizedHtml
    val out = StringBuilder(sanitizedHtml.length + sanitizedHtml.length / 4)
    val len = sanitizedHtml.length
    var i = 0
    var skipDepth = 0

    while (i < len) {
      val ch = sanitizedHtml[i]
      when (ch) {
        '<' -> {
          val closeIdx = sanitizedHtml.indexOf('>', i + 1)
          if (closeIdx == -1) {
            out.append(sanitizedHtml, i, len)
            break
          }
          val rawTag = sanitizedHtml.substring(i, closeIdx + 1)
          val tagInner = rawTag.substring(1, rawTag.length - 1).trim()
          val isClosing = tagInner.startsWith("/")
          val tagName = tagInner
            .removePrefix("/")
            .takeWhile { !it.isWhitespace() && it != '/' }
            .lowercase()
          val selfClosing = tagInner.endsWith("/")
          if (tagName == "ruby" || tagName == "code" || tagName == "pre" || tagName == "b" || tagName == "strong") {
            if (isClosing) {
              if (skipDepth > 0) skipDepth--
            } else if (!selfClosing) {
              skipDepth++
            }
          }
          out.append(rawTag)
          i = closeIdx + 1
        }
        '&' -> {
          val semiIdx = sanitizedHtml.indexOf(';', i + 1)
          if (semiIdx != -1 && semiIdx - i <= 12) {
            out.append(sanitizedHtml, i, semiIdx + 1)
            i = semiIdx + 1
          } else {
            out.append(ch)
            i++
          }
        }
        else -> {
          if (skipDepth > 0 || !ch.isLetter()) {
            out.append(ch)
            i++
          } else {
            var j = i + 1
            while (j < len && sanitizedHtml[j].isLetter()) {
              j++
            }
            val word = sanitizedHtml.substring(i, j)
            if (word.length >= 3 && word.all { it.code in 0x0041..0x024F || it.code in 0x0400..0x04FF }) {
              val boldLen = ceil(word.length * 0.45).toInt().coerceIn(1, word.length - 1)
              out.append("<b>").append(word, 0, boldLen).append("</b>").append(word, boldLen, word.length)
            } else {
              out.append(word)
            }
            i = j
          }
        }
      }
    }
    return out.toString()
  }
}
