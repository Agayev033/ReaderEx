package com.example.data.repository

import com.example.data.db.BookEntity
import com.example.data.db.ReadingSessionEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DailyReadingPoint(
  val dayEpoch: Long,
  val label: String,
  val seconds: Long,
)

data class BookProgressSummary(
  val bookId: String,
  val title: String,
  val author: String,
  val format: String,
  val progressFraction: Float,
  val progressPercent: Int,
  val isFinished: Boolean,
  val readingMinutes: Long,
  val estimatedRemainingMinutes: Long?,
)

data class ReadingStatsSnapshot(
  val totalBooks: Int,
  val finishedBooks: Int,
  val totalReadingMinutes: Long,
  val totalWords: Int,
  val estimatedWordsPerMinute: Int,
  val currentStreakDays: Int,
  val activeDaysLast7: Int,
  val last7Days: List<DailyReadingPoint>,
  val bookSummaries: List<BookProgressSummary>,
)

/**
 * Pure, deterministic reading statistics calculator mirrored in Rust `crates/stats-core`.
 * Never invents placeholder telemetry; computes strictly from persisted Room records.
 */
object ReadingStatsCalculator {
  private const val MILLIS_PER_DAY = 86_400_000L
  private const val DEFAULT_WPM = 220

  fun bookProgressFraction(book: BookEntity): Float {
    if (book.isFinished) return 1f
    val raw = if (book.format.equals("PDF", ignoreCase = true) || book.format.equals("CBZ", ignoreCase = true)) {
      if (book.totalPages > 1) (book.currentPage + 1).toFloat() / book.totalPages.toFloat() else 1f
    } else {
      if (book.totalChapters > 1) (book.currentChapter + 1).toFloat() / book.totalChapters.toFloat() else 1f
    }
    return raw.coerceIn(0f, 1f)
  }

  /**
   * Computes consecutive reading days ending at [todayEpoch], allowing the streak to stay alive
   * if the user read yesterday even when they haven't logged a session today yet.
   */
  fun calculateStreakDays(sessions: List<ReadingSessionEntity>, todayEpoch: Long): Int {
    val activeDays = sessions.filter { it.durationSeconds > 0L }.map { it.dayEpoch }.toHashSet()
    if (activeDays.isEmpty()) return 0
    var cursor = when {
      todayEpoch in activeDays -> todayEpoch
      (todayEpoch - 1L) in activeDays -> todayEpoch - 1L
      else -> return 0
    }
    var streak = 0
    while (cursor in activeDays) {
      streak++
      cursor--
    }
    return streak
  }

  fun estimateRemainingMinutes(totalWords: Int, progressFraction: Float, wpm: Int = DEFAULT_WPM): Long? {
    if (totalWords <= 0 || progressFraction >= 0.999f) return null
    val safeWpm = wpm.coerceIn(80, 600)
    val remainingWords = (totalWords * (1f - progressFraction.coerceIn(0f, 1f))).toLong()
    if (remainingWords <= 0L) return null
    return ((remainingWords + safeWpm - 1L) / safeWpm).coerceAtLeast(1L)
  }

  fun compute(
    books: List<BookEntity>,
    sessions: List<ReadingSessionEntity>,
    todayEpoch: Long = System.currentTimeMillis() / MILLIS_PER_DAY,
    locale: Locale = Locale.getDefault(),
  ): ReadingStatsSnapshot {
    val totalSeconds = books.sumOf { it.readingSeconds.coerceAtLeast(0L) }
    val totalWords = books.sumOf { it.totalWords.coerceAtLeast(0) }
    val wordsReadEstimate = books.sumOf { (it.totalWords.coerceAtLeast(0) * bookProgressFraction(it)).toDouble() }
    val computedWpm = if (totalSeconds >= 300L && wordsReadEstimate >= 200.0) {
      (wordsReadEstimate / (totalSeconds / 60.0)).toInt().coerceIn(100, 500)
    } else {
      DEFAULT_WPM
    }

    val dayFormat = SimpleDateFormat("EEE", locale)
    val last7 = (6L downTo 0L).map { offset ->
      val day = todayEpoch - offset
      val secs = sessions.filter { it.dayEpoch == day }.sumOf { it.durationSeconds.coerceAtLeast(0L) }
      val label = dayFormat.format(Date(day * MILLIS_PER_DAY + (MILLIS_PER_DAY / 2L))).take(3)
      DailyReadingPoint(dayEpoch = day, label = label, seconds = secs)
    }

    val summaries = books.map { b ->
      val frac = bookProgressFraction(b)
      BookProgressSummary(
        bookId = b.id,
        title = b.title,
        author = b.author,
        format = b.format,
        progressFraction = frac,
        progressPercent = (frac * 100f).toInt().coerceIn(0, 100),
        isFinished = b.isFinished,
        readingMinutes = b.readingSeconds.coerceAtLeast(0L) / 60L,
        estimatedRemainingMinutes = if (b.isFinished) null else estimateRemainingMinutes(b.totalWords, frac, computedWpm),
      )
    }.sortedWith(compareBy<BookProgressSummary> { it.isFinished }.thenByDescending { it.progressFraction })

    return ReadingStatsSnapshot(
      totalBooks = books.size,
      finishedBooks = books.count { it.isFinished },
      totalReadingMinutes = totalSeconds / 60L,
      totalWords = totalWords,
      estimatedWordsPerMinute = computedWpm,
      currentStreakDays = calculateStreakDays(sessions, todayEpoch),
      activeDaysLast7 = last7.count { it.seconds > 0L },
      last7Days = last7,
      bookSummaries = summaries,
    )
  }
}
