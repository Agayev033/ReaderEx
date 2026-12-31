package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.ai.AiNetworkClient
import com.example.data.ai.LocalRagEngine
import com.example.data.ai.RagPassage
import com.example.data.ai.SpoilerMode
import com.example.data.db.AiProviderEntity
import com.example.data.db.AnnotationEntity
import com.example.data.db.AppDatabase
import com.example.data.db.BookEntity
import com.example.data.db.ChapterEntity
import com.example.data.db.ChapterTranslationEntity
import com.example.data.db.ChatMessageEntity
import com.example.data.db.DictionaryEntryEntity
import com.example.data.db.NotebookEntity
import com.example.data.db.PrivacyAuditEntity
import com.example.data.db.ReadingSessionEntity
import com.example.data.db.TranslationCacheEntity
import com.example.data.db.VocabEntity
import com.example.data.reader.DocumentImporter
import com.example.data.reader.ImportResult
import com.example.data.security.SecureCredentialStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/**
 * Single source of truth repository bridging Room DAOs, Keystore secrets, document import,
 * spoiler-aware local RAG, and consented network calls.
 */
class ReaderRepository(context: Context) {
  private val db = AppDatabase.get(context)
  val credentials = SecureCredentialStore(context)
  private val importer = DocumentImporter(context)
  val network = AiNetworkClient(context.applicationContext)

  val books: Flow<List<BookEntity>> = db.bookDao().observeBooks()
  val allAnnotations: Flow<List<AnnotationEntity>> = db.annotationDao().observeAll()
  val vocab: Flow<List<VocabEntity>> = db.vocabDao().observeAll()
  val translationHistory: Flow<List<TranslationCacheEntity>> = db.translationCacheDao().observeHistory()
  val providers: Flow<List<AiProviderEntity>> = db.providerDao().observeAll()
  val privacyAudit: Flow<List<PrivacyAuditEntity>> = db.privacyAuditDao().observeRecent()
  val readingSessions: Flow<List<ReadingSessionEntity>> = db.readingSessionDao().observeAll()
  val dictionaryCount: Flow<Int> = db.dictionaryDao().observeCount()
  val allNotebooks: Flow<List<NotebookEntity>> = db.notebookDao().observeAll()

  fun searchDictionary(query: String): Flow<List<DictionaryEntryEntity>> = db.dictionaryDao().search(query.trim())
  fun observeChapters(bookId: String): Flow<List<ChapterEntity>> = db.chapterDao().observeChapters(bookId)
  fun observeChapterTranslations(bookId: String): Flow<List<ChapterTranslationEntity>> = db.chapterTranslationDao().observeForBook(bookId)
  fun observeChapterTranslationsForLang(bookId: String, targetLang: String): Flow<List<ChapterTranslationEntity>> =
    db.chapterTranslationDao().observeForBookAndLang(bookId, targetLang)
  fun observeAnnotations(bookId: String): Flow<List<AnnotationEntity>> = db.annotationDao().observeForBook(bookId)
  fun observeChat(bookId: String): Flow<List<ChatMessageEntity>> = db.chatMessageDao().observeForBook(bookId)
  fun observeNotebooksForBook(bookId: String): Flow<List<NotebookEntity>> = db.notebookDao().observeForBook(bookId)

  suspend fun saveNotebook(notebook: NotebookEntity) {
    db.notebookDao().upsert(notebook.copy(updatedAtMs = System.currentTimeMillis()))
  }

  suspend fun deleteNotebook(id: String) {
    db.notebookDao().deleteById(id)
  }

  suspend fun getAllNotebooksOnce(): List<NotebookEntity> = db.notebookDao().getAllOnce()

