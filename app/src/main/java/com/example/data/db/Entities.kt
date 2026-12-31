package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "books",
  indices = [Index(value = ["sha256"], unique = true)]
)
data class BookEntity(
  @PrimaryKey val id: String,
  val title: String,
  val author: String = "",
  val format: String, // EPUB, PDF, TXT, MD, HTML
  val sha256: String,
  val filePath: String,
  val fileSizeBytes: Long = 0L,
  val shelf: String = "General",
  val tags: String = "", // comma-separated
  val currentChapter: Int = 0,
  val totalChapters: Int = 1,
  val currentPage: Int = 0,
  val totalPages: Int = 1,
  val scrollFraction: Float = 0f,
  val totalWords: Int = 0,
  val readingSeconds: Long = 0L,
  val isFavorite: Boolean = false,
  val isFinished: Boolean = false,
  val accentColorHex: String = "#1E4D45",
  val addedAtMs: Long = System.currentTimeMillis(),
  val lastOpenedMs: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "chapters",
  foreignKeys = [
    ForeignKey(
      entity = BookEntity::class,
      parentColumns = ["id"],
      childColumns = ["bookId"],
      onDelete = ForeignKey.CASCADE
    )
  ],
  indices = [Index(value = ["bookId", "spineIndex"], unique = true)]
)
data class ChapterEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val bookId: String,
  val spineIndex: Int,
  val title: String,
  val plainText: String,
  val sanitizedHtml: String,
  val wordCount: Int,
)

@Entity(
  tableName = "annotations",
  foreignKeys = [
    ForeignKey(
      entity = BookEntity::class,
      parentColumns = ["id"],
      childColumns = ["bookId"],
      onDelete = ForeignKey.CASCADE
    )
  ],
  indices = [Index(value = ["bookId"])]
)
data class AnnotationEntity(
  @PrimaryKey val id: String,
  val bookId: String,
  val chapterIndex: Int,
  val chapterTitle: String,
  val quote: String,
  val note: String = "",
  val color: String = "amber", // amber, teal, rose, sage
  val style: String = "highlight", // highlight, underline, strikethrough
  val tags: String = "",
  val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "vocabulary")
data class VocabEntity(
  @PrimaryKey val id: String,
  val word: String,
  val translation: String,
  val context: String = "",
  val phonetic: String = "",
  val sourceLang: String = "en",
  val targetLang: String = "az",
  val bookTitle: String = "",
  val intervalDays: Int = 0,
  val easeFactor: Float = 2.5f,
  val repetitions: Int = 0,
  val nextReviewMs: Long = System.currentTimeMillis(),
  val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "translation_cache",
  indices = [Index(value = ["sourceHash", "sourceLang", "targetLang", "providerId"], unique = true)]
)
data class TranslationCacheEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val sourceHash: String,
  val sourceText: String,
  val translatedText: String,
  val sourceLang: String,
  val targetLang: String,
  val providerId: String,
  val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "providers")
data class AiProviderEntity(
  @PrimaryKey val id: String,
  val displayName: String,
  val kind: String, // AI_CHAT, TRANSLATION
  val adapterType: String, // OPENAI_COMPAT, CLAUDE, GEMINI, OLLAMA, OPENCODE_CLOUD, OPENCODE_LOCAL, DEEPL, GOOGLE_TRANSLATE, AZURE_TRANSLATE, YANDEX
  val endpointUrl: String,
  val modelName: String,
  val isLocal: Boolean,
  val isEnabled: Boolean = false,
  val hasSecretKey: Boolean = false,
  val lastTestStatus: String = "Not tested",
)

@Entity(
  tableName = "chat_messages",
  indices = [Index(value = ["bookId"])]
)
data class ChatMessageEntity(
  @PrimaryKey val id: String,
  val bookId: String,
  val role: String, // user, assistant
  val content: String,
  val providerLabel: String = "",
  val citationsSummary: String = "",
  val spoilerMode: String = "CURRENT_CHAPTER",
  val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "privacy_audit")
data class PrivacyAuditEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val providerId: String,
  val providerLabel: String,
  val isLocal: Boolean,
  val task: String,
  val bookTitle: String = "",
  val bytesSent: Long = 0L,
  val status: String = "OK",
  val timestampMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "reading_sessions")
data class ReadingSessionEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val bookId: String,
  val durationSeconds: Long,
  val dayEpoch: Long,
  val timestampMs: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "dictionary_entries",
  indices = [Index(value = ["headword"])]
)
data class DictionaryEntryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val headword: String,
  val phonetic: String = "",
  val definition: String,
  val language: String = "en",
  val sourceName: String = "User Dictionary",
)

@Entity(
  tableName = "chapter_translations",
  foreignKeys = [
    ForeignKey(
      entity = BookEntity::class,
      parentColumns = ["id"],
      childColumns = ["bookId"],
      onDelete = ForeignKey.CASCADE
    )
  ],
  indices = [Index(value = ["bookId", "spineIndex", "targetLang"], unique = true)]
)
data class ChapterTranslationEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val bookId: String,
  val spineIndex: Int,
  val sourceLang: String,
  val targetLang: String,
  val providerId: String,
  val translatedTitle: String,
  val translatedText: String,
  val updatedAtMs: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "notebooks",
  indices = [Index(value = ["bookId"])]
)
data class NotebookEntity(
  @PrimaryKey val id: String,
  val bookId: String? = null,
  val title: String,
  val markdownContent: String = "",
  val inkStrokesJson: String = "[]",
  val createdAtMs: Long = System.currentTimeMillis(),
  val updatedAtMs: Long = System.currentTimeMillis(),
)

