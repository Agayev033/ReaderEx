package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.db.DictionaryEntryEntity
import com.example.data.reader.ExportManager
import com.example.data.reader.OpdsParser
import com.example.data.reader.OpdsUrlPolicy
import com.example.data.repository.Sm2Scheduler
import kotlinx.coroutines.flow.first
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
class OpenReaderDatabaseAndCatalogTest {

  @Test
  fun sm2Scheduler_progressesAndClampsEaseFactor() {
    val r1 = Sm2Scheduler.computeNext(0, 0, 2.5f, quality = 4, nowMs = 1_000L)
    assertEquals(1, r1.repetitions)
    assertEquals(1, r1.intervalDays)

    val r2 = Sm2Scheduler.computeNext(r1.repetitions, r1.intervalDays, r1.easeFactor, quality = 4, nowMs = 1_000L)
    assertEquals(2, r2.repetitions)
    assertEquals(6, r2.intervalDays)

    val r3 = Sm2Scheduler.computeNext(r2.repetitions, r2.intervalDays, r2.easeFactor, quality = 4, nowMs = 1_000L)
    assertEquals(3, r3.repetitions)
    assertEquals(15, r3.intervalDays)

    val failed = Sm2Scheduler.computeNext(5, 30, 1.4f, quality = 0, nowMs = 0L)
    assertEquals(0, failed.repetitions)
    assertEquals(1, failed.intervalDays)
    assertEquals(1.3f, failed.easeFactor, 0.0001f)
  }

  @Test
  fun backupPreview_countsMatchingLocalBooksAndAnnotations() {
    val payload = """
      {
        "schemaVersion": 1,
        "exportedAtMs": 1700000000000,
        "books": [{"id":"b1"}, {"id":"b2"}],
        "annotations": [
          {"bookId":"b1","quote":"q1"},
          {"bookId":"b2","quote":"q2"},
          {"bookId":"b1","quote":"q3"}
        ],
        "vocabulary": [{"word":"ataraxia"}, {"word":"eudaimonia"}]
      }
    """.trimIndent()
    val preview = ExportManager.inspectBackup(payload, setOf("b1"))
    assertEquals(1, preview.schemaVersion)
    assertEquals(2, preview.totalBooks)
    assertEquals(1, preview.matchingBooks)
    assertEquals(3, preview.totalAnnotations)
    assertEquals(2, preview.matchingAnnotations)
    assertEquals(2, preview.totalVocab)
  }

  @Test
  fun opdsUrlPolicy_allowsPublicHttpsAndBlocksInsecureOrPrivateTargets() {
    assertTrue(OpdsUrlPolicy.validatePublicHttpsUrl("https://standardebooks.org/feeds/opds").isSuccess)
    assertFalse(OpdsUrlPolicy.validatePublicHttpsUrl("http://standardebooks.org/feeds/opds").isSuccess)
    assertFalse(OpdsUrlPolicy.validatePublicHttpsUrl("https://user:pass@example.com/opds").isSuccess)
    assertFalse(OpdsUrlPolicy.validatePublicHttpsUrl("https://localhost/feed").isSuccess)
    assertFalse(OpdsUrlPolicy.validatePublicHttpsUrl("https://127.0.0.1:4096/session").isSuccess)
    assertFalse(OpdsUrlPolicy.validatePublicHttpsUrl("https://169.254.169.254/latest/meta-data").isSuccess)
    assertFalse(OpdsUrlPolicy.validatePublicHttpsUrl("https://10.0.0.1/feed").isSuccess)
    assertFalse(OpdsUrlPolicy.validatePublicHttpsUrl("https://192.168.1.5/feed").isSuccess)
  }

  @Test
  fun opdsParser_parsesAtomEntriesAndFiltersUnsafeLinks() {
    val xml = """
      <?xml version="1.0" encoding="utf-8"?>
      <feed xmlns="http://www.w3.org/2005/Atom">
        <title>Public Domain Books</title>
        <link rel="next" href="https://example.org/opds?page=2" type="application/atom+xml;profile=opds-catalog"/>
        <entry>
          <id>urn:book:1</id>
          <title>Meditations</title>
          <author><name>Marcus Aurelius</name></author>
          <summary>Stoic reflections.</summary>
          <link rel="http://opds-spec.org/acquisition" type="application/epub+zip" href="/books/meditations.epub"/>
          <link rel="http://opds-spec.org/acquisition" type="application/pdf" href="http://insecure.example/evil.pdf"/>
        </entry>
      </feed>
    """.trimIndent()

    val feed = OpdsParser.parse(xml, "https://example.org/opds")
    assertEquals("Public Domain Books", feed.title)
    assertEquals("https://example.org/opds?page=2", feed.nextPageUrl)
    assertEquals(1, feed.entries.size)
    val entry = feed.entries.first()
    assertEquals("Meditations", entry.title)
    assertEquals("Marcus Aurelius", entry.author)
    assertEquals(1, entry.acquisitionLinks.size)
    assertEquals("https://example.org/books/meditations.epub", entry.acquisitionLinks.first().href)
  }

  @Test
  fun roomDictionaryDao_supportsInsertSearchAndClear() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      db.dictionaryDao().insertAll(
        listOf(
          DictionaryEntryEntity(headword = "ataraxia", definition = "Serene calmness of mind"),
          DictionaryEntryEntity(headword = "logos", definition = "Reason or guiding principle"),
        )
      )
      assertEquals(2, db.dictionaryDao().observeCount().first())
      val hits = db.dictionaryDao().search("ata").first()
      assertEquals(1, hits.size)
      assertEquals("ataraxia", hits.first().headword)

      db.dictionaryDao().clearAll()
      assertEquals(0, db.dictionaryDao().observeCount().first())
    } finally {
      db.close()
    }
  }

  @Test
  fun roomMigration1To2_createsDictionaryTableAndIndex() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val callback = object : SupportSQLiteOpenHelper.Callback(1) {
      override fun onCreate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `books` (`id` TEXT NOT NULL PRIMARY KEY)")
      }
      override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
    val helper = FrameworkSQLiteOpenHelperFactory().create(
      SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(null) // in-memory
        .callback(callback)
        .build()
    )
    try {
      val db = helper.writableDatabase
      AppDatabase.MIGRATION_1_2.migrate(db)

      db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='dictionary_entries'").use { c ->
        assertTrue("dictionary_entries table should exist after migration", c.moveToFirst())
      }
      db.query("SELECT name FROM sqlite_master WHERE type='index' AND name='index_dictionary_entries_headword'").use { c ->
        assertTrue("headword index should exist after migration", c.moveToFirst())
      }
    } finally {
      helper.close()
    }
  }
}