  suspend fun seedDefaultProvidersIfNeeded() {
    val defaults = listOf(
      AiProviderEntity(
        id = "native_llama_local",
        displayName = "Embedded llama.cpp (On-Device GGUF)",
        kind = "AI_CHAT",
        adapterType = "NATIVE_LLAMA",
        endpointUrl = "active://gguf",
        modelName = "Active Installed .gguf",
        isLocal = true,
        isEnabled = false,
      ),
      AiProviderEntity(
        id = "ollama_local",
        displayName = "Ollama (Local)",
        kind = "AI_CHAT",
        adapterType = "OLLAMA",
        endpointUrl = "http://127.0.0.1:11434/v1",
        modelName = "llama3.2",
        isLocal = true,
        isEnabled = true,
      ),
      AiProviderEntity(
        id = "opencode_local",
        displayName = "OpenCode Local (opencode serve)",
        kind = "AI_CHAT",
        adapterType = "OPENCODE_LOCAL",
        endpointUrl = "http://127.0.0.1:4096",
        modelName = "default",
        isLocal = true,
      ),
      AiProviderEntity(
        id = "opencode_cloud",
        displayName = "OpenCode Cloud Inference",
        kind = "AI_CHAT",
        adapterType = "OPENCODE_CLOUD",
        endpointUrl = "https://opencode.ai/inference/openai/v1",
        modelName = "kimi-k3",
        isLocal = false,
      ),
      AiProviderEntity(
        id = "claude",
        displayName = "Anthropic Claude",
        kind = "AI_CHAT",
        adapterType = "CLAUDE",
        endpointUrl = "https://api.anthropic.com/v1",
        modelName = "claude-sonnet-4-20250514",
        isLocal = false,
      ),
      AiProviderEntity(
        id = "gemini",
        displayName = "Google Gemini",
        kind = "AI_CHAT",
        adapterType = "GEMINI",
        endpointUrl = "https://generativelanguage.googleapis.com/v1beta",
        modelName = "gemini-2.5-flash",
        isLocal = false,
      ),
      AiProviderEntity(
        id = "openai",
        displayName = "OpenAI",
        kind = "AI_CHAT",
        adapterType = "OPENAI_COMPAT",
        endpointUrl = "https://api.openai.com/v1",
        modelName = "gpt-4o-mini",
        isLocal = false,
      ),
      AiProviderEntity(
        id = "openrouter",
        displayName = "OpenRouter",
        kind = "AI_CHAT",
        adapterType = "OPENAI_COMPAT",
        endpointUrl = "https://openrouter.ai/api/v1",
        modelName = "anthropic/claude-3.5-sonnet",
        isLocal = false,
      ),
      AiProviderEntity(
        id = "deepl",
        displayName = "DeepL Translator",
        kind = "TRANSLATION",
        adapterType = "DEEPL",
        endpointUrl = "https://api-free.deepl.com",
        modelName = "default",
        isLocal = false,
      ),
      AiProviderEntity(
        id = "google_translate",
        displayName = "Google Translate",
        kind = "TRANSLATION",
        adapterType = "GOOGLE_TRANSLATE",
        endpointUrl = "https://translation.googleapis.com/language/translate/v2",
        modelName = "default",
        isLocal = false,
      ),
      AiProviderEntity(
        id = "azure_translate",
        displayName = "Azure AI Translator",
        kind = "TRANSLATION",
        adapterType = "AZURE_TRANSLATE",
        endpointUrl = "https://api.cognitive.microsofttranslator.com",
        modelName = "default",
        isLocal = false,
      ),
      AiProviderEntity(
        id = "llama_server_local",
        displayName = "llama.cpp Server (Local HTTP)",
        kind = "AI_CHAT",
        adapterType = "OPENAI_COMPAT",
        endpointUrl = "http://127.0.0.1:8080/v1",
        modelName = "local-gguf",
        isLocal = true,
        isEnabled = false,
      ),
      AiProviderEntity(
        id = "yandex",
        displayName = "Yandex Translate",
        kind = "TRANSLATION",
        adapterType = "YANDEX",
        endpointUrl = "https://translate.api.cloud.yandex.net",
        modelName = "default",
        isLocal = false,
      ),
    )
    db.providerDao().insertAllIgnore(defaults)
  }

