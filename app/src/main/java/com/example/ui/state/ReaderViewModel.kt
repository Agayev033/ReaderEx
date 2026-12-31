package com.example.ui.state

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.GgufInspection
import com.example.data.ai.GgufMetadataParser
import com.example.data.ai.InstalledGgufModel
import com.example.data.ai.LocalModelManager
import com.example.data.ai.ModelInstallProgress
import com.example.data.ai.RagPassage
import com.example.data.ai.SpoilerMode
import com.example.data.audio.TtsManager
import com.example.data.audio.TtsUiState
import com.example.data.db.AiProviderEntity
import com.example.data.db.AnnotationEntity
import com.example.data.db.BookEntity
import com.example.data.db.ChapterEntity
import com.example.data.db.ChapterTranslationEntity
import com.example.data.db.ChatMessageEntity
import com.example.data.db.DictionaryEntryEntity
import com.example.data.db.PrivacyAuditEntity
import com.example.data.db.ReadingSessionEntity
import com.example.data.db.TranslationCacheEntity
import com.example.data.db.VocabEntity
import com.example.data.reader.BookTranslationChunker
import com.example.data.reader.ExportManager
import com.example.data.reader.ImportResult
import com.example.data.reader.OpdsEntry
import com.example.data.reader.OpdsLink
import com.example.data.reader.OpdsNetworkClient
import com.example.data.repository.ReaderRepository
import com.example.data.sync.WebDavConfig
import com.example.data.sync.WebDavSyncClient
import com.example.ui.components.BookTranslationJobState
import com.example.ui.components.OpdsUiState
import com.example.ui.screens.ReadingDisplayMode
import com.example.ui.theme.ReaderThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

enum class AppSection(val label: String) {
  LIBRARY("Library"),
  TRANSLATOR("Translate"),
  AI_STUDIO("AI Studio"),
  VOCABULARY("Vocab"),
  STATS("Stats"),
  SETTINGS("Settings"),
}

data class ReaderAppearance(
  val themeMode: ReaderThemeMode = ReaderThemeMode.LIGHT,
  val fontSizeSp: Int = 18,
  val lineHeight: Float = 1.65f,
  val horizontalPaddingPx: Int = 24,
  val fontFamilyCss: String = "Georgia, serif",
  val writingMode: String = "LTR",
  val paginatedMode: Boolean = false,
  val readingRulerEnabled: Boolean = false,
  val bionicReadingEnabled: Boolean = false,
  val useCustomColors: Boolean = false,
  val customBgHex: String = "#FBF7EF",
  val customFgHex: String = "#1E1C18",
  val customAccentHex: String = "#1E4D45",
) {
  val effectiveBgHex: String
    get() = if (useCustomColors && ReaderAppearanceStore.isValidHexColor(customBgHex)) customBgHex else themeMode.bgHex
  val effectiveFgHex: String
    get() = if (useCustomColors && ReaderAppearanceStore.isValidHexColor(customFgHex)) customFgHex else themeMode.fgHex
  val effectiveAccentHex: String
    get() = if (useCustomColors && ReaderAppearanceStore.isValidHexColor(customAccentHex)) customAccentHex else themeMode.accentHex
}

data class PendingConsentRequest(
  val provider: AiProviderEntity,
  val task: String,
  val bookTitle: String,
  val previewText: String,
  val byteCount: Long,
  val onApproved: suspend () -> Unit,
)

data class TranslationUiResult(
  val sourceText: String = "",
  val translatedText: String = "",
  val providerLabel: String = "",
  val fromCache: Boolean = false,
  val isLoading: Boolean = false,
  val error: String? = null,
)

