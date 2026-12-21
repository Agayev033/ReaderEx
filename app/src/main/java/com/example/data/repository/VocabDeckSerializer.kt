package com.example.data.repository

import com.example.data.db.VocabEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Exports and imports flashcard decks in Anki-compatible TSV and versioned JSON formats.
 * Never executes markup; strips control tabs/newlines when emitting TSV columns.
 */
object VocabDeckSerializer {
  private const val JSON_FORMAT = "open_reader_vocab_v1"
  private const val MAX_IMPORT_CARDS = 5_000

  fun exportAsTsv(cards: List<VocabEntity>): String {
    val header = "word\ttranslation\tcontext\tsource_lang\ttarget_lang"
    val rows = cards.map { c ->
      listOf(c.word, c.translation, c.context, c.sourceLang, c.targetLang)
        .joinToString("\t") { cleanTsvField(it) }
    }
    return (listOf(header) + rows).joinToString("\n")
  }

  fun exportAsJson(cards: List<VocabEntity>): String {
    val arr = JSONArray()
    cards.forEach { c ->
      arr.put(
        JSONObject().apply {
          put("word", c.word)
          put("translation", c.translation)
          put("context", c.context)
          put("phonetic", c.phonetic)
          put("sourceLang", c.sourceLang)
          put("targetLang", c.targetLang)
          put("bookTitle", c.bookTitle)
          put("intervalDays", c.intervalDays)
          put("easeFactor", c.easeFactor)
          put("repetitions", c.repetitions)
          put("nextReviewMs", c.nextReviewMs)
        }
      )
    }
    return JSONObject().apply {
      put("format", JSON_FORMAT)
      put("count", cards.size)
      put("cards", arr)
    }.toString(2)
  }

  fun importFromRaw(raw: String): Result<List<VocabEntity>> = runCatching {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return@runCatching emptyList()
    val parsed = if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
      parseJson(trimmed)
    } else {
      parseTsv(trimmed)
    }
    parsed.distinctBy { it.word.lowercase() to it.targetLang.lowercase() }.take(MAX_IMPORT_CARDS)
  }

  private fun parseJson(text: String): List<VocabEntity> {
    val arr = if (text.startsWith("{")) {
      val root = JSONObject(text)
      val fmt = root.optString("format")
      if (fmt.isNotEmpty() && fmt != JSON_FORMAT) {
        throw IllegalArgumentException("Unsupported flashcard JSON format: $fmt")
      }
      root.getJSONArray("cards")
    } else {
      JSONArray(text)
    }
    val out = mutableListOf<VocabEntity>()
    val limit = arr.length().coerceAtMost(MAX_IMPORT_CARDS)
    for (i in 0 until limit) {
      val obj = arr.optJSONObject(i) ?: continue
      val word = obj.optString("word").trim().take(160)
      val translation = obj.optString("translation").trim().take(400)
      if (word.isEmpty() || translation.isEmpty()) continue
      out.add(
        VocabEntity(
          id = UUID.randomUUID().toString(),
          word = word,
          translation = translation,
          context = obj.optString("context").trim().take(500),
          phonetic = obj.optString("phonetic").trim().take(100),
          sourceLang = obj.optString("sourceLang", "en").trim().lowercase().ifBlank { "en" }.take(12),
          targetLang = obj.optString("targetLang", "az").trim().lowercase().ifBlank { "az" }.take(12),
          bookTitle = obj.optString("bookTitle").trim().take(160),
          intervalDays = obj.optInt("intervalDays", 0).coerceIn(0, 3650),
          easeFactor = obj.optDouble("easeFactor", 2.5).toFloat().coerceIn(1.3f, 3.5f),
          repetitions = obj.optInt("repetitions", 0).coerceIn(0, 1000),
          nextReviewMs = obj.optLong("nextReviewMs", System.currentTimeMillis()),
        )
      )
    }
    return out
  }

  private fun parseTsv(text: String): List<VocabEntity> {
    val out = mutableListOf<VocabEntity>()
    text.lineSequence().forEachIndexed { idx, line ->
      if (out.size >= MAX_IMPORT_CARDS) return@forEachIndexed
      if (line.isBlank()) return@forEachIndexed
      val parts = line.split("\t")
      if (parts.size < 2) return@forEachIndexed
      val word = parts[0].trim().take(160)
      val translation = parts[1].trim().take(400)
      if (idx == 0 && word.equals("word", ignoreCase = true) && translation.equals("translation", ignoreCase = true)) {
        return@forEachIndexed
      }
      if (word.isEmpty() || translation.isEmpty()) return@forEachIndexed
      out.add(
        VocabEntity(
          id = UUID.randomUUID().toString(),
          word = word,
          translation = translation,
          context = parts.getOrNull(2)?.trim().orEmpty().take(500),
          sourceLang = parts.getOrNull(3)?.trim()?.lowercase().orEmpty().ifBlank { "en" }.take(12),
          targetLang = parts.getOrNull(4)?.trim()?.lowercase().orEmpty().ifBlank { "az" }.take(12),
        )
      )
    }
    return out
  }

  private fun cleanTsvField(value: String): String =
    value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').trim()
}