  suspend fun activateLocalGgufProvider(
    model: com.example.data.ai.InstalledGgufModel,
    nativeAvailable: Boolean,
  ) {
    val existingNative = db.providerDao().getById("native_llama_local")
    db.providerDao().upsert(
      (existingNative ?: AiProviderEntity(
        id = "native_llama_local",
        displayName = "Embedded llama.cpp (On-Device GGUF)",
        kind = "AI_CHAT",
        adapterType = "NATIVE_LLAMA",
        endpointUrl = model.filePath,
        modelName = model.displayName,
        isLocal = true,
        isEnabled = nativeAvailable,
      )).copy(
        endpointUrl = model.filePath,
        modelName = model.displayName,
        isEnabled = nativeAvailable,
        lastTestStatus = if (nativeAvailable) "Active GGUF ready (in-app JNI)" else "Downloaded (awaiting libreaderex_llama.so)",
      )
    )
    val existingServer = db.providerDao().getById("llama_server_local")
    if (existingServer != null) {
      db.providerDao().upsert(
        existingServer.copy(
          modelName = model.displayName,
          isEnabled = !nativeAvailable,
          lastTestStatus = if (nativeAvailable) "Configured: ${model.displayName}" else "Point llama-server to ${model.fileName}",
        )
      )
    }
  }

  private suspend fun persistImportedBook(result: ImportResult): ImportResult {
    if (result is ImportResult.Success) {
      try {
        db.bookDao().insertBook(result.book)
        db.chapterDao().insertChapters(result.chapters)
      } catch (t: Throwable) {
        runCatching { db.bookDao().deleteBookById(result.book.id) }
        runCatching { File(result.book.filePath).delete() }
        throw t
      }
    }
    return result
  }

  suspend fun importBook(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
    val existingBySha = db.bookDao().getAllBooksOnce().associateBy { it.sha256 }
    val result = importer.importFromUri(uri) { sha -> existingBySha[sha] }
    persistImportedBook(result)
  }

  suspend fun importOpdsBookFile(
    tempFile: File,
    title: String,
    author: String,
    format: String,
  ): ImportResult = withContext(Dispatchers.IO) {
    val existingBySha = db.bookDao().getAllBooksOnce().associateBy { it.sha256 }
    val safeName = title.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifBlank { "catalog_book" }
    val result = importer.importDownloadedFile(
      sourceFile = tempFile,
      displayName = "$safeName.${format.lowercase()}",
      formatHint = format,
      overrideAuthor = author.ifBlank { null },
      overrideShelf = "OPDS Catalog",
      existingShaLookup = { sha -> existingBySha[sha] },
    )
    persistImportedBook(result)
  }

  suspend fun loadSampleBook(): ImportResult = withContext(Dispatchers.IO) {
    val existingBySha = db.bookDao().getAllBooksOnce().associateBy { it.sha256 }
    val result = importer.importBundledPublicDomainSample { sha -> existingBySha[sha] }
    persistImportedBook(result)
  }

  suspend fun deleteBook(book: BookEntity) = withContext(Dispatchers.IO) {
    db.bookDao().deleteBookById(book.id)
    runCatching { File(book.filePath).delete() }
  }

  suspend fun toggleFavorite(book: BookEntity) {
    db.bookDao().setFavorite(book.id, !book.isFavorite)
  }

  suspend fun updateBookMetadata(
    book: BookEntity,
    title: String,
    author: String,
    shelf: String,
    tags: String,
    isFinished: Boolean,
    accentColorHex: String,
  ) {
    val cleanTitle = title.trim().ifBlank { book.title }.take(180)
    val cleanAuthor = author.trim().take(120)
    val cleanShelf = shelf.trim().ifBlank { "General" }.take(40)
    val cleanTags = tags
      .split(",")
      .map { it.trim().take(32) }
      .filter { it.isNotBlank() }
      .distinctBy { it.lowercase() }
      .take(12)
      .joinToString(", ")
    val cleanHex = if (Regex("^#[0-9A-Fa-f]{6}$").matches(accentColorHex.trim())) {
      accentColorHex.trim().uppercase()
    } else {
      book.accentColorHex
    }
    db.bookDao().updateBook(
      book.copy(
        title = cleanTitle,
        author = cleanAuthor,
        shelf = cleanShelf,
        tags = cleanTags,
        isFinished = isFinished,
        accentColorHex = cleanHex,
      )
    )
  }

