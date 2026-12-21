package com.example.data.reader

import com.example.data.db.ChapterTranslationEntity
import com.example.data.security.ArchiveSanitizer

/**
 * Splits long chapters into paragraph-aware chunks suitable for LLM / MT API limits
 * and renders translated books into safe HTML, Markdown, or plain text.
 */
object BookTranslationChunker {
  const val DEFAULT_CHUNK_MAX_CHARS = 1800

  fun splitIntoChunks(text: String, maxChars: Int = DEFAULT_CHUNK_MAX_CHARS): List<String> {
    val normalized = text.replace("\r\n", "\n").trim()
    if (normalized.isEmpty()) return emptyList()
    val limit = maxChars.coerceAtLeast(200)

    val paragraphs = normalized.split(Regex("\\n\\s*\\n"))
      .map { it.trim() }
      .filter { it.isNotEmpty() }

    val chunks = mutableListOf<String>()
    val current = StringBuilder()

    fun flushCurrent() {
      if (current.isNotEmpty()) {
        chunks.add(current.toString().trim())
        current.setLength(0)
      }
    }

    for (para in paragraphs) {
      if (para.length > limit) {
        flushCurrent()
        chunks.addAll(splitOversizedParagraph(para, limit))
      } else if (current.isEmpty()) {
        current.append(para)
      } else if (current.length + 2 + para.length <= limit) {
        current.append("\n\n").append(para)
      } else {
        flushCurrent()
        current.append(para)
      }
    }
    flushCurrent()
    return chunks
  }

  private fun splitOversizedParagraph(paragraph: String, limit: Int): List<String> {
    val sentences = paragraph.split(Regex("(?<=[.!?。！？])\\s+"))
    val out = mutableListOf<String>()
    val buf = StringBuilder()

    for (sentence in sentences) {
      if (sentence.length > limit) {
        if (buf.isNotEmpty()) {
          out.add(buf.toString().trim())
          buf.setLength(0)
        }
        var start = 0
        while (start < sentence.length) {
          val end = (start + limit).coerceAtMost(sentence.length)
          out.add(sentence.substring(start, end).trim())
          start = end
        }
      } else if (buf.isEmpty()) {
        buf.append(sentence)
      } else if (buf.length + 1 + sentence.length <= limit) {
        buf.append(' ').append(sentence)
      } else {
        out.add(buf.toString().trim())
        buf.setLength(0)
        buf.append(sentence)
      }
    }
    if (buf.isNotEmpty()) out.add(buf.toString().trim())
    return out.filter { it.isNotEmpty() }
  }

  /** Renders translated text safely into HTML paragraphs for the sandboxed WebView. */
  fun toSafeHtml(text: String): String =
    text.replace("\r\n", "\n")
      .split(Regex("\\n\\s*\\n"))
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .joinToString("\n") { p ->
        "<p>${ArchiveSanitizer.escapeHtml(p).replace("\n", "<br/>")}</p>"
      }

  /** Builds a bilingual HTML chapter stacking original + translated paragraphs cleanly. */
  fun toBilingualHtml(originalPlain: String, translatedPlain: String, targetLang: String): String {
    val origParas = originalPlain.replace("\r\n", "\n").split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
    val transParas = translatedPlain.replace("\r\n", "\n").split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
    val count = maxOf(origParas.size, transParas.size)
    return buildString {
      appendLine("<p style=\"font-size:0.8em;opacity:0.7;\">Bilingual view • Original + ${targetLang.uppercase()}</p>")
      for (i in 0 until count) {
        origParas.getOrNull(i)?.let {
          appendLine("<p style=\"opacity:0.72;margin-bottom:0.35em;\">${ArchiveSanitizer.escapeHtml(it).replace("\n", "<br/>")}</p>")
        }
        transParas.getOrNull(i)?.let {
          appendLine("<p style=\"margin-top:0;margin-bottom:1.25em;border-left:2px solid currentColor;padding-left:10px;\">${ArchiveSanitizer.escapeHtml(it).replace("\n", "<br/>")}</p>")
        }
      }
    }
  }

  fun exportAsMarkdown(
    bookTitle: String,
    author: String,
    targetLang: String,
    chapters: List<ChapterTranslationEntity>,
  ): String = buildString {
    appendLine("# $bookTitle (${targetLang.uppercase()})")
    if (author.isNotBlank()) appendLine("*$author*")
    appendLine()
    chapters.sortedBy { it.spineIndex }.forEach { ch ->
      appendLine("## ${ch.translatedTitle}")
      appendLine()
      appendLine(ch.translatedText.trim())
      appendLine()
    }
  }

  fun exportAsText(
    bookTitle: String,
    author: String,
    targetLang: String,
    chapters: List<ChapterTranslationEntity>,
  ): String = buildString {
    appendLine("$bookTitle (${targetLang.uppercase()})")
    if (author.isNotBlank()) appendLine(author)
    appendLine("=".repeat(32))
    appendLine()
    chapters.sortedBy { it.spineIndex }.forEach { ch ->
      appendLine(ch.translatedTitle)
      appendLine("-".repeat(ch.translatedTitle.length.coerceIn(4, 32)))
      appendLine(ch.translatedText.trim())
      appendLine()
    }
  }
}
