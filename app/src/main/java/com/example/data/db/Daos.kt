package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
  @Query("SELECT * FROM books ORDER BY lastOpenedMs DESC")
  fun observeBooks(): Flow<List<BookEntity>>

  @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
  fun observeBook(id: String): Flow<BookEntity?>

  @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
  suspend fun getBookById(id: String): BookEntity?

  @Query("SELECT * FROM books WHERE sha256 = :sha256 LIMIT 1")
  suspend fun getBookBySha256(sha256: String): BookEntity?

  @Query("SELECT * FROM books")
  suspend fun getAllBooksOnce(): List<BookEntity>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertBook(book: BookEntity)

  @Update
  suspend fun updateBook(book: BookEntity)

  @Query("DELETE FROM books WHERE id = :id")
  suspend fun deleteBookById(id: String)

  @Query("UPDATE books SET currentChapter = :chapter, scrollFraction = :scroll, lastOpenedMs = :ts WHERE id = :id")
  suspend fun updateReadingPosition(id: String, chapter: Int, scroll: Float, ts: Long)

  @Query("UPDATE books SET currentPage = :page, lastOpenedMs = :ts WHERE id = :id")
  suspend fun updatePdfPage(id: String, page: Int, ts: Long)

  @Query("UPDATE books SET isFavorite = :favorite WHERE id = :id")
  suspend fun setFavorite(id: String, favorite: Boolean)

  @Query("UPDATE books SET readingSeconds = readingSeconds + :deltaSeconds, lastOpenedMs = :ts WHERE id = :id")
  suspend fun addReadingTime(id: String, deltaSeconds: Long, ts: Long)
}

@Dao
interface ChapterDao {
  @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY spineIndex ASC")
  fun observeChapters(bookId: String): Flow<List<ChapterEntity>>

  @Query("SELECT * FROM chapters WHERE bookId = :bookId AND spineIndex <= :maxSpine ORDER BY spineIndex ASC")
  suspend fun getChaptersUpTo(bookId: String, maxSpine: Int): List<ChapterEntity>

  @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY spineIndex ASC")
  suspend fun getAllChapters(bookId: String): List<ChapterEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertChapters(chapters: List<ChapterEntity>)
}

@Dao
interface AnnotationDao {
  @Query("SELECT * FROM annotations WHERE bookId = :bookId ORDER BY chapterIndex ASC, createdAtMs DESC")
  fun observeForBook(bookId: String): Flow<List<AnnotationEntity>>

  @Query("SELECT * FROM annotations ORDER BY createdAtMs DESC")
  fun observeAll(): Flow<List<AnnotationEntity>>

  @Query("SELECT * FROM annotations ORDER BY createdAtMs DESC")
  suspend fun getAllOnce(): List<AnnotationEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(annotation: AnnotationEntity)

  @Query("DELETE FROM annotations WHERE id = :id")
  suspend fun deleteById(id: String)
}

@Dao
interface VocabDao {
  @Query("SELECT * FROM vocabulary ORDER BY nextReviewMs ASC")
  fun observeAll(): Flow<List<VocabEntity>>

  @Query("SELECT * FROM vocabulary ORDER BY createdAtMs DESC")
  suspend fun getAllOnce(): List<VocabEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entry: VocabEntity)

  @Query("DELETE FROM vocabulary WHERE id = :id")
  suspend fun deleteById(id: String)
}

@Dao
interface TranslationCacheDao {
  @Query("SELECT * FROM translation_cache ORDER BY createdAtMs DESC LIMIT 100")
  fun observeHistory(): Flow<List<TranslationCacheEntity>>

  @Query(
    "SELECT * FROM translation_cache WHERE sourceHash = :hash AND sourceLang = :src AND targetLang = :tgt AND providerId = :provider LIMIT 1"
  )
  suspend fun find(hash: String, src: String, tgt: String, provider: String): TranslationCacheEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(entry: TranslationCacheEntity)

  @Query("DELETE FROM translation_cache")
  suspend fun clearAll()
}