  suspend fun updatePosition(bookId: String, chapter: Int, scroll: Float = 0f) {
    db.bookDao().updateReadingPosition(bookId, chapter, scroll, System.currentTimeMillis())
  }

  suspend fun updatePdfPage(bookId: String, page: Int) {
    db.bookDao().updatePdfPage(bookId, page, System.currentTimeMillis())
  }

  suspend fun recordReadingSeconds(bookId: String, seconds: Long) {
    if (seconds < 5) return
    val now = System.currentTimeMillis()
    db.bookDao().addReadingTime(bookId, seconds, now)
    db.readingSessionDao().insert(
      ReadingSessionEntity(
        bookId = bookId,
        durationSeconds = seconds,
        dayEpoch = now / 86_400_000L,
        timestampMs = now,
      )
    )
  }

  suspend fun addAnnotation(
    bookId: String,
    chapterIndex: Int,
    chapterTitle: String,
    quote: String,
    note: String,
    color: String,
    style: String,
  ) {
    db.annotationDao().insert(
      AnnotationEntity(
        id = UUID.randomUUID().toString(),
        bookId = bookId,
        chapterIndex = chapterIndex,
        chapterTitle = chapterTitle,
        quote = quote.trim(),
        note = note.trim(),
        color = color,
        style = style,
      )
    )
  }

  suspend fun deleteAnnotation(id: String) = db.annotationDao().deleteById(id)

  suspend fun addVocab(
    word: String,
    translation: String,
    context: String = "",
    phonetic: String = "",
    sourceLang: String = "en",
    targetLang: String = "az",
    bookTitle: String = "",
  ) {
    db.vocabDao().upsert(
      VocabEntity(
        id = UUID.randomUUID().toString(),
        word = word.trim(),
        translation = translation.trim(),
        context = context.trim(),
        phonetic = phonetic.trim(),
        sourceLang = sourceLang,
        targetLang = targetLang,
        bookTitle = bookTitle,
      )
    )
  }

  suspend fun getVocabOnce(): List<VocabEntity> = db.vocabDao().getAllOnce()

  suspend fun importVocabRaw(raw: String): Result<Int> =
    VocabDeckSerializer.importFromRaw(raw).map { cards -> importVocabCards(cards) }

  suspend fun importVocabCards(cards: List<VocabEntity>): Int = withContext(Dispatchers.IO) {
    val existingKeys = db.vocabDao().getAllOnce()
      .map { it.word.trim().lowercase() to it.targetLang.trim().lowercase() }
      .toHashSet()
    var inserted = 0
    cards.forEach { card ->
      val key = card.word.trim().lowercase() to card.targetLang.trim().lowercase()
      if (existingKeys.add(key)) {
        db.vocabDao().upsert(card)
        inserted++
      }
    }
    inserted
  }

  /** SM-2 Spaced Repetition rating: quality 0=Again, 3=Hard, 4=Good, 5=Easy */
  suspend fun reviewVocab(entry: VocabEntity, quality: Int) {
    val update = Sm2Scheduler.computeNext(
      currentRepetitions = entry.repetitions,
      currentIntervalDays = entry.intervalDays,
      currentEaseFactor = entry.easeFactor,
      quality = quality,
    )
    db.vocabDao().upsert(
      entry.copy(
        repetitions = update.repetitions,
        intervalDays = update.intervalDays,
        easeFactor = update.easeFactor,
        nextReviewMs = update.nextReviewMs,
      )
    )
  }

  suspend fun deleteVocab(id: String) = db.vocabDao().deleteById(id)

  suspend fun retrieveRagPassages(
    bookId: String,
    query: String,
    spoilerMode: SpoilerMode,
    currentChapterIndex: Int,
  ): List<RagPassage> {
    val chapters = db.chapterDao().getAllChapters(bookId)
    return LocalRagEngine.retrieve(chapters, query, spoilerMode, currentChapterIndex, maxResults = 3)
  }

  suspend fun saveChatMessage(msg: ChatMessageEntity) = db.chatMessageDao().insert(msg)
  suspend fun clearChat(bookId: String) = db.chatMessageDao().clearForBook(bookId)

