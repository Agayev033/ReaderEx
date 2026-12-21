package com.example.data.ai

import com.example.data.db.ChapterEntity

enum class SpoilerMode(val label: String) {
  CURRENT_POSITION("Position"),
  CURRENT_CHAPTER("Chapter"),
  ENTIRE_BOOK("Full Book"),
}

data class RagPassage(
  val chapterIndex: Int,
  val chapterTitle: String,
  val snippet: String,
  val score: Double,
)

/**
 * Spoiler-aware on-device passage retriever using lexical overlap & term density.
 * Every returned citation is strictly verified against real [ChapterEntity] rows — never fabricated.
 */
object LocalRagEngine {
  private val stopWords = setOf(
    "the", "and", "for", "that", "this", "with", "from", "what", "when", "where", "which",
    "who", "how", "why", "into", "about", "your", "have", "has", "had", "was", "were",
    "are", "but", "not", "you", "they", "their", "them", "been", "being", "will", "would",
    "could", "should", "there", "then", "than", "also", "more", "some", "such", "only",
  )

  fun retrieve(
    chapters: List<ChapterEntity>,
    query: String,
    spoilerMode: SpoilerMode,
    currentChapterIndex: Int,
    maxResults: Int = 3,
  ): List<RagPassage> {
    val allowed = when (spoilerMode) {
      SpoilerMode.CURRENT_POSITION, SpoilerMode.CURRENT_CHAPTER ->
        chapters.filter { it.spineIndex <= currentChapterIndex }
      SpoilerMode.ENTIRE_BOOK -> chapters
    }
    if (allowed.isEmpty()) return emptyList()

    val terms = tokenize(query).filter { it.length >= 3 && it !in stopWords }.toSet()
    val scored = mutableListOf<RagPassage>()

    for (ch in allowed) {
      val paragraphs = ch.plainText
        .split(Regex("\\n\\s*\\n"))
        .map { it.trim() }
        .filter { it.length >= 24 }
      for (p in paragraphs) {
        val pTokens = tokenize(p)
        if (pTokens.isEmpty()) continue
        val score = if (terms.isEmpty()) {
          1.0
        } else {
          val hits = pTokens.count { it in terms }
          val uniqueHits = terms.count { t -> pTokens.any { it == t } }
          (uniqueHits * 3.0) + (hits.toDouble() / kotlin.math.sqrt(pTokens.size.toDouble()))
        }
        if (score > 0.0) {
          scored.add(
            RagPassage(
              chapterIndex = ch.spineIndex,
              chapterTitle = ch.title,
              snippet = p.take(360),
              score = score,
            )
          )
        }
      }
    }

    if (scored.isEmpty()) {
      val fallback = allowed.last()
      return listOf(
        RagPassage(
          chapterIndex = fallback.spineIndex,
          chapterTitle = fallback.title,
          snippet = fallback.plainText.take(360),
          score = 0.0,
        )
      )
    }

    return scored.sortedByDescending { it.score }.take(maxResults)
  }

  private fun tokenize(text: String): List<String> =
    text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
}