@Dao
interface ProviderDao {
  @Query("SELECT * FROM providers ORDER BY kind ASC, isLocal DESC, displayName ASC")
  fun observeAll(): Flow<List<AiProviderEntity>>

  @Query("SELECT * FROM providers")
  suspend fun getAllOnce(): List<AiProviderEntity>

  @Query("SELECT * FROM providers WHERE id = :id LIMIT 1")
  suspend fun getById(id: String): AiProviderEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(provider: AiProviderEntity)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertAllIgnore(providers: List<AiProviderEntity>)
}

@Dao
interface ChatMessageDao {
  @Query("SELECT * FROM chat_messages WHERE bookId = :bookId ORDER BY createdAtMs ASC")
  fun observeForBook(bookId: String): Flow<List<ChatMessageEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(msg: ChatMessageEntity)

  @Query("DELETE FROM chat_messages WHERE bookId = :bookId")
  suspend fun clearForBook(bookId: String)
}

@Dao
interface PrivacyAuditDao {
  @Query("SELECT * FROM privacy_audit ORDER BY timestampMs DESC LIMIT 200")
  fun observeRecent(): Flow<List<PrivacyAuditEntity>>

  @Insert
  suspend fun insert(entry: PrivacyAuditEntity)

  @Query("DELETE FROM privacy_audit")
  suspend fun clearAll()
}

@Dao
interface ReadingSessionDao {
  @Query("SELECT * FROM reading_sessions ORDER BY dayEpoch DESC")
  fun observeAll(): Flow<List<ReadingSessionEntity>>

  @Insert
  suspend fun insert(session: ReadingSessionEntity)
}

@Dao
interface DictionaryDao {
  @Query("SELECT * FROM dictionary_entries WHERE headword LIKE :query || '%' OR definition LIKE '%' || :query || '%' ORDER BY headword ASC LIMIT 60")
  fun search(query: String): Flow<List<DictionaryEntryEntity>>

  @Query("SELECT COUNT(*) FROM dictionary_entries")
  fun observeCount(): Flow<Int>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(entries: List<DictionaryEntryEntity>)

  @Query("DELETE FROM dictionary_entries")
  suspend fun clearAll()
}

@Dao
interface ChapterTranslationDao {
  @Query("SELECT * FROM chapter_translations WHERE bookId = :bookId ORDER BY spineIndex ASC")
  fun observeForBook(bookId: String): Flow<List<ChapterTranslationEntity>>

  @Query("SELECT * FROM chapter_translations WHERE bookId = :bookId AND targetLang = :targetLang ORDER BY spineIndex ASC")
  fun observeForBookAndLang(bookId: String, targetLang: String): Flow<List<ChapterTranslationEntity>>

  @Query("SELECT * FROM chapter_translations WHERE bookId = :bookId AND targetLang = :targetLang ORDER BY spineIndex ASC")
  suspend fun getAllForBookAndLang(bookId: String, targetLang: String): List<ChapterTranslationEntity>

  @Query("SELECT spineIndex FROM chapter_translations WHERE bookId = :bookId AND targetLang = :targetLang")
  suspend fun getTranslatedSpineIndices(bookId: String, targetLang: String): List<Int>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(entry: ChapterTranslationEntity)

  @Query("DELETE FROM chapter_translations WHERE bookId = :bookId AND targetLang = :targetLang")
  suspend fun deleteForBookAndLang(bookId: String, targetLang: String)
}

@Dao
interface NotebookDao {
  @Query("SELECT * FROM notebooks ORDER BY updatedAtMs DESC")
  fun observeAll(): Flow<List<NotebookEntity>>

  @Query("SELECT * FROM notebooks WHERE bookId = :bookId ORDER BY updatedAtMs DESC")
  fun observeForBook(bookId: String): Flow<List<NotebookEntity>>

  @Query("SELECT * FROM notebooks ORDER BY updatedAtMs DESC")
  suspend fun getAllOnce(): List<NotebookEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsert(notebook: NotebookEntity)

  @Query("DELETE FROM notebooks WHERE id = :id")
  suspend fun deleteById(id: String)
}