  suspend fun getChaptersOnce(bookId: String): List<ChapterEntity> = db.chapterDao().getAllChapters(bookId)

  suspend fun getTranslatedSpineIndices(bookId: String, targetLang: String): Set<Int> =
    db.chapterTranslationDao().getTranslatedSpineIndices(bookId, targetLang).toSet()

  suspend fun getChapterTranslationsOnce(bookId: String, targetLang: String): List<ChapterTranslationEntity> =
    db.chapterTranslationDao().getAllForBookAndLang(bookId, targetLang)

  suspend fun saveChapterTranslation(entry: ChapterTranslationEntity) =
    db.chapterTranslationDao().upsert(entry)

  suspend fun clearBookTranslations(bookId: String, targetLang: String) =
    db.chapterTranslationDao().deleteForBookAndLang(bookId, targetLang)

  suspend fun findCachedTranslation(text: String, src: String, tgt: String, providerId: String): TranslationCacheEntity? =
    db.translationCacheDao().find(sha256Short(text), src, tgt, providerId)

  suspend fun cacheTranslation(text: String, translated: String, src: String, tgt: String, providerId: String) {
    db.translationCacheDao().insert(
      TranslationCacheEntity(
        sourceHash = sha256Short(text),
        sourceText = text,
        translatedText = translated,
        sourceLang = src,
        targetLang = tgt,
        providerId = providerId,
      )
    )
  }

  suspend fun saveProvider(provider: AiProviderEntity, newSecretKey: String?) {
    if (newSecretKey != null) {
      credentials.putSecret(provider.id, newSecretKey)
    }
    db.providerDao().upsert(provider.copy(hasSecretKey = credentials.hasSecret(provider.id)))
  }

  suspend fun updateProviderTestStatus(provider: AiProviderEntity, status: String) {
    db.providerDao().upsert(provider.copy(lastTestStatus = status))
  }

  suspend fun logPrivacyEvent(
    provider: AiProviderEntity,
    task: String,
    bookTitle: String,
    bytesSent: Long,
    status: String,
  ) {
    logNetworkEvent(
      providerId = provider.id,
      providerLabel = provider.displayName,
      isLocal = provider.isLocal,
      task = task,
      subject = bookTitle,
      bytesSent = bytesSent,
      status = status,
    )
  }

  suspend fun logNetworkEvent(
    providerId: String,
    providerLabel: String,
    isLocal: Boolean,
    task: String,
    subject: String,
    bytesSent: Long,
    status: String,
  ) {
    db.privacyAuditDao().insert(
      PrivacyAuditEntity(
        providerId = providerId,
        providerLabel = providerLabel,
        isLocal = isLocal,
        task = task,
        bookTitle = subject,
        bytesSent = bytesSent,
        status = status,
      )
    )
  }

  suspend fun clearPrivacyAudit() = db.privacyAuditDao().clearAll()

  suspend fun getAllBooksOnce(): List<BookEntity> = db.bookDao().getAllBooksOnce()
  suspend fun getAllAnnotationsOnce(): List<AnnotationEntity> = db.annotationDao().getAllOnce()
  suspend fun getAllVocabOnce(): List<VocabEntity> = db.vocabDao().getAllOnce()

