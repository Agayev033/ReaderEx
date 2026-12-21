package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.RamFitStatus
import com.example.data.ai.RecommendedGgufCatalog
import com.example.data.db.AppDatabase
import com.example.data.db.BookEntity
import com.example.data.db.ChapterTranslationEntity
import com.example.data.reader.BookTranslationChunker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenReaderFullBookAndGgufTest {

  @Test
  fun chunker_groupsParagraphsAndSplitsOversizedText() {
    val short = "Para one.\n\nPara two.\n\nPara three."
    val grouped = BookTranslationChunker.splitIntoChunks(short, maxChars = 250)
    assertEquals(1, grouped.size)

    val long = buildString {
      repeat(40) { append("Sentence number $it is reasonably detailed for testing chunking. ") }
    }
    val split = BookTranslationChunker.splitIntoChunks(long, maxChars = 250)
    assertTrue("Expected multiple chunks", split.size > 3)
    assertTrue(split.all { it.length <= 250 })
    assertTrue(BookTranslationChunker.splitIntoChunks("   \n\n  ").isEmpty())
  }

  @Test
  fun chunker_escapesHtmlInTranslatedAndBilingualViews() {
    val unsafe = "<script>alert(1)</script>\n\nHello & welcome"
    val safeHtml = BookTranslationChunker.toSafeHtml(unsafe)
    assertFalse(safeHtml.contains("<script>"))
    assertTrue(safeHtml.contains("&lt;script&gt;"))
    assertTrue(safeHtml.contains("Hello &amp; welcome"))

    val bilingual = BookTranslationChunker.toBilingualHtml("Source line", "<b>Target</b>", "az")
    assertFalse(bilingual.contains("<b>Target</b>"))
    assertTrue(bilingual.contains("&lt;b&gt;Target&lt;/b&gt;"))
    assertTrue(bilingual.contains("AZ"))
  }

  @Test
  fun chunker_exportsMarkdownAndPlainText() {
    val chapters = listOf(
      ChapterTranslationEntity(
        bookId = "b1",
        spineIndex = 1,
        sourceLang = "en",
        targetLang = "az",
        providerId = "ollama_local",
        translatedTitle = "Fəsil 2",
        translatedText = "İkinci fəsil mətni.",
      ),
      ChapterTranslationEntity(
        bookId = "b1",
        spineIndex = 0,
        sourceLang = "en",
        targetLang = "az",
        providerId = "ollama_local",
        translatedTitle = "Fəsil 1",
        translatedText = "Birinci fəsil mətni.",
      ),
    )
    val md = BookTranslationChunker.exportAsMarkdown("Meditations", "Marcus Aurelius", "az", chapters)
    assertTrue(md.indexOf("## Fəsil 1") < md.indexOf("## Fəsil 2"))
    val txt = BookTranslationChunker.exportAsText("Meditations", "Marcus Aurelius", "az", chapters)
    assertTrue(txt.contains("Birinci fəsil mətni."))
  }

  @Test
  fun recommendedGgufCatalog_evaluatesRamFitAndUsesHttpsLinks() {
    assertTrue(RecommendedGgufCatalog.models.isNotEmpty())
    assertTrue(RecommendedGgufCatalog.models.all { it.referenceUrl.startsWith("https://") })
    assertTrue(RecommendedGgufCatalog.ecosystemReferences.any { it.url.contains("PineappleTwilight/hyoukan") })
    assertTrue(RecommendedGgufCatalog.ecosystemReferences.all { it.url.startsWith("https://") })

    assertEquals(RamFitStatus.COMFORTABLE, RecommendedGgufCatalog.evaluateRamFit(2_200L, 12_288L))
    assertEquals(RamFitStatus.TIGHT, RecommendedGgufCatalog.evaluateRamFit(5_500L, 8_192L))
    assertEquals(RamFitStatus.HIGH_RAM, RecommendedGgufCatalog.evaluateRamFit(7_200L, 6_144L))
  }

  @Test
  fun roomMigration2To3_createsChapterTranslationsTableAndUniqueIndex() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val callback = object : SupportSQLiteOpenHelper.Callback(2) {
      override fun onCreate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `books` (`id` TEXT NOT NULL PRIMARY KEY)")
      }
      override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
    val helper = FrameworkSQLiteOpenHelperFactory().create(
      SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(null)
        .callback(callback)
        .build()
    )
    try {
      val db = helper.writableDatabase
      AppDatabase.MIGRATION_2_3.migrate(db)
      db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='chapter_translations'").use { c ->
        assertTrue("chapter_translations table should exist after migration", c.moveToFirst())
      }
      db.query("SELECT name FROM sqlite_master WHERE type='index' AND name='index_chapter_translations_bookId_spineIndex_targetLang'").use { c ->
        assertTrue("composite unique index should exist", c.moveToFirst())
      }
    } finally {
      helper.close()
    }
  }

  @Test
  fun chapterTranslationDao_supportsResumeAndCascadeDelete() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val book = BookEntity(
        id = "book_1",
        title = "Sample",
        format = "TXT",
        sha256 = "abc123",
        filePath = "/tmp/sample.txt",
        totalChapters = 2,
      )
      db.bookDao().insertBook(book)
      db.chapterTranslationDao().upsert(
        ChapterTranslationEntity(
          bookId = "book_1",
          spineIndex = 0,
          sourceLang = "en",
          targetLang = "az",
          providerId = "ollama_local",
          translatedTitle = "Fəsil 1",
          translatedText = "Salam dünya",
        )
      )
      assertEquals(listOf(0), db.chapterTranslationDao().getTranslatedSpineIndices("book_1", "az"))
      assertEquals(1, db.chapterTranslationDao().getAllForBookAndLang("book_1", "az").size)

      db.bookDao().deleteBookById("book_1")
      assertEquals(0, db.chapterTranslationDao().getAllForBookAndLang("book_1", "az").size)
    } finally {
      db.close()
    }
  }
}