data class PendingBackupRestore(
  val decryptedJson: String,
  val preview: ExportManager.BackupPreview,
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ReaderViewModel(app: Application) : AndroidViewModel(app) {
  val repository = ReaderRepository(app)
  val ttsManager = TtsManager(app)

  private val _section = MutableStateFlow(AppSection.LIBRARY)
  val section: StateFlow<AppSection> = _section.asStateFlow()

  private val _activeBookId = MutableStateFlow<String?>(null)
  val activeBookId: StateFlow<String?> = _activeBookId.asStateFlow()

  private val _aiSelectedBookId = MutableStateFlow<String?>(null)
  val aiSelectedBookId: StateFlow<String?> = _aiSelectedBookId.asStateFlow()

  private val _spoilerMode = MutableStateFlow(SpoilerMode.CURRENT_CHAPTER)
  val spoilerMode: StateFlow<SpoilerMode> = _spoilerMode.asStateFlow()

  private val _appearance = MutableStateFlow(ReaderAppearanceStore.loadAppearance(app))
  val appearance: StateFlow<ReaderAppearance> = _appearance.asStateFlow()

  private val _darkAppTheme = MutableStateFlow<Boolean?>(ReaderAppearanceStore.loadDarkAppThemeOverride(app))
  val darkAppTheme: StateFlow<Boolean?> = _darkAppTheme.asStateFlow()

  private val _bannerMessage = MutableStateFlow<String?>(null)
  val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

  private val _pendingConsent = MutableStateFlow<PendingConsentRequest?>(null)
  val pendingConsent: StateFlow<PendingConsentRequest?> = _pendingConsent.asStateFlow()

  private val _translationResult = MutableStateFlow(TranslationUiResult())
  val translationResult: StateFlow<TranslationUiResult> = _translationResult.asStateFlow()

  private val _aiBusy = MutableStateFlow(false)
  val aiBusy: StateFlow<Boolean> = _aiBusy.asStateFlow()

  private val _aiError = MutableStateFlow<String?>(null)
  val aiError: StateFlow<String?> = _aiError.asStateFlow()

  private val _lastRagPassages = MutableStateFlow<List<RagPassage>>(emptyList())
  val lastRagPassages: StateFlow<List<RagPassage>> = _lastRagPassages.asStateFlow()

  private val _dictionaryQuery = MutableStateFlow("")
  val dictionaryQuery: StateFlow<String> = _dictionaryQuery.asStateFlow()

  private val _ggufInspection = MutableStateFlow<Pair<String, GgufInspection>?>(null)
  val ggufInspection: StateFlow<Pair<String, GgufInspection>?> = _ggufInspection.asStateFlow()

  private val _translatorPrefill = MutableStateFlow("")
  val translatorPrefill: StateFlow<String> = _translatorPrefill.asStateFlow()

  private val _aiPrefill = MutableStateFlow("")
  val aiPrefill: StateFlow<String> = _aiPrefill.asStateFlow()

  private val opdsClient = OpdsNetworkClient()
  private val _opdsState = MutableStateFlow(OpdsUiState())
  val opdsState: StateFlow<OpdsUiState> = _opdsState.asStateFlow()

  private val _pendingBackupRestore = MutableStateFlow<PendingBackupRestore?>(null)
  val pendingBackupRestore: StateFlow<PendingBackupRestore?> = _pendingBackupRestore.asStateFlow()

  private val _translateSelectedBookId = MutableStateFlow<String?>(null)
  val translateSelectedBookId: StateFlow<String?> = _translateSelectedBookId.asStateFlow()

  private val _translateTargetLang = MutableStateFlow("az")
  val translateTargetLang: StateFlow<String> = _translateTargetLang.asStateFlow()

  private val _bookTranslationJobState = MutableStateFlow(BookTranslationJobState())
  val bookTranslationJobState: StateFlow<BookTranslationJobState> = _bookTranslationJobState.asStateFlow()

  private val _initialReaderDisplayMode = MutableStateFlow(ReadingDisplayMode.ORIGINAL)
  val initialReaderDisplayMode: StateFlow<ReadingDisplayMode> = _initialReaderDisplayMode.asStateFlow()

  private val _preferredReaderLang = MutableStateFlow<String?>(null)
  val preferredReaderLang: StateFlow<String?> = _preferredReaderLang.asStateFlow()

  private val _installedModels = MutableStateFlow(LocalModelManager.loadInstalled(app))
  val installedModels: StateFlow<List<InstalledGgufModel>> = _installedModels.asStateFlow()

  private val _activeModelId = MutableStateFlow(LocalModelManager.loadActiveModelId(app))
  val activeModelId: StateFlow<String?> = _activeModelId.asStateFlow()

  private val _modelInstallProgress = MutableStateFlow(ModelInstallProgress())
  val modelInstallProgress: StateFlow<ModelInstallProgress> = _modelInstallProgress.asStateFlow()

  private val _availableStorageBytes = MutableStateFlow(LocalModelManager.availableStorageBytes(app))
  val availableStorageBytes: StateFlow<Long> = _availableStorageBytes.asStateFlow()

  private val _appLanguageCode = MutableStateFlow(AppLanguageStore.loadSavedLanguageCode(app))
  val appLanguageCode: StateFlow<String> = _appLanguageCode.asStateFlow()

  private val _webDavConfig = MutableStateFlow(
    WebDavSyncClient.loadConfig(app, repository.credentials.hasSecret(WebDavSyncClient.CREDENTIAL_ID))
  )
  val webDavConfig: StateFlow<WebDavConfig> = _webDavConfig.asStateFlow()

  private val _webDavBusy = MutableStateFlow(false)
  val webDavBusy: StateFlow<Boolean> = _webDavBusy.asStateFlow()

  private var fullBookJob: Job? = null
  private var modelInstallJob: Job? = null

  val coordinator: SyncAndSpeechCoordinator by lazy {
    SyncAndSpeechCoordinator(
      app = getApplication(),
      scope = viewModelScope,
      repository = repository,
      ttsManager = ttsManager,
      onBanner = { msg -> _bannerMessage.value = msg },
      onRestorePreview = { env, pass -> prepareBackupRestorePreview(env, pass) },
      buildEncryptedBackup = { pass -> buildEncryptedBackup(pass) },
    )
  }

  val deviceRamMb: Long by lazy {
    val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    am?.getMemoryInfo(memInfo)
    if (memInfo.totalMem > 0) memInfo.totalMem / (1024L * 1024L) else 8_192L
  }

  val deviceSpecProfile: com.example.data.ai.DeviceSpecProfile
    get() = com.example.data.ai.RecommendedGgufCatalog.inspectDeviceSpecs(
      context = getApplication(),
      ramMb = deviceRamMb,
      freeStorageBytes = _availableStorageBytes.value,
    )

  fun setAppLanguage(code: String) {
    val app = getApplication<Application>()
    AppLanguageStore.saveLanguageCode(app, code)
    _appLanguageCode.value = AppLanguageStore.loadSavedLanguageCode(app)
    val resolved = AppLanguageCatalog.resolveEffectiveCode(_appLanguageCode.value)
    if (resolved != "en") {
      _translateTargetLang.value = resolved
    }
    val label = AppLanguageCatalog.findByCode(_appLanguageCode.value)?.nativeName ?: "System"
    _bannerMessage.value = "App language: $label"
  }

  val ttsState: StateFlow<TtsUiState> = ttsManager.state

  val dictionaryCount: StateFlow<Int> =
    repository.dictionaryCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

  val dictionaryResults: StateFlow<List<DictionaryEntryEntity>> =
    _dictionaryQuery.flatMapLatest { q ->
      if (q.isBlank()) flowOf(emptyList()) else repository.searchDictionary(q)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val books: StateFlow<List<BookEntity>> =
    repository.books.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val allAnnotations: StateFlow<List<AnnotationEntity>> =
    repository.allAnnotations.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val vocab: StateFlow<List<VocabEntity>> =
    repository.vocab.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val translationHistory: StateFlow<List<TranslationCacheEntity>> =
    repository.translationHistory.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val providers: StateFlow<List<AiProviderEntity>> =
    repository.providers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val privacyAudit: StateFlow<List<PrivacyAuditEntity>> =
    repository.privacyAudit.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val readingSessions: StateFlow<List<ReadingSessionEntity>> =
    repository.readingSessions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val activeChapters: StateFlow<List<ChapterEntity>> =
    _activeBookId.flatMapLatest { id ->
      if (id == null) flowOf(emptyList()) else repository.observeChapters(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val activeBookTranslations: StateFlow<List<ChapterTranslationEntity>> =
    _activeBookId.flatMapLatest { id ->
      if (id == null) flowOf(emptyList()) else repository.observeChapterTranslations(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val translateBookTranslations: StateFlow<List<ChapterTranslationEntity>> =
    kotlinx.coroutines.flow.combine(_translateSelectedBookId, _translateTargetLang, books) { bookId, lang, allBooks ->
      val resolvedId = bookId ?: allBooks.firstOrNull { it.format != "PDF" && it.format != "CBZ" }?.id
      resolvedId to lang
    }.flatMapLatest { (bookId, lang) ->
      if (bookId == null) flowOf(emptyList())
      else repository.observeChapterTranslationsForLang(bookId, lang)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val activeBookAnnotations: StateFlow<List<AnnotationEntity>> =
    _activeBookId.flatMapLatest { id ->
      if (id == null) flowOf(emptyList()) else repository.observeAnnotations(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val aiChatMessages: StateFlow<List<ChatMessageEntity>> =
    _aiSelectedBookId.flatMapLatest { id ->
      if (id == null) flowOf(emptyList()) else repository.observeChat(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  init {
    viewModelScope.launch {
      repository.seedDefaultProvidersIfNeeded()
    }
  }

  fun selectSection(section: AppSection) {
    _section.value = section
    if (_aiSelectedBookId.value == null && books.value.isNotEmpty()) {
      _aiSelectedBookId.value = books.value.first().id
    }
  }

  fun openBook(
    bookId: String,
    mode: ReadingDisplayMode = ReadingDisplayMode.ORIGINAL,
    preferredLang: String? = null,
  ) {
    _initialReaderDisplayMode.value = mode
    _preferredReaderLang.value = preferredLang
    _activeBookId.value = bookId
    _aiSelectedBookId.value = bookId
    _translateSelectedBookId.value = bookId
  }

  fun closeBook() {
    ttsManager.stop()
    _activeBookId.value = null
    _initialReaderDisplayMode.value = ReadingDisplayMode.ORIGINAL
    _preferredReaderLang.value = null
  }

  fun selectTranslateBook(bookId: String) {
    _translateSelectedBookId.value = bookId
  }

  fun setTranslateTargetLang(lang: String) {
    _translateTargetLang.value = lang
  }

  fun selectAiBook(bookId: String) {
    _aiSelectedBookId.value = bookId
  }

  fun setSpoilerMode(mode: SpoilerMode) {
    _spoilerMode.value = mode
  }

  fun updateAppearance(transform: (ReaderAppearance) -> ReaderAppearance) {
    val updated = transform(_appearance.value)
    _appearance.value = updated
    ReaderAppearanceStore.saveAppearance(getApplication(), updated)
  }

  fun exportThemeJson(): String = ReaderAppearanceStore.exportThemeJson(_appearance.value)

  fun importThemeJson(jsonText: String) {
    ReaderAppearanceStore.importThemeJson(jsonText).fold(
      onSuccess = { imported ->
        _appearance.value = imported
        ReaderAppearanceStore.saveAppearance(getApplication(), imported)
        _bannerMessage.value = "Imported reader theme."
      },
      onFailure = { err ->
        _bannerMessage.value = "Theme import failed: ${err.message}"
      }
    )
  }

  fun toggleAppDarkTheme(currentlyDark: Boolean) {
    val next = !currentlyDark
    _darkAppTheme.value = next
    ReaderAppearanceStore.saveDarkAppThemeOverride(getApplication(), next)
  }

  fun clearBanner() {
    _bannerMessage.value = null
  }

  fun importBookFromUri(uri: Uri) {
    viewModelScope.launch {
      when (val res = repository.importBook(uri)) {
        is ImportResult.Success -> {
          _bannerMessage.value = "Imported \"${res.book.title}\" (${res.book.format})"
          if (_aiSelectedBookId.value == null) _aiSelectedBookId.value = res.book.id
        }
        is ImportResult.Duplicate -> _bannerMessage.value = "Duplicate skipped: already have \"${res.existingTitle}\""
        is ImportResult.Failure -> _bannerMessage.value = "Import failed: ${res.reason}"
      }
    }
  }

  fun loadPublicDomainSample() {
    viewModelScope.launch {
      when (val res = repository.loadSampleBook()) {
        is ImportResult.Success -> {
          _bannerMessage.value = "Loaded public-domain sample excerpt."
          openBook(res.book.id)
        }
        is ImportResult.Duplicate -> _bannerMessage.value = "Sample excerpt is already in your library."
        is ImportResult.Failure -> _bannerMessage.value = "Could not load sample: ${res.reason}"
      }
    }
  }

  fun deleteBook(book: BookEntity) {
    viewModelScope.launch {
      repository.deleteBook(book)
      if (_activeBookId.value == book.id) _activeBookId.value = null
      if (_aiSelectedBookId.value == book.id) _aiSelectedBookId.value = null
      _bannerMessage.value = "Removed \"${book.title}\""
    }
  }

  fun toggleFavorite(book: BookEntity) {
    viewModelScope.launch { repository.toggleFavorite(book) }
  }

  fun updateBookMetadata(
    book: BookEntity,
    title: String,
    author: String,
    shelf: String,
    tags: String,
    isFinished: Boolean,
    accentColorHex: String,
  ) {
    viewModelScope.launch {
      repository.updateBookMetadata(book, title, author, shelf, tags, isFinished, accentColorHex)
      _bannerMessage.value = "Updated \"${title.trim().ifBlank { book.title }}\"."
    }
  }

  suspend fun getChaptersForParallel(bookId: String): List<ChapterEntity> = repository.getChaptersOnce(bookId)

  fun saveChapterPosition(bookId: String, chapterIndex: Int, scroll: Float = 0f) {
    viewModelScope.launch {
      repository.updatePosition(bookId, chapterIndex, scroll)
      books.value.firstOrNull { it.id == bookId }?.let { b ->
        coordinator.syncKoReaderProgress(b.copy(currentChapter = chapterIndex))
      }
    }
  }

  fun savePdfPage(bookId: String, page: Int) {
    viewModelScope.launch { repository.updatePdfPage(bookId, page) }
  }

  fun recordReadingSeconds(bookId: String, seconds: Long) {
    viewModelScope.launch { repository.recordReadingSeconds(bookId, seconds) }
  }

  fun addAnnotation(
    bookId: String,
    chapterIndex: Int,
    chapterTitle: String,
    quote: String,
    note: String,
    color: String,
    style: String,
  ) {
    if (quote.isBlank()) return
    viewModelScope.launch {
      repository.addAnnotation(bookId, chapterIndex, chapterTitle, quote, note, color, style)
      _bannerMessage.value = "Saved ${style.lowercase()}."
    }
  }

  fun deleteAnnotation(id: String) {
    viewModelScope.launch { repository.deleteAnnotation(id) }
  }

  fun toggleBookmark(bookId: String, chapterIndex: Int, chapterTitle: String, existingBookmarkId: String?) {
    viewModelScope.launch {
      if (existingBookmarkId != null) {
        repository.deleteAnnotation(existingBookmarkId)
        _bannerMessage.value = "Bookmark removed."
      } else {
        repository.addAnnotation(
          bookId = bookId,
          chapterIndex = chapterIndex,
          chapterTitle = chapterTitle,
          quote = "Bookmark at $chapterTitle",
          note = "",
          color = "teal",
          style = "bookmark",
        )
        _bannerMessage.value = "Bookmarked $chapterTitle."
      }
    }
  }

  fun addVocab(word: String, translation: String, context: String = "", phonetic: String = "", src: String = "en", tgt: String = "az", bookTitle: String = "") {
    if (word.isBlank() || translation.isBlank()) return
    viewModelScope.launch {
      repository.addVocab(word, translation, context, phonetic, src, tgt, bookTitle)
      _bannerMessage.value = "Added \"$word\" to vocabulary."
    }
  }

  fun reviewVocab(entry: VocabEntity, quality: Int) {
    viewModelScope.launch { repository.reviewVocab(entry, quality) }
  }

  fun deleteVocab(id: String) {
    viewModelScope.launch { repository.deleteVocab(id) }
  }

  suspend fun buildExportVocabDeck(format: String): String {
    val cards = repository.getVocabOnce()
    return if (format.equals("JSON", ignoreCase = true)) {
      com.example.data.repository.VocabDeckSerializer.exportAsJson(cards)
    } else {
      com.example.data.repository.VocabDeckSerializer.exportAsTsv(cards)
    }
  }

  fun importVocabUri(uri: Uri) {
    viewModelScope.launch {
      runCatching {
        val app = getApplication<Application>()
        val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
          ?: error("Could not read flashcard file.")
        val resolvedLang = AppLanguageCatalog.resolveEffectiveCode(_appLanguageCode.value)
        val cards = com.example.data.repository.AnkiDeckParser.parseBytes(
          context = app,
          bytes = bytes,
          sourceLang = "en",
          targetLang = resolvedLang,
        ).getOrThrow()
        repository.importVocabCards(cards)
      }.fold(
        onSuccess = { count ->
          _bannerMessage.value = if (count > 0) "Imported $count new flashcards." else "No new cards found (duplicates skipped)."
        },
        onFailure = { err ->
          _bannerMessage.value = "Flashcard import failed: ${err.message}"
        },
      )
    }
  }

  fun saveProvider(provider: AiProviderEntity, newSecret: String?) {
    viewModelScope.launch {
      repository.saveProvider(provider, newSecret)
      _bannerMessage.value = "Saved ${provider.displayName}"
    }
  }

  fun testProvider(provider: AiProviderEntity) {
    viewModelScope.launch {
      val key = repository.credentials.getSecret(provider.id)
      val res = repository.network.testConnection(provider, key)
      val status = res.fold(
        onSuccess = { it },
        onFailure = { "Error: ${it.message?.take(80) ?: "Connection failed"}" }
      )
      repository.updateProviderTestStatus(provider, status)
      repository.logPrivacyEvent(provider, "connection_test", "", 64L, if (res.isSuccess) "OK" else "ERROR")
      _bannerMessage.value = "${provider.displayName}: $status"
    }
  }

  fun dismissConsent() {
    _pendingConsent.value = null
  }

  fun approveConsent() {
    val pending = _pendingConsent.value ?: return
    _pendingConsent.value = null
    viewModelScope.launch { pending.onApproved() }
  }

  /** Requests translation — checks local cache first, enforces ConsentGate for cloud providers. */
  fun requestTranslation(text: String, sourceLang: String, targetLang: String, provider: AiProviderEntity) {
    val clean = text.trim()
    if (clean.isEmpty()) return
    viewModelScope.launch {
      val cached = repository.findCachedTranslation(clean, sourceLang, targetLang, provider.id)
      if (cached != null) {
        _translationResult.value = TranslationUiResult(
          sourceText = clean,
          translatedText = cached.translatedText,
          providerLabel = "${provider.displayName} (cached)",
          fromCache = true,
        )
        return@launch
      }
      val runCall: suspend () -> Unit = {
        _translationResult.value = TranslationUiResult(sourceText = clean, isLoading = true, providerLabel = provider.displayName)
        val key = repository.credentials.getSecret(provider.id)
        val res = repository.network.translateText(provider, key, clean, sourceLang, targetLang)
        res.fold(
          onSuccess = { call ->
            repository.cacheTranslation(clean, call.text, sourceLang, targetLang, provider.id)
            repository.logPrivacyEvent(provider, "translate", "$sourceLang→$targetLang", call.bytesSent, "OK")
            _translationResult.value = TranslationUiResult(
              sourceText = clean,
              translatedText = call.text,
              providerLabel = provider.displayName,
              fromCache = false,
            )
          },
          onFailure = { err ->
            repository.logPrivacyEvent(provider, "translate", "$sourceLang→$targetLang", clean.length.toLong(), "ERROR")
            _translationResult.value = TranslationUiResult(
              sourceText = clean,
              providerLabel = provider.displayName,
              error = err.message ?: "Translation failed",
            )
          }
        )
      }
      if (provider.isLocal) {
        runCall()
      } else {
        _pendingConsent.value = PendingConsentRequest(
          provider = provider,
          task = "Translate ($sourceLang → $targetLang)",
          bookTitle = "User selection",
          previewText = clean.take(180),
          byteCount = clean.toByteArray(Charsets.UTF_8).size.toLong(),
          onApproved = runCall,
        )
      }
    }
  }

  /**
   * Translates every untranslated chapter of a book using paragraph-aware chunking.
   * Saves each completed chapter immediately so users can pause/resume without losing work.
   * External providers always trigger the explicit ConsentDialog showing remaining chapter count & size.
   */
  fun startFullBookTranslation(
    book: BookEntity,
    sourceLang: String,
    targetLang: String,
    provider: AiProviderEntity,
    glossaryHint: String = "",
  ) {
    if (_bookTranslationJobState.value.isRunning) return
    _translateSelectedBookId.value = book.id
    _translateTargetLang.value = targetLang

    viewModelScope.launch {
      val chapters = repository.getChaptersOnce(book.id)
      val alreadyDone = repository.getTranslatedSpineIndices(book.id, targetLang)
      val remaining = chapters.filter { it.spineIndex !in alreadyDone }
      if (remaining.isEmpty()) {
        _bannerMessage.value = "All chapters are already translated to ${targetLang.uppercase()}."
        return@launch
      }
      val totalBytes = remaining.sumOf { it.plainText.toByteArray(Charsets.UTF_8).size.toLong() }

      val launchJob: suspend () -> Unit = {
        fullBookJob?.cancel()
        fullBookJob = viewModelScope.launch {
          val key = repository.credentials.getSecret(provider.id)
          var completed = alreadyDone.size
          val totalChapters = chapters.size.coerceAtLeast(1)
          _bookTranslationJobState.value = BookTranslationJobState(
            isRunning = true,
            bookId = book.id,
            targetLang = targetLang,
            completedChapters = completed,
            totalChapters = totalChapters,
          )
          try {
            for (chapter in remaining) {
              val chunks = BookTranslationChunker.splitIntoChunks(chapter.plainText)
              _bookTranslationJobState.value = _bookTranslationJobState.value.copy(
                completedChapters = completed,
                currentChapterTitle = chapter.title,
                currentChunk = 0,
                totalChunks = chunks.size.coerceAtLeast(1),
                error = null,
              )
              val titleResult = repository.network.translateText(provider, key, chapter.title, sourceLang, targetLang, glossaryHint)
              val translatedTitle = titleResult.getOrNull()?.text?.trim().orEmpty().ifBlank { chapter.title }
              var chapterBytesSent = titleResult.getOrNull()?.bytesSent ?: 0L

              val translatedParts = mutableListOf<String>()
              for ((idx, chunk) in chunks.withIndex()) {
                _bookTranslationJobState.value = _bookTranslationJobState.value.copy(
                  currentChunk = idx + 1,
                  totalChunks = chunks.size,
                )
                val res = repository.network.translateText(provider, key, chunk, sourceLang, targetLang, glossaryHint)
                val call = res.getOrElse { err ->
                  repository.logPrivacyEvent(provider, "book_translate", "${book.title} (Ch ${chapter.spineIndex + 1})", chapterBytesSent, "ERROR")
                  _bookTranslationJobState.value = _bookTranslationJobState.value.copy(
                    isRunning = false,
                    error = "Stopped at Chapter ${chapter.spineIndex + 1}: ${err.message ?: "Translation error"}",
                  )
                  return@launch
                }
                chapterBytesSent += call.bytesSent
                translatedParts.add(call.text.trim())
              }

              repository.saveChapterTranslation(
                ChapterTranslationEntity(
                  bookId = book.id,
                  spineIndex = chapter.spineIndex,
                  sourceLang = sourceLang,
                  targetLang = targetLang,
                  providerId = provider.id,
                  translatedTitle = translatedTitle,
                  translatedText = translatedParts.joinToString("\n\n"),
                )
              )
              repository.logPrivacyEvent(provider, "book_translate", "${book.title} (Ch ${chapter.spineIndex + 1})", chapterBytesSent, "OK")
              completed++
            }
            _bookTranslationJobState.value = BookTranslationJobState(
              isRunning = false,
              bookId = book.id,
              targetLang = targetLang,
              completedChapters = completed,
              totalChapters = totalChapters,
            )
            _bannerMessage.value = "Finished translating \"${book.title}\" to ${targetLang.uppercase()}."
          } catch (_: CancellationException) {
            _bookTranslationJobState.value = _bookTranslationJobState.value.copy(
              isRunning = false,
              completedChapters = completed,
            )
            _bannerMessage.value = "Translation paused. $completed / $totalChapters chapters saved locally."
          }
        }
      }

      if (provider.isLocal) {
        launchJob()
      } else {
        _pendingConsent.value = PendingConsentRequest(
          provider = provider,
          task = "Full Book Translation (${remaining.size} chapters, $sourceLang → $targetLang)",
          bookTitle = book.title,
          previewText = remaining.first().plainText.take(180),
          byteCount = totalBytes,
          onApproved = launchJob,
        )
      }
    }
  }

  fun cancelFullBookTranslation() {
    fullBookJob?.cancel()
    fullBookJob = null
  }

  suspend fun buildExportTranslatedBook(book: BookEntity, targetLang: String, format: String): String {
    val translated = repository.getChapterTranslationsOnce(book.id, targetLang)
    return if (format.equals("TXT", ignoreCase = true)) {
      BookTranslationChunker.exportAsText(book.title, book.author, targetLang, translated)
    } else {
      BookTranslationChunker.exportAsMarkdown(book.title, book.author, targetLang, translated)
    }
  }

  suspend fun buildExportTranslatedEpubBytes(book: BookEntity, targetLang: String): Result<ByteArray> = runCatching {
    val translated = repository.getChapterTranslationsOnce(book.id, targetLang)
    com.example.data.reader.TranslatedEpubExporter.exportToBytes(
      bookTitle = book.title,
      author = book.author,
      targetLang = targetLang,
      translatedChapters = translated,
    )
  }

  fun clearBookTranslations(book: BookEntity, targetLang: String) {
    viewModelScope.launch {
      repository.clearBookTranslations(book.id, targetLang)
      _bannerMessage.value = "Cleared ${targetLang.uppercase()} translation for \"${book.title}\"."
    }
  }

  /** Spoiler-aware Ask This Book query with verified local citations + mandatory cloud consent gate. */
  fun askBook(question: String, provider: AiProviderEntity?, bookOverride: BookEntity? = null) {
    val q = question.trim()
    if (q.isEmpty()) return
    val book = bookOverride ?: books.value.firstOrNull { it.id == _aiSelectedBookId.value } ?: books.value.firstOrNull()
    if (book == null) {
      _aiError.value = "Import and select a book first."
      return
    }
    if (_aiSelectedBookId.value != book.id) {
      _aiSelectedBookId.value = book.id
    }
    _aiError.value = null
    viewModelScope.launch {
      val mode = _spoilerMode.value
      val passages = repository.retrieveRagPassages(book.id, q, mode, book.currentChapter)
      _lastRagPassages.value = passages

      val citationsSummary = passages.joinToString(" • ") { "Ch ${it.chapterIndex + 1}: ${it.chapterTitle}" }
      val contextBlock = passages.joinToString("\n\n") {
        "[Source: Chapter ${it.chapterIndex + 1} — ${it.chapterTitle}]\n${it.snippet}"
      }

      // If no external provider is selected/enabled, return honest local RAG passage results only.
      if (provider == null) {
        repository.saveChatMessage(
          ChatMessageEntity(UUID.randomUUID().toString(), book.id, "user", q, "Local RAG", "", mode.name)
        )
        val localReply = if (passages.isEmpty()) {
          "No matching passages found within your ${mode.label} spoiler boundary."
        } else {
          buildString {
            appendLine("Local offline retrieval (${mode.label} boundary — no data left your device):")
            appendLine()
            passages.forEachIndexed { idx, p ->
              appendLine("${idx + 1}. **Chapter ${p.chapterIndex + 1}: ${p.chapterTitle}**")
              appendLine("> ${p.snippet}")
              appendLine()
            }
            append("Enable Ollama, OpenCode, or a cloud provider in Settings to synthesize answers.")
          }
        }
        repository.saveChatMessage(
          ChatMessageEntity(UUID.randomUUID().toString(), book.id, "assistant", localReply, "On-device RAG", citationsSummary, mode.name)
        )
        return@launch
      }

      val systemPrompt = "You are a careful reading assistant. Answer strictly using the verified book excerpts provided below. Cite chapter numbers accurately. Do not spoil events outside the provided excerpts."
      val userPrompt = "Book: ${book.title}\nSpoiler Mode: ${mode.label}\n\nVerified Excerpts:\n$contextBlock\n\nQuestion: $q"

      val runCall: suspend () -> Unit = {
        _aiBusy.value = true
        repository.saveChatMessage(
          ChatMessageEntity(UUID.randomUUID().toString(), book.id, "user", q, provider.displayName, "", mode.name)
        )
        val key = repository.credentials.getSecret(provider.id)
        val res = repository.network.generateChat(provider, key, systemPrompt, userPrompt)
        _aiBusy.value = false
        res.fold(
          onSuccess = { call ->
            repository.logPrivacyEvent(provider, "ask_book", book.title, call.bytesSent, "OK")
            repository.saveChatMessage(
              ChatMessageEntity(UUID.randomUUID().toString(), book.id, "assistant", call.text, provider.displayName, citationsSummary, mode.name)
            )
          },
          onFailure = { err ->
            repository.logPrivacyEvent(provider, "ask_book", book.title, userPrompt.toByteArray(Charsets.UTF_8).size.toLong(), "ERROR")
            _aiError.value = err.message ?: "Provider request failed"
          }
        )
      }

      if (provider.isLocal) {
        runCall()
      } else {
        _pendingConsent.value = PendingConsentRequest(
          provider = provider,
          task = "Ask This Book (${mode.label})",
          bookTitle = book.title,
          previewText = contextBlock.take(220),
          byteCount = userPrompt.toByteArray(Charsets.UTF_8).size.toLong(),
          onApproved = runCall,
        )
      }
    }
  }

  fun clearChat(bookId: String) {
    viewModelScope.launch { repository.clearChat(bookId) }
  }

  fun clearPrivacyLogs() {
    viewModelScope.launch {
      repository.clearPrivacyAudit()
      _bannerMessage.value = "Privacy audit log cleared."
    }
  }

  suspend fun buildExportAnnotations(format: String): String {
    val titles = repository.getAllBooksOnce().associate { it.id to it.title }
    val anns = repository.getAllAnnotationsOnce()
    return when (format) {
      "TXT" -> ExportManager.annotationsToText(anns, titles)
      "JSON" -> ExportManager.buildBackupJson(emptyList(), anns, emptyList())
      else -> ExportManager.annotationsToMarkdown(anns, titles)
    }
  }

  suspend fun buildEncryptedBackup(passphrase: String): Result<String> = runCatching {
    val json = ExportManager.buildBackupJson(
      repository.getAllBooksOnce(),
      repository.getAllAnnotationsOnce(),
      repository.getAllVocabOnce(),
    )
    ExportManager.encryptBackup(json, passphrase)
  }

  suspend fun verifyEncryptedBackup(envelope: String, passphrase: String): Result<String> = runCatching {
    val decrypted = ExportManager.decryptBackup(envelope, passphrase)
    val obj = org.json.JSONObject(decrypted)
    val b = obj.optJSONArray("books")?.length() ?: 0
    val a = obj.optJSONArray("annotations")?.length() ?: 0
    val v = obj.optJSONArray("vocabulary")?.length() ?: 0
    "Backup verified: $b books, $a annotations, $v vocabulary cards."
  }

  fun prepareBackupRestorePreview(envelope: String, passphrase: String) {
    viewModelScope.launch {
      runCatching {
        val decrypted = ExportManager.decryptBackup(envelope, passphrase)
        val preview = repository.inspectBackupJson(decrypted)
        PendingBackupRestore(decryptedJson = decrypted, preview = preview)
      }.fold(
        onSuccess = { pending -> _pendingBackupRestore.value = pending },
        onFailure = { err ->
          _bannerMessage.value = "Could not open backup: ${err.message ?: "wrong passphrase or corrupt file"}"
        }
      )
    }
  }

  fun dismissBackupRestorePreview() {
    _pendingBackupRestore.value = null
  }

  fun confirmBackupRestore() {
    val pending = _pendingBackupRestore.value ?: return
    _pendingBackupRestore.value = null
    viewModelScope.launch {
      runCatching {
        repository.restoreBackupJson(pending.decryptedJson)
      }.fold(
        onSuccess = { (vocabCount, annCount) ->
          _bannerMessage.value = "Restored $vocabCount vocab cards and $annCount annotations."
        },
        onFailure = { err ->
          _bannerMessage.value = "Restore failed: ${err.message ?: "merge error"}"
        }
      )
    }
  }

  fun updateOpdsAuth(allowLoopbackHttp: Boolean, username: String, password: String) {
    _opdsState.value = _opdsState.value.copy(
      allowLoopbackHttp = allowLoopbackHttp,
      username = username,
      password = password,
    )
  }

  fun goBackOpds() {
    val cur = _opdsState.value
    val prev = cur.history.lastOrNull() ?: return
    _opdsState.value = cur.copy(history = cur.history.dropLast(1))
    loadOpdsFeed(prev, recordHistory = false)
  }

  fun loadOpdsFeed(url: String, recordHistory: Boolean = true) {
    val prevState = _opdsState.value
    val nextHistory = if (recordHistory && prevState.feed != null && prevState.currentUrl.isNotBlank() && prevState.currentUrl != url) {
      (prevState.history + prevState.currentUrl).takeLast(12)
    } else {
      prevState.history
    }
    _opdsState.value = prevState.copy(currentUrl = url, history = nextHistory, isLoading = true, error = null)
    viewModelScope.launch {
      val s = _opdsState.value
      val isLocal = s.allowLoopbackHttp && (url.contains("127.0.0.1") || url.contains("localhost"))
      val res = opdsClient.fetchFeed(
        rawUrl = url,
        username = s.username,
        password = s.password,
        allowLoopbackHttp = s.allowLoopbackHttp,
      )
      res.fold(
        onSuccess = { (feed, bytes) ->
          repository.logNetworkEvent("opds", "OPDS Catalog", isLocal, "opds_feed", feed.title, bytes, "OK")
          _opdsState.value = _opdsState.value.copy(isLoading = false, feed = feed, error = null)
        },
        onFailure = { err ->
          repository.logNetworkEvent("opds", "OPDS Catalog", isLocal, "opds_feed", url.take(64), 0L, "ERROR")
          _opdsState.value = _opdsState.value.copy(isLoading = false, error = err.message ?: "Failed to load catalog.")
        }
      )
    }
  }

  fun downloadOpdsEntry(entry: OpdsEntry, link: OpdsLink) {
    _opdsState.value = _opdsState.value.copy(downloadingEntryId = entry.id, error = null)
    viewModelScope.launch {
      val app = getApplication<Application>()
      val temp = File.createTempFile("opds_", ".${link.formatLabel.lowercase()}", app.cacheDir)
      val s = _opdsState.value
      val isLocal = s.allowLoopbackHttp && (link.href.contains("127.0.0.1") || link.href.contains("localhost"))
      try {
        val dl = opdsClient.downloadBookToFile(
          rawUrl = link.href,
          destFile = temp,
          username = s.username,
          password = s.password,
          allowLoopbackHttp = s.allowLoopbackHttp,
        )
        dl.fold(
          onSuccess = { bytes ->
            repository.logNetworkEvent("opds", "OPDS Catalog", isLocal, "opds_download", entry.title, bytes, "OK")
            when (val res = repository.importOpdsBookFile(temp, entry.title, entry.author, link.formatLabel)) {
              is ImportResult.Success -> _bannerMessage.value = "Downloaded \"${res.book.title}\" (${res.book.format})."
              is ImportResult.Duplicate -> _bannerMessage.value = "Already in library: \"${res.existingTitle}\"."
              is ImportResult.Failure -> _opdsState.value = _opdsState.value.copy(error = res.reason)
            }
          },
          onFailure = { err ->
            repository.logNetworkEvent("opds", "OPDS Catalog", isLocal, "opds_download", entry.title, 0L, "ERROR")
            _opdsState.value = _opdsState.value.copy(error = err.message ?: "Download failed.")
          }
        )
      } finally {
        temp.delete()
        _opdsState.value = _opdsState.value.copy(downloadingEntryId = null)
      }
    }
  }

  fun updateDictionaryQuery(query: String) {
    _dictionaryQuery.value = query
  }

  fun importDictionaryUri(uri: Uri) {
    viewModelScope.launch {
      runCatching {
        val app = getApplication<Application>()
        val name = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
          ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Dictionary"
        val mime = app.contentResolver.getType(uri).orEmpty()
        val isZip = name.lowercase().endsWith(".zip") || mime.contains("zip", ignoreCase = true)
        val count = if (isZip) {
          val temp = File.createTempFile("yomitan_", ".zip", app.cacheDir)
          try {
            app.contentResolver.openInputStream(uri)?.use { input ->
              temp.outputStream().use { out -> input.copyTo(out) }
            } ?: error("Could not read dictionary archive")
            repository.importDictionaryZip(temp, name.substringBeforeLast('.'))
          } finally {
            temp.delete()
          }
        } else {
          val text = app.contentResolver.openInputStream(uri)?.use { it.bufferedReader(Charsets.UTF_8).readText() }
            ?: error("Could not read file")
          repository.importDictionaryRaw(text, name)
        }
        name to count
      }.fold(
        onSuccess = { (name, count) ->
          _bannerMessage.value = if (count > 0) "Imported $count entries from $name." else "No valid entries found in $name (use Yomitan .zip, TSV, or JSON)."
        },
        onFailure = { err ->
          _bannerMessage.value = "Dictionary import failed: ${err.message}"
        }
      )
    }
  }

  fun clearDictionary() {
    viewModelScope.launch {
      repository.clearDictionary()
      _bannerMessage.value = "Offline dictionary cleared."
    }
  }

  fun inspectGgufUri(uri: Uri) {
    viewModelScope.launch {
      runCatching {
        val app = getApplication<Application>()
        var name = "model.gguf"
        var sizeBytes = 0L
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
          ?.use { c ->
            if (c.moveToFirst()) {
              name = c.getString(0) ?: name
              sizeBytes = if (c.isNull(1)) 0L else c.getLong(1)
            }
          }
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val deviceRamMb = if (memInfo.totalMem > 0) memInfo.totalMem / (1024L * 1024L) else 12_288L

        val inspection = app.contentResolver.openInputStream(uri)?.use { input ->
          GgufMetadataParser.inspectHeader(input, sizeBytes, contextLength = 4096, deviceRamMb = deviceRamMb).getOrThrow()
        } ?: error("Cannot open selected file.")
        name to inspection
      }.fold(
        onSuccess = { pair ->
          _ggufInspection.value = pair
          val fit = if (pair.second.fitsComfortably) "fits device RAM" else "may exceed safe RAM headroom"
          _bannerMessage.value = "GGUF v${pair.second.version} verified ($fit)."
        },
        onFailure = { err ->
          _ggufInspection.value = null
          _bannerMessage.value = "GGUF check failed: ${err.message}"
        }
      )
    }
  }

  fun installGgufFromUri(uri: Uri) {
    if (_modelInstallProgress.value.isActive) return
    modelInstallJob = viewModelScope.launch {
      _modelInstallProgress.value = ModelInstallProgress(isActive = true, label = "Installing local .gguf…")
      val app = getApplication<Application>()
      val res = LocalModelManager.installFromUri(app, uri, deviceRamMb) { done, total ->
        _modelInstallProgress.value = _modelInstallProgress.value.copy(bytesProcessed = done, totalBytes = total)
      }
      _availableStorageBytes.value = LocalModelManager.availableStorageBytes(app)
      res.fold(
        onSuccess = { model ->
          _installedModels.value = LocalModelManager.loadInstalled(app)
          _activeModelId.value = LocalModelManager.loadActiveModelId(app)
          _modelInstallProgress.value = ModelInstallProgress()
          _bannerMessage.value = "Installed \"${model.displayName}\" (${LocalModelManager.formatBytes(model.sizeBytes)})."
        },
        onFailure = { err ->
          if (err is CancellationException) {
            _modelInstallProgress.value = ModelInstallProgress()
            _bannerMessage.value = "Model install cancelled."
          } else {
            _modelInstallProgress.value = ModelInstallProgress(error = err.message ?: "Install failed.")
          }
        },
      )
    }
  }

  fun downloadGgufFromUrl(url: String, displayName: String, expectedSha256: String) {
    if (_modelInstallProgress.value.isActive) return
    modelInstallJob = viewModelScope.launch {
      val label = displayName.ifBlank { "Downloading .gguf…" }
      _modelInstallProgress.value = ModelInstallProgress(
        isActive = true,
        label = label,
        isNetworkDownload = true,
      )
      val app = getApplication<Application>()
      val res = LocalModelManager.downloadFromHttpsUrl(
        context = app,
        rawUrl = url,
        displayName = displayName,
        deviceRamMb = deviceRamMb,
        expectedSha256 = expectedSha256.ifBlank { null },
      ) { done, total ->
        _modelInstallProgress.value = _modelInstallProgress.value.copy(bytesProcessed = done, totalBytes = total)
      }
      _availableStorageBytes.value = LocalModelManager.availableStorageBytes(app)
      res.fold(
        onSuccess = { model ->
          repository.logNetworkEvent("gguf_installer", "GGUF HTTPS Download", false, "model_download", model.displayName, model.sizeBytes, "OK")
          _installedModels.value = LocalModelManager.loadInstalled(app)
          LocalModelManager.setActiveModelId(app, model.id)
          _activeModelId.value = model.id
          repository.activateLocalGgufProvider(model, com.example.data.ai.NativeLlamaBridge.isAvailable())
          _modelInstallProgress.value = ModelInstallProgress()
          _bannerMessage.value = "Downloaded & ready: \"${model.displayName}\"."
        },
        onFailure = { err ->
          if (err is CancellationException) {
            repository.logNetworkEvent("gguf_installer", "GGUF HTTPS Download", false, "model_download", label, _modelInstallProgress.value.bytesProcessed, "CANCELLED")
            _modelInstallProgress.value = ModelInstallProgress()
            _bannerMessage.value = "Download paused — partial file kept for resume."
          } else {
            repository.logNetworkEvent("gguf_installer", "GGUF HTTPS Download", false, "model_download", label, _modelInstallProgress.value.bytesProcessed, "ERROR")
            _modelInstallProgress.value = ModelInstallProgress(error = err.message ?: "Download failed.")
          }
        },
      )
    }
  }

  fun cancelModelInstall() {
    modelInstallJob?.cancel()
    modelInstallJob = null
  }

  fun selectActiveModel(modelId: String) {
    val app = getApplication<Application>()
    LocalModelManager.setActiveModelId(app, modelId)
    _activeModelId.value = modelId
  }

  fun activateGgufForAi(model: InstalledGgufModel) {
    val app = getApplication<Application>()
    LocalModelManager.setActiveModelId(app, model.id)
    _activeModelId.value = model.id
    viewModelScope.launch {
      val nativeReady = com.example.data.ai.NativeLlamaBridge.isAvailable()
      repository.activateLocalGgufProvider(model, nativeReady)
      _bannerMessage.value = if (nativeReady) {
        "Active AI model set to \"${model.displayName}\" (in-app llama.cpp JNI)."
      } else {
        "Selected \"${model.displayName}\". Add libreaderex_llama.so from GitHub Actions or run local llama-server to generate."
      }
    }
  }

  fun deleteInstalledModel(model: InstalledGgufModel) {
    viewModelScope.launch {
      val app = getApplication<Application>()
      LocalModelManager.deleteModel(app, model.id)
      _installedModels.value = LocalModelManager.loadInstalled(app)
      _activeModelId.value = LocalModelManager.loadActiveModelId(app)
      _availableStorageBytes.value = LocalModelManager.availableStorageBytes(app)
      _bannerMessage.value = "Deleted \"${model.displayName}\"."
    }
  }

  fun saveWebDavConfig(serverUrl: String, username: String, password: String?, remoteFileName: String) {
    val app = getApplication<Application>()
    WebDavSyncClient.validateServerUrl(serverUrl).fold(
      onSuccess = {
        WebDavSyncClient.saveConfig(app, serverUrl, username, remoteFileName)
        if (password != null) {
          repository.credentials.putSecret(WebDavSyncClient.CREDENTIAL_ID, password)
        }
        _webDavConfig.value = WebDavSyncClient.loadConfig(
          app,
          repository.credentials.hasSecret(WebDavSyncClient.CREDENTIAL_ID),
        )
        _bannerMessage.value = "Saved WebDAV sync configuration."
      },
      onFailure = { err ->
        _bannerMessage.value = "Invalid WebDAV URL: ${err.message}"
      },
    )
  }

  fun testWebDavConnection() {
    val cfg = _webDavConfig.value
    if (cfg.serverUrl.isBlank() || _webDavBusy.value) return
    viewModelScope.launch {
      _webDavBusy.value = true
      val app = getApplication<Application>()
      val pass = repository.credentials.getSecret(WebDavSyncClient.CREDENTIAL_ID)
      val res = WebDavSyncClient.testConnection(cfg, pass)
      _webDavBusy.value = false
      val isLocal = WebDavSyncClient.isLocalEndpoint(cfg.serverUrl)
      res.fold(
        onSuccess = { ok ->
          WebDavSyncClient.saveStatus(app, ok.value)
          repository.logNetworkEvent("webdav_sync", "WebDAV Sync", isLocal, "webdav_test", cfg.remoteFileName, ok.bytesTransferred, "OK")
          _bannerMessage.value = ok.value
        },
        onFailure = { err ->
          val msg = "Error: ${err.message?.take(80) ?: "Connection failed"}"
          WebDavSyncClient.saveStatus(app, msg)
          repository.logNetworkEvent("webdav_sync", "WebDAV Sync", isLocal, "webdav_test", cfg.remoteFileName, 0L, "ERROR")
          _bannerMessage.value = "WebDAV $msg"
        },
      )
      _webDavConfig.value = WebDavSyncClient.loadConfig(app, repository.credentials.hasSecret(WebDavSyncClient.CREDENTIAL_ID))
    }
  }

  fun uploadBackupToWebDav(passphrase: String) {
    val cfg = _webDavConfig.value
    if (cfg.serverUrl.isBlank() || _webDavBusy.value) return
    viewModelScope.launch {
      _webDavBusy.value = true
      val app = getApplication<Application>()
      val isLocal = WebDavSyncClient.isLocalEndpoint(cfg.serverUrl)
      val built = buildEncryptedBackup(passphrase)
      built.fold(
        onSuccess = { envelope ->
          val pass = repository.credentials.getSecret(WebDavSyncClient.CREDENTIAL_ID)
          WebDavSyncClient.uploadEncryptedBackup(cfg, pass, envelope).fold(
            onSuccess = { ok ->
              val status = "Uploaded (${ok.bytesTransferred} B)"
              WebDavSyncClient.saveStatus(app, status)
              repository.logNetworkEvent("webdav_sync", "WebDAV Sync", isLocal, "webdav_upload", cfg.remoteFileName, ok.bytesTransferred, "OK")
              _bannerMessage.value = "Encrypted backup uploaded to WebDAV."
            },
            onFailure = { err ->
              val msg = "Upload failed: ${err.message?.take(80) ?: "error"}"
              WebDavSyncClient.saveStatus(app, msg)
              repository.logNetworkEvent("webdav_sync", "WebDAV Sync", isLocal, "webdav_upload", cfg.remoteFileName, 0L, "ERROR")
              _bannerMessage.value = msg
            },
          )
        },
        onFailure = { err ->
          _bannerMessage.value = "Encryption failed: ${err.message}"
        },
      )
      _webDavBusy.value = false
      _webDavConfig.value = WebDavSyncClient.loadConfig(app, repository.credentials.hasSecret(WebDavSyncClient.CREDENTIAL_ID))
    }
  }

  fun pullBackupFromWebDav(passphrase: String) {
    val cfg = _webDavConfig.value
    if (cfg.serverUrl.isBlank() || _webDavBusy.value) return
    viewModelScope.launch {
      _webDavBusy.value = true
      val app = getApplication<Application>()
      val isLocal = WebDavSyncClient.isLocalEndpoint(cfg.serverUrl)
      val pass = repository.credentials.getSecret(WebDavSyncClient.CREDENTIAL_ID)
      WebDavSyncClient.downloadEncryptedBackup(cfg, pass).fold(
        onSuccess = { ok ->
          repository.logNetworkEvent("webdav_sync", "WebDAV Sync", isLocal, "webdav_download", cfg.remoteFileName, ok.bytesTransferred, "OK")
          WebDavSyncClient.saveStatus(app, "Downloaded (${ok.bytesTransferred} B)")
          prepareBackupRestorePreview(ok.value, passphrase)
        },
        onFailure = { err ->
          val msg = "Pull failed: ${err.message?.take(80) ?: "error"}"
          WebDavSyncClient.saveStatus(app, msg)
          repository.logNetworkEvent("webdav_sync", "WebDAV Sync", isLocal, "webdav_download", cfg.remoteFileName, 0L, "ERROR")
          _bannerMessage.value = msg
        },
      )
      _webDavBusy.value = false
      _webDavConfig.value = WebDavSyncClient.loadConfig(app, repository.credentials.hasSecret(WebDavSyncClient.CREDENTIAL_ID))
    }
  }

  fun sendQuoteToTranslator(text: String) {
    _translatorPrefill.value = text
    closeBook()
    selectSection(AppSection.TRANSLATOR)
  }

  fun sendQuoteToAiStudio(text: String, bookId: String) {
    _aiPrefill.value = "Explain this passage:\n\n\"$text\""
    _aiSelectedBookId.value = bookId
    closeBook()
    selectSection(AppSection.AI_STUDIO)
  }

  fun consumeTranslatorPrefill(): String = _translatorPrefill.value.also { _translatorPrefill.value = "" }
  fun consumeAiPrefill(): String = _aiPrefill.value.also { _aiPrefill.value = "" }

  override fun onCleared() {
    super.onCleared()
    fullBookJob?.cancel()
    modelInstallJob?.cancel()
    ttsManager.shutdown()
  }
}