  /**
   * Imports an offline dictionary from tab-delimited text (`word\tdefinition[\tphonetic]`)
   * or JSON array (`[{"word":"...","definition":"...","phonetic":"...","lang":"..."}]`).
   */
  suspend fun importDictionaryRaw(rawText: String, sourceName: String): Int = withContext(Dispatchers.IO) {
    val entries = mutableListOf<DictionaryEntryEntity>()
    val trimmed = rawText.trim()
    if (trimmed.startsWith("[")) {
      val arr = org.json.JSONArray(trimmed)
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val hw = obj.optString("word").ifBlank { obj.optString("headword") }.trim()
        val def = obj.optString("definition").ifBlank { obj.optString("meaning") }.trim()
        if (hw.isNotEmpty() && def.isNotEmpty()) {
          entries.add(
            DictionaryEntryEntity(
              headword = hw,
              phonetic = obj.optString("phonetic").trim(),
              definition = def,
              language = obj.optString("lang", "en").trim().ifBlank { "en" },
              sourceName = sourceName,
            )
          )
        }
      }
    } else {
      trimmed.lineSequence().forEach { line ->
        val clean = line.trim()
        if (clean.isEmpty() || clean.startsWith("#")) return@forEach
        val parts = clean.split('\t')
        if (parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
          entries.add(
            DictionaryEntryEntity(
              headword = parts[0].trim(),
              definition = parts[1].trim(),
              phonetic = parts.getOrNull(2)?.trim().orEmpty(),
              sourceName = sourceName,
            )
          )
        }
      }
    }
    if (entries.isNotEmpty()) db.dictionaryDao().insertAll(entries)
    entries.size
  }

  /**
   * Imports a Yomitan / Yomichan `.zip` offline dictionary (`index.json` + `term_bank_*.json`).
   */
  suspend fun importDictionaryZip(zipFile: File, fallbackTitle: String): Int = withContext(Dispatchers.IO) {
    val entries = com.example.data.reader.YomitanDictionaryParser.parseZip(zipFile, fallbackTitle)
    importDictionaryEntries(entries)
  }

  suspend fun importDictionaryEntries(entries: List<DictionaryEntryEntity>): Int = withContext(Dispatchers.IO) {
    if (entries.isEmpty()) return@withContext 0
    entries.chunked(500).forEach { chunk ->
      db.dictionaryDao().insertAll(chunk)
    }
    entries.size
  }

  suspend fun clearDictionary() = db.dictionaryDao().clearAll()

  suspend fun inspectBackupJson(decryptedJson: String): com.example.data.reader.ExportManager.BackupPreview =
    withContext(Dispatchers.IO) {
      val localBookIds = db.bookDao().getAllBooksOnce().map { it.id }.toSet()
      com.example.data.reader.ExportManager.inspectBackup(decryptedJson, localBookIds)
    }

  /**
   * Restores vocabulary cards and annotations belonging to existing local books from decrypted backup JSON.
   */
  suspend fun restoreBackupJson(decryptedJson: String): Pair<Int, Int> = withContext(Dispatchers.IO) {
    val root = org.json.JSONObject(decryptedJson)
    val localBookIds = db.bookDao().getAllBooksOnce().map { it.id }.toSet()
    var restoredVocab = 0
    var restoredAnnotations = 0

    root.optJSONArray("vocabulary")?.let { arr ->
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val word = obj.optString("word")
        val translation = obj.optString("translation")
        if (word.isBlank() || translation.isBlank()) continue
        db.vocabDao().upsert(
          VocabEntity(
            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
            word = word.trim().take(160),
            translation = translation.trim().take(400),
            context = obj.optString("context").trim().take(500),
            sourceLang = obj.optString("sourceLang", "en").trim().lowercase().ifBlank { "en" }.take(12),
            targetLang = obj.optString("targetLang", "az").trim().lowercase().ifBlank { "az" }.take(12),
            intervalDays = obj.optInt("intervalDays", 0).coerceIn(0, 3650),
            easeFactor = obj.optDouble("easeFactor", 2.5).toFloat().coerceIn(1.3f, 3.5f),
            repetitions = obj.optInt("repetitions", 0).coerceIn(0, 1000),
            nextReviewMs = obj.optLong("nextReviewMs", System.currentTimeMillis()),
          )
        )
        restoredVocab++
      }
    }

    root.optJSONArray("annotations")?.let { arr ->
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val bookId = obj.optString("bookId")
        val quote = obj.optString("quote")
        if (bookId !in localBookIds || quote.isBlank()) continue
        db.annotationDao().insert(
          AnnotationEntity(
            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
            bookId = bookId,
            chapterIndex = obj.optInt("chapterIndex", 0),
            chapterTitle = obj.optString("chapterTitle", "Chapter"),
            quote = quote,
            note = obj.optString("note"),
            color = obj.optString("color", "amber"),
            style = obj.optString("style", "highlight"),
          )
        )
        restoredAnnotations++
      }
    }
    restoredVocab to restoredAnnotations
  }

  private fun sha256Short(text: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(text.trim().toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }.take(32)
  }
}
