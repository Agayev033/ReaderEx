package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.db.BookEntity
import com.example.data.db.ReadingSessionEntity
import com.example.data.repository.ReadingStatsCalculator
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenReaderLibraryAndStatsTest {
  private lateinit var db: AppDatabase

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun streakCalculator_handlesTodayGraceAndZeroDuration() {
    val sessions = listOf(
      ReadingSessionEntity(bookId = "b1", durationSeconds = 180, dayEpoch = 200, timestampMs = 1L),
      ReadingSessionEntity(bookId = "b1", durationSeconds = 240, dayEpoch = 199, timestampMs = 2L),
      ReadingSessionEntity(bookId = "b1", durationSeconds = 60, dayEpoch = 198, timestampMs = 3L),
      ReadingSessionEntity(bookId = "b1", durationSeconds = 0, dayEpoch = 197, timestampMs = 4L),
      ReadingSessionEntity(bookId = "b1", durationSeconds = 90, dayEpoch = 196, timestampMs = 5L),
    )
    assertEquals(3, ReadingStatsCalculator.calculateStreakDays(sessions, todayEpoch = 200))
    assertEquals(3, ReadingStatsCalculator.calculateStreakDays(sessions, todayEpoch = 201))
    assertEquals(0, ReadingStatsCalculator.calculateStreakDays(sessions, todayEpoch = 202))
  }

  @Test
  fun computeStats_calculatesWpmEtaAndOrdersUnfinishedFirst() {
    val books = listOf(
      BookEntity(
        id = "done",
        title = "Finished Book",
        format = "EPUB",
        sha256 = "sha-done",
        filePath = "/tmp/done.epub",
        currentChapter = 4,
        totalChapters = 5,
        totalWords = 10_000,
        readingSeconds = 2_400L,
        isFinished = true,
      ),
      BookEntity(
        id = "active",
        title = "Active PDF",
        format = "PDF",
        sha256 = "sha-active",
        filePath = "/tmp/active.pdf",
        currentPage = 4,
        totalPages = 10,
        totalWords = 6_000,
        readingSeconds = 900L,
        isFinished = false,
      ),
    )
    val sessions = listOf(
      ReadingSessionEntity(bookId = "active", durationSeconds = 600L, dayEpoch = 500, timestampMs = 1L),
      ReadingSessionEntity(bookId = "active", durationSeconds = 300L, dayEpoch = 499, timestampMs = 2L),
      ReadingSessionEntity(bookId = "done", durationSeconds = 400L, dayEpoch = 490, timestampMs = 3L),
    )

    val snapshot = ReadingStatsCalculator.compute(books, sessions, todayEpoch = 500, locale = Locale.US)
    assertEquals(2, snapshot.totalBooks)
    assertEquals(1, snapshot.finishedBooks)
    assertEquals(55L, snapshot.totalReadingMinutes)
    assertEquals(16_000, snapshot.totalWords)
    assertEquals(2, snapshot.currentStreakDays)
    assertEquals(2, snapshot.activeDaysLast7)
    assertEquals(7, snapshot.last7Days.size)
    assertTrue(snapshot.last7Days.all { it.label.isNotBlank() })
    // 13,000 words read over 55 minutes ≈ 236 WPM
    assertTrue(snapshot.estimatedWordsPerMinute in 220..250)

    // Unfinished books appear before finished ones
    assertEquals("active", snapshot.bookSummaries[0].bookId)
    assertEquals(50, snapshot.bookSummaries[0].progressPercent)
    assertNotNull(snapshot.bookSummaries[0].estimatedRemainingMinutes)
    assertEquals("done", snapshot.bookSummaries[1].bookId)
    assertEquals(100, snapshot.bookSummaries[1].progressPercent)
    assertNull(snapshot.bookSummaries[1].estimatedRemainingMinutes)
  }

  @Test
  fun bookDao_persistsUpdatedShelfTagsAccentAndFinishedState() = runTest {
    val book = BookEntity(
      id = "b1",
      title = "Initial",
      author = "Auth",
      format = "EPUB",
      sha256 = "sha-b1",
      filePath = "/tmp/b1.epub",
      shelf = "General",
      tags = "",
      accentColorHex = "#1E4D45",
    )
    db.bookDao().insertBook(book)
    val updated = book.copy(
      title = "Revised Title",
      shelf = "Philosophy",
      tags = "stoic, classic",
      isFinished = true,
      accentColorHex = "#B85D3B",
    )
    db.bookDao().updateBook(updated)
    val fetched = db.bookDao().getBookById("b1")
    assertNotNull(fetched)
    assertEquals("Revised Title", fetched?.title)
    assertEquals("Philosophy", fetched?.shelf)
    assertEquals("stoic, classic", fetched?.tags)
    assertEquals(true, fetched?.isFinished)
    assertEquals("#B85D3B", fetched?.accentColorHex)
  }
}
