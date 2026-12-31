package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    BookEntity::class,
    ChapterEntity::class,
    AnnotationEntity::class,
    VocabEntity::class,
    TranslationCacheEntity::class,
    AiProviderEntity::class,
    ChatMessageEntity::class,
    PrivacyAuditEntity::class,
    ReadingSessionEntity::class,
    DictionaryEntryEntity::class,
    ChapterTranslationEntity::class,
    NotebookEntity::class,
  ],
  version = 4,
  exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun bookDao(): BookDao
  abstract fun chapterDao(): ChapterDao
  abstract fun annotationDao(): AnnotationDao
  abstract fun vocabDao(): VocabDao
  abstract fun translationCacheDao(): TranslationCacheDao
  abstract fun providerDao(): ProviderDao
  abstract fun chatMessageDao(): ChatMessageDao
  abstract fun privacyAuditDao(): PrivacyAuditDao
  abstract fun readingSessionDao(): ReadingSessionDao
  abstract fun dictionaryDao(): DictionaryDao
  abstract fun chapterTranslationDao(): ChapterTranslationDao
  abstract fun notebookDao(): NotebookDao

  companion object {
    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `dictionary_entries` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `headword` TEXT NOT NULL,
            `phonetic` TEXT NOT NULL,
            `definition` TEXT NOT NULL,
            `language` TEXT NOT NULL,
            `sourceName` TEXT NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL(
          "CREATE INDEX IF NOT EXISTS `index_dictionary_entries_headword` ON `dictionary_entries` (`headword`)"
        )
      }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `chapter_translations` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `bookId` TEXT NOT NULL,
            `spineIndex` INTEGER NOT NULL,
            `sourceLang` TEXT NOT NULL,
            `targetLang` TEXT NOT NULL,
            `providerId` TEXT NOT NULL,
            `translatedTitle` TEXT NOT NULL,
            `translatedText` TEXT NOT NULL,
            `updatedAtMs` INTEGER NOT NULL,
            FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
          )
          """.trimIndent()
        )
        db.execSQL(
          "CREATE UNIQUE INDEX IF NOT EXISTS `index_chapter_translations_bookId_spineIndex_targetLang` ON `chapter_translations` (`bookId`, `spineIndex`, `targetLang`)"
        )
      }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `notebooks` (
            `id` TEXT NOT NULL,
            `bookId` TEXT,
            `title` TEXT NOT NULL,
            `markdownContent` TEXT NOT NULL,
            `inkStrokesJson` TEXT NOT NULL,
            `createdAtMs` INTEGER NOT NULL,
            `updatedAtMs` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_notebooks_bookId` ON `notebooks` (`bookId`)")
      }
    }

    @Volatile private var instance: AppDatabase? = null

    fun get(context: Context): AppDatabase =
      instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          AppDatabase::class.java,
          "open_reader_local.db",
        )
          .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
          .build()
          .also { instance = it }
      }
  }
}
