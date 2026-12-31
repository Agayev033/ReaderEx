package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.LocalLibrary
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.LocalLibrary
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.ConsentDialog
import com.example.ui.components.OpdsCatalogSheet
import com.example.ui.screens.AiStudioScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ParallelReaderScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StatsScreen
import com.example.ui.screens.TranslatorScreen
import com.example.ui.screens.VocabularyScreen
import com.example.ui.state.AppLanguageCatalog
import com.example.ui.state.AppSection
import com.example.ui.state.LocalAppStrings
import com.example.ui.state.ReaderViewModel
import com.example.ui.theme.OpenReaderTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
  private val viewModel: ReaderViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    handleIncomingFileIntent(intent)

    setContent {
      val darkOverride by viewModel.darkAppTheme.collectAsStateWithLifecycle()
      val appLanguageCode by viewModel.appLanguageCode.collectAsStateWithLifecycle()
      val appContext = LocalContext.current
      val effectiveLang = AppLanguageCatalog.resolveEffectiveCode(appLanguageCode)
      val appStrings = remember(effectiveLang) { AppLanguageCatalog.stringsFor(appContext, effectiveLang) }
      val layoutDirection = if (AppLanguageCatalog.isRtl(effectiveLang)) LayoutDirection.Rtl else LayoutDirection.Ltr
      val isDark = darkOverride ?: isSystemInDarkTheme()
      CompositionLocalProvider(
        LocalAppStrings provides appStrings,
        LocalLayoutDirection provides layoutDirection,
      ) {
        OpenReaderTheme(darkTheme = isDark) {
          OpenReaderApp(
            viewModel = viewModel,
            isDarkTheme = isDark,
          )
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handleIncomingFileIntent(intent)
  }

  private fun handleIncomingFileIntent(intent: Intent?) {
    if (intent?.action == Intent.ACTION_VIEW) {
      val uri = intent.data ?: return
      if (uri.scheme == "com.aistudio.openreader.vqmkzr") {
        viewModel.coordinator.completeOAuthCallback(uri)
      } else {
        viewModel.importBookFromUri(uri)
      }
    }
  }
}

private data class NavItem(
  val section: AppSection,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
)

private val navItems = listOf(
  NavItem(AppSection.LIBRARY, Icons.Rounded.LocalLibrary, Icons.Outlined.LocalLibrary),
  NavItem(AppSection.TRANSLATOR, Icons.Rounded.Translate, Icons.Outlined.Translate),
  NavItem(AppSection.AI_STUDIO, Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
  NavItem(AppSection.VOCABULARY, Icons.Rounded.School, Icons.Outlined.School),
  NavItem(AppSection.STATS, Icons.Rounded.BarChart, Icons.Outlined.BarChart),
  NavItem(AppSection.SETTINGS, Icons.Rounded.Settings, Icons.Outlined.Settings),
)

@Composable
private fun OpenReaderApp(
  viewModel: ReaderViewModel,
  isDarkTheme: Boolean,
) {
  val section by viewModel.section.collectAsStateWithLifecycle()
  val books by viewModel.books.collectAsStateWithLifecycle()
  val activeBookId by viewModel.activeBookId.collectAsStateWithLifecycle()
  val activeChapters by viewModel.activeChapters.collectAsStateWithLifecycle()
  val activeAnnotations by viewModel.activeBookAnnotations.collectAsStateWithLifecycle()
  val allAnnotations by viewModel.allAnnotations.collectAsStateWithLifecycle()
  val vocab by viewModel.vocab.collectAsStateWithLifecycle()
  val providers by viewModel.providers.collectAsStateWithLifecycle()
  val translationResult by viewModel.translationResult.collectAsStateWithLifecycle()
  val translationHistory by viewModel.translationHistory.collectAsStateWithLifecycle()
  val aiSelectedBookId by viewModel.aiSelectedBookId.collectAsStateWithLifecycle()
  val spoilerMode by viewModel.spoilerMode.collectAsStateWithLifecycle()
  val aiMessages by viewModel.aiChatMessages.collectAsStateWithLifecycle()
  val aiBusy by viewModel.aiBusy.collectAsStateWithLifecycle()
  val aiError by viewModel.aiError.collectAsStateWithLifecycle()
  val privacyAudit by viewModel.privacyAudit.collectAsStateWithLifecycle()
  val sessions by viewModel.readingSessions.collectAsStateWithLifecycle()
  val appearance by viewModel.appearance.collectAsStateWithLifecycle()
  val ttsState by viewModel.ttsState.collectAsStateWithLifecycle()
  val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
  val pendingConsent by viewModel.pendingConsent.collectAsStateWithLifecycle()
  val dictionaryCount by viewModel.dictionaryCount.collectAsStateWithLifecycle()
  val dictionaryQuery by viewModel.dictionaryQuery.collectAsStateWithLifecycle()
  val dictionaryResults by viewModel.dictionaryResults.collectAsStateWithLifecycle()
  val ggufInspection by viewModel.ggufInspection.collectAsStateWithLifecycle()
  val translatorPrefill by viewModel.translatorPrefill.collectAsStateWithLifecycle()
  val aiPrefill by viewModel.aiPrefill.collectAsStateWithLifecycle()
  val opdsState by viewModel.opdsState.collectAsStateWithLifecycle()
  val pendingBackupRestore by viewModel.pendingBackupRestore.collectAsStateWithLifecycle()
  val activeBookTranslations by viewModel.activeBookTranslations.collectAsStateWithLifecycle()
  val translateBookTranslations by viewModel.translateBookTranslations.collectAsStateWithLifecycle()
  val translateSelectedBookId by viewModel.translateSelectedBookId.collectAsStateWithLifecycle()
  val bookTranslationJobState by viewModel.bookTranslationJobState.collectAsStateWithLifecycle()
  val initialReaderDisplayMode by viewModel.initialReaderDisplayMode.collectAsStateWithLifecycle()
  val preferredReaderLang by viewModel.preferredReaderLang.collectAsStateWithLifecycle()
  val installedModels by viewModel.installedModels.collectAsStateWithLifecycle()
  val activeModelId by viewModel.activeModelId.collectAsStateWithLifecycle()
  val modelInstallProgress by viewModel.modelInstallProgress.collectAsStateWithLifecycle()
  val availableStorageBytes by viewModel.availableStorageBytes.collectAsStateWithLifecycle()
  val webDavConfig by viewModel.webDavConfig.collectAsStateWithLifecycle()
  val webDavBusy by viewModel.webDavBusy.collectAsStateWithLifecycle()
  val appLanguageCode by viewModel.appLanguageCode.collectAsStateWithLifecycle()
  val notebooks by viewModel.coordinator.allNotebooks.collectAsStateWithLifecycle()
  val webLookupEntries by viewModel.coordinator.webLookupEntries.collectAsStateWithLifecycle()
  val webLookupBusy by viewModel.coordinator.webLookupBusy.collectAsStateWithLifecycle()
  val webLookupError by viewModel.coordinator.webLookupError.collectAsStateWithLifecycle()
  val downloadingAnkiDeckId by viewModel.coordinator.downloadingAnkiDeckId.collectAsStateWithLifecycle()
  val downloadingDictionaryId by viewModel.coordinator.downloadingDictionaryId.collectAsStateWithLifecycle()
  val parallelReaderOpen by viewModel.coordinator.parallelReaderOpen.collectAsStateWithLifecycle()
  val parallelInitialBookId by viewModel.coordinator.parallelInitialBookId.collectAsStateWithLifecycle()
  val koReaderConfig by viewModel.coordinator.koReaderConfig.collectAsStateWithLifecycle()
  val s3Config by viewModel.coordinator.s3Config.collectAsStateWithLifecycle()
  val oAuthConfig by viewModel.coordinator.oAuthConfig.collectAsStateWithLifecycle()
  val cloudSyncBusy by viewModel.coordinator.syncBusy.collectAsStateWithLifecycle()
  val oauthLaunchUri by viewModel.coordinator.oauthLaunchUri.collectAsStateWithLifecycle()
  val speechConfig by viewModel.coordinator.speechConfig.collectAsStateWithLifecycle()
  val hasAzureTtsKey by viewModel.coordinator.hasAzureTtsKey.collectAsStateWithLifecycle()
  val installedVoicePacks by viewModel.coordinator.installedVoicePacks.collectAsStateWithLifecycle()
  val voiceDownloadProgress by viewModel.coordinator.voiceDownloadProgress.collectAsStateWithLifecycle()
  val isRecordingAsr by viewModel.coordinator.isRecordingAsr.collectAsStateWithLifecycle()
  val lastTranscript by viewModel.coordinator.lastTranscript.collectAsStateWithLifecycle()
  val offlineVoices = remember(ttsState.isReady) { viewModel.ttsManager.listOfflineVoices() }
  var selectedOfflineVoice by remember { mutableStateOf("") }

  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val context = androidx.compose.ui.platform.LocalContext.current

  var pendingExportContent by remember { mutableStateOf<String?>(null) }
  var pendingExportBytes by remember { mutableStateOf<ByteArray?>(null) }
  var pendingRestoreEnvelope by remember { mutableStateOf<String?>(null) }
  var showOpdsSheet by remember { mutableStateOf(false) }

  val importBookLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      viewModel.importBookFromUri(uri)
    }
  }

  val saveFileLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/octet-stream")
  ) { uri ->
    val content = pendingExportContent
    pendingExportContent = null
    if (uri != null && content != null) {
      scope.launch {
        runCatching {
          context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
          } ?: error("Unable to open destination file.")
          snackbarHostState.showSnackbar("Saved file successfully.")
        }.onFailure {
          snackbarHostState.showSnackbar("Save failed: ${it.message}")
        }
      }
    }
  }

  val saveEpubLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/epub+zip")
  ) { uri ->
    val bytes = pendingExportBytes
    pendingExportBytes = null
    if (uri != null && bytes != null) {
      scope.launch {
        runCatching {
          context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(bytes)
          } ?: error("Unable to open destination file.")
          snackbarHostState.showSnackbar("Saved translated EPUB successfully.")
        }.onFailure {
          snackbarHostState.showSnackbar("EPUB export failed: ${it.message}")
        }
      }
    }
  }

  val importThemeLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      scope.launch {
        runCatching {
          context.contentResolver.openInputStream(uri)?.use { it.bufferedReader(Charsets.UTF_8).readText() }
            ?: error("Could not read theme file.")
        }.onSuccess { text ->
          viewModel.importThemeJson(text)
        }.onFailure {
          snackbarHostState.showSnackbar("Theme import failed: ${it.message}")
        }
      }
    }
  }

  val restoreBackupLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      scope.launch {
        runCatching {
          context.contentResolver.openInputStream(uri)?.use { it.bufferedReader(Charsets.UTF_8).readText() }
            ?: error("Could not open backup file.")
        }.onSuccess { envelope ->
          pendingRestoreEnvelope = envelope
        }.onFailure {
          snackbarHostState.showSnackbar("Read failed: ${it.message}")
        }
      }
    }
  }

  val importDictionaryLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) viewModel.importDictionaryUri(uri)
  }

  val inspectGgufLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) viewModel.inspectGgufUri(uri)
  }

  val installGgufLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) viewModel.installGgufFromUri(uri)
  }

  val importVocabLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) viewModel.importVocabUri(uri)
  }

  pendingRestoreEnvelope?.let { envelope ->
    var pass by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { pendingRestoreEnvelope = null },
      title = { Text("Decrypt & Restore Backup") },
      text = {
        androidx.compose.material3.OutlinedTextField(
          value = pass,
          onValueChange = { pass = it },
          label = { Text("Backup passphrase") },
          visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
          modifier = Modifier.testTag("restore_passphrase_input"),
        )
      },
      confirmButton = {
        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
          androidx.compose.material3.OutlinedButton(
            enabled = pass.length >= 6,
            onClick = {
              scope.launch {
                val msg = viewModel.verifyEncryptedBackup(envelope, pass).fold(
                  onSuccess = { it },
                  onFailure = { "Verification failed: ${it.message}" },
                )
                snackbarHostState.showSnackbar(msg)
              }
            },
            modifier = Modifier.testTag("verify_backup_only_button"),
          ) { Text("Verify") }
          androidx.compose.material3.Button(
            enabled = pass.length >= 6,
            onClick = {
              viewModel.prepareBackupRestorePreview(envelope, pass)
              pendingRestoreEnvelope = null
            },
            modifier = Modifier.testTag("confirm_restore_button"),
          ) { Text("Preview Restore") }
        }
      },
      dismissButton = {
        androidx.compose.material3.TextButton(onClick = { pendingRestoreEnvelope = null }) { Text(LocalAppStrings.current.libraryCancel) }
      },
    )
  }

  pendingBackupRestore?.let { pending ->
    val p = pending.preview
    val dateStr = remember(p.exportedAtMs) {
      if (p.exportedAtMs > 0L) {
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
          .format(java.util.Date(p.exportedAtMs))
      } else "Unknown date"
    }
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { viewModel.dismissBackupRestorePreview() },
      title = { Text("Confirm Backup Merge") },
      text = {
        Text(
          "Backup v${p.schemaVersion} ($dateStr)\n\n" +
            "• Vocabulary cards to merge: ${p.totalVocab}\n" +
            "• Annotations matching local books: ${p.matchingAnnotations} of ${p.totalAnnotations}\n" +
            "• Books referenced: ${p.totalBooks} (${p.matchingBooks} already on device)\n\n" +
            "Existing local books and files are never deleted."
        )
      },
      confirmButton = {
        androidx.compose.material3.Button(
          onClick = { viewModel.confirmBackupRestore() },
          modifier = Modifier.testTag("confirm_backup_merge_button"),
        ) { Text("Merge Now") }
      },
      dismissButton = {
        androidx.compose.material3.TextButton(
          onClick = { viewModel.dismissBackupRestorePreview() },
        ) { Text("Cancel") }
      },
    )
  }

  if (showOpdsSheet) {
    val libraryTitles = remember(books) { books.map { it.title.trim().lowercase() }.toSet() }
    OpdsCatalogSheet(
      state = opdsState,
      libraryBookTitles = libraryTitles,
      onDismiss = { showOpdsSheet = false },
      onLoadFeed = { url, recordHistory -> viewModel.loadOpdsFeed(url, recordHistory = recordHistory) },
      onGoBack = { viewModel.goBackOpds() },
      onUpdateAuthSettings = { allowLoopback, user, pass -> viewModel.updateOpdsAuth(allowLoopback, user, pass) },
      onDownloadEntry = { entry, link -> viewModel.downloadOpdsEntry(entry, link) },
    )
  }

  LaunchedEffect(oauthLaunchUri) {
    oauthLaunchUri?.let { uri ->
      runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
      }.onFailure {
        snackbarHostState.showSnackbar("Could not open browser for sign-in.")
      }
      viewModel.coordinator.consumeOAuthLaunchUri()
    }
  }

  LaunchedEffect(bannerMessage) {
    bannerMessage?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.clearBanner()
    }
  }

  pendingConsent?.let { req ->
    ConsentDialog(
      request = req,
      onAllow = { viewModel.approveConsent() },
      onCancel = { viewModel.dismissConsent() },
    )
  }

  if (parallelReaderOpen) {
    ParallelReaderScreen(
      books = books,
      appearance = appearance,
      initialBookId = parallelInitialBookId ?: activeBookId,
      loadChapters = { id -> viewModel.getChaptersForParallel(id) },
      onBack = { viewModel.coordinator.closeParallelReader() },
    )
    return
  }

  val activeBook = books.firstOrNull { it.id == activeBookId }
  if (activeBook != null) {
    ReaderScreen(
      book = activeBook,
      chapters = activeChapters,
      chapterTranslations = activeBookTranslations,
      initialDisplayMode = initialReaderDisplayMode,
      preferredTranslationLang = preferredReaderLang,
      annotations = activeAnnotations,
      appearance = appearance,
      ttsState = ttsState,
      snackbarHostState = snackbarHostState,
      dictionaryQuery = dictionaryQuery,
      dictionaryResults = dictionaryResults,
      onDictionaryQueryChange = { viewModel.updateDictionaryQuery(it) },
      onSaveVocab = { w, def, phon -> viewModel.addVocab(word = w, translation = def, phonetic = phon, bookTitle = activeBook.title) },
      onBack = { viewModel.closeBook() },
      onUpdateAppearance = { viewModel.updateAppearance(it) },
      onChangeChapter = { ch -> viewModel.saveChapterPosition(activeBook.id, ch) },
      onChangePdfPage = { pg -> viewModel.savePdfPage(activeBook.id, pg) },
      onAddAnnotation = { chIdx, chTitle, quote, note, color, style ->
        viewModel.addAnnotation(activeBook.id, chIdx, chTitle, quote, note, color, style)
      },
      onDeleteAnnotation = { id -> viewModel.deleteAnnotation(id) },
      onToggleBookmark = { chIdx, chTitle, existingId ->
        viewModel.toggleBookmark(activeBook.id, chIdx, chTitle, existingId)
      },
      onTranslateQuote = { quote -> viewModel.sendQuoteToTranslator(quote) },
      onAskAiQuote = { quote -> viewModel.sendQuoteToAiStudio(quote, activeBook.id) },
      onPlayTts = { text, langTag -> viewModel.ttsManager.startReading(text, languageTag = langTag) },
      onPlayBilingualTts = { orig, trans, origLang, transLang ->
        viewModel.ttsManager.startBilingualReading(orig, trans, origLang, transLang)
      },
      onSkipPrevTts = { viewModel.ttsManager.skipPrevious() },
      onSkipNextTts = { viewModel.ttsManager.skipNext() },
      onStopTts = { viewModel.ttsManager.stop() },
      onSetTtsRate = { viewModel.ttsManager.setRate(it) },
      onSetSleepTimer = { viewModel.ttsManager.setSleepTimer(it) },
      onRecordReadingSeconds = { secs -> viewModel.recordReadingSeconds(activeBook.id, secs) },
      notebooks = notebooks,
      onSaveNotebook = { nb -> viewModel.coordinator.saveNotebook(nb) },
      onDeleteNotebook = { id -> viewModel.coordinator.deleteNotebook(id) },
      onOpenParallelReader = { viewModel.coordinator.openParallelReader(activeBook.id) },
      webLookupEntries = webLookupEntries,
      webLookupBusy = webLookupBusy,
      webLookupError = webLookupError,
      onLookupWiktionary = { q -> viewModel.coordinator.lookupWiktionary(q, AppLanguageCatalog.resolveEffectiveCode(appLanguageCode)) },
      onLookupWikipedia = { q -> viewModel.coordinator.lookupWikipedia(q, AppLanguageCatalog.resolveEffectiveCode(appLanguageCode)) },
      onClearWebLookup = { viewModel.coordinator.clearWebLookup() },
      ttsEngineMode = speechConfig.ttsEngine,
      onSelectTtsEngine = { mode -> viewModel.coordinator.saveSpeechConfig(speechConfig.copy(ttsEngine = mode), null) },
    )
    return
  }

  val appStrings = LocalAppStrings.current
  fun navLabel(s: AppSection): String = when (s) {
    AppSection.LIBRARY -> appStrings.navLibrary
    AppSection.TRANSLATOR -> appStrings.navTranslator
    AppSection.AI_STUDIO -> appStrings.navAiStudio
    AppSection.VOCABULARY -> appStrings.navVocab
    AppSection.STATS -> appStrings.navStats
    AppSection.SETTINGS -> appStrings.navSettings
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Scaffold(
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      bottomBar = {
        if (!useRail) {
          NavigationBar(windowInsets = WindowInsets.navigationBars) {
            navItems.forEach { item ->
              val selected = section == item.section
              val label = navLabel(item.section)
              NavigationBarItem(
                selected = selected,
                onClick = { viewModel.selectSection(item.section) },
                icon = {
                  Icon(
                    if (selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = label,
                  )
                },
                label = { Text(label) },
                alwaysShowLabel = false,
                modifier = Modifier.testTag("nav_${item.section.name.lowercase()}"),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        if (useRail) {
          NavigationRail {
            navItems.forEach { item ->
              val selected = section == item.section
              val label = navLabel(item.section)
              NavigationRailItem(
                selected = selected,
                onClick = { viewModel.selectSection(item.section) },
                icon = {
                  Icon(
                    if (selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = label,
                  )
                },
                label = { Text(label) },
                modifier = Modifier.testTag("rail_${item.section.name.lowercase()}"),
              )
            }
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
          when (section) {
            AppSection.LIBRARY -> LibraryScreen(
              books = books,
              onImportClick = {
                importBookLauncher.launch(
                  arrayOf(
                    "application/epub+zip",
                    "application/pdf",
                    "application/x-fictionbook+xml",
                    "application/vnd.comicbook+zip",
                    "application/zip",
                    "text/plain",
                    "text/html",
                    "text/markdown",
                    "*/*",
                  )
                )
              },
              onLoadSampleClick = { viewModel.loadPublicDomainSample() },
              onOpenCatalogClick = { showOpdsSheet = true },
              onOpenBook = { viewModel.openBook(it) },
              onToggleFavorite = { viewModel.toggleFavorite(it) },
              onUpdateBook = { book, title, author, shelf, tags, finished, accent ->
                viewModel.updateBookMetadata(book, title, author, shelf, tags, finished, accent)
              },
              onDeleteBook = { viewModel.deleteBook(it) },
            )
            AppSection.TRANSLATOR -> TranslatorScreen(
              books = books,
              selectedBookId = translateSelectedBookId,
              chapterTranslations = translateBookTranslations,
              bookJobState = bookTranslationJobState,
              providers = providers,
              result = translationResult,
              history = translationHistory,
              prefillText = translatorPrefill,
              onPrefillConsumed = { viewModel.consumeTranslatorPrefill() },
              onTargetLangChanged = { viewModel.setTranslateTargetLang(it) },
              onSelectBook = { viewModel.selectTranslateBook(it) },
              onTranslate = { txt, src, tgt, p -> viewModel.requestTranslation(txt, src, tgt, p) },
              onStartTranslateBook = { book, src, tgt, p, glossary ->
                viewModel.startFullBookTranslation(book, src, tgt, p, glossary)
              },
              onCancelTranslateBook = { viewModel.cancelFullBookTranslation() },
              onReadTranslatedBook = { book, lang ->
                viewModel.openBook(book.id, com.example.ui.screens.ReadingDisplayMode.TRANSLATED, preferredLang = lang)
              },
              onExportTranslatedEpub = { book, lang ->
                scope.launch {
                  viewModel.buildExportTranslatedEpubBytes(book, lang).fold(
                    onSuccess = { bytes ->
                      pendingExportBytes = bytes
                      val slug = book.title.replace(Regex("[^a-zA-Z0-9]+"), "_").trim('_').lowercase().ifBlank { "book" }
                      saveEpubLauncher.launch("${slug}_${lang}.epub")
                    },
                    onFailure = { err ->
                      snackbarHostState.showSnackbar("EPUB export failed: ${err.message}")
                    },
                  )
                }
              },
              onExportTranslatedBook = { book, lang, fmt ->
                scope.launch {
                  pendingExportContent = viewModel.buildExportTranslatedBook(book, lang, fmt)
                  val slug = book.title.replace(Regex("[^a-zA-Z0-9]+"), "_").trim('_').lowercase().ifBlank { "book" }
                  saveFileLauncher.launch("${slug}_${lang}.${fmt.lowercase()}")
                }
              },
              onClearBookTranslations = { book, lang -> viewModel.clearBookTranslations(book, lang) },
              onSaveVocab = { w, t, src, tgt -> viewModel.addVocab(w, t, src = src, tgt = tgt) },
              onOpenSettings = { viewModel.selectSection(AppSection.SETTINGS) },
            )
            AppSection.AI_STUDIO -> AiStudioScreen(
              books = books,
              selectedBookId = aiSelectedBookId,
              providers = providers,
              spoilerMode = spoilerMode,
              messages = aiMessages,
              isBusy = aiBusy,
              error = aiError,
              prefillPrompt = aiPrefill,
              onPrefillConsumed = { viewModel.consumeAiPrefill() },
              onSelectBook = { viewModel.selectAiBook(it) },
              onSelectSpoilerMode = { viewModel.setSpoilerMode(it) },
              onAsk = { q, p -> viewModel.askBook(q, p) },
              onClearChat = { viewModel.clearChat(it) },
            )
            AppSection.VOCABULARY -> VocabularyScreen(
              vocabList = vocab,
              annotations = allAnnotations,
              books = books,
              notebooks = notebooks,
              dictionaryCount = dictionaryCount,
              dictionaryQuery = dictionaryQuery,
              dictionaryResults = dictionaryResults,
              webLookupEntries = webLookupEntries,
              webLookupBusy = webLookupBusy,
              webLookupError = webLookupError,
              onAddVocab = { w, t, ctx -> viewModel.addVocab(w, t, ctx) },
              onReview = { entry, q -> viewModel.reviewVocab(entry, q) },
              onDelete = { viewModel.deleteVocab(it) },
              onDeleteAnnotation = { viewModel.deleteAnnotation(it) },
              onDictionaryQueryChange = { viewModel.updateDictionaryQuery(it) },
              onLookupWiktionary = { q -> viewModel.coordinator.lookupWiktionary(q, AppLanguageCatalog.resolveEffectiveCode(appLanguageCode)) },
              onLookupWikipedia = { q -> viewModel.coordinator.lookupWikipedia(q, AppLanguageCatalog.resolveEffectiveCode(appLanguageCode)) },
              onClearWebLookup = { viewModel.coordinator.clearWebLookup() },
              onImportDictionaryClick = {
                importDictionaryLauncher.launch(arrayOf("application/zip", "text/tab-separated-values", "text/plain", "application/json", "*/*"))
              },
              onClearDictionary = { viewModel.clearDictionary() },
              onSaveNotebook = { nb -> viewModel.coordinator.saveNotebook(nb) },
              onDeleteNotebook = { id -> viewModel.coordinator.deleteNotebook(id) },
              onExportVocab = { fmt ->
                scope.launch {
                  pendingExportContent = viewModel.buildExportVocabDeck(fmt)
                  saveFileLauncher.launch("open_reader_flashcards.${fmt.lowercase()}")
                }
              },
              onImportVocabClick = {
                importVocabLauncher.launch(arrayOf("text/tab-separated-values", "text/plain", "application/json", "*/*"))
              },
              preferredLangCode = appLanguageCode,
              downloadingAnkiDeckId = downloadingAnkiDeckId,
              onDownloadDefaultAnkiDeck = { deck -> viewModel.coordinator.downloadDefaultAnkiDeck(deck) },
              onDownloadCustomAnkiUrl = { url, src, tgt -> viewModel.coordinator.downloadAnkiDeckFromUrl(url, src, tgt) },
              downloadingDictionaryId = downloadingDictionaryId,
              onDownloadDefaultDictionary = { dict -> viewModel.coordinator.downloadDefaultDictionary(dict) },
              onDownloadCustomDictionaryUrl = { url, src, tgt -> viewModel.coordinator.downloadDictionaryFromUrl(url, src, tgt) },
            )
            AppSection.STATS -> StatsScreen(
              books = books,
              annotations = allAnnotations,
              vocab = vocab,
              sessions = sessions,
            )
            AppSection.SETTINGS -> SettingsScreen(
              isDarkTheme = isDarkTheme,
              appLanguageCode = appLanguageCode,
              appearance = appearance,
              providers = providers,
              auditLogs = privacyAudit,
              ggufInspection = ggufInspection,
              deviceRamMb = viewModel.deviceRamMb,
              deviceSpecProfile = viewModel.deviceSpecProfile,
              installedModels = installedModels,
              activeModelId = activeModelId,
              modelInstallProgress = modelInstallProgress,
              availableStorageBytes = availableStorageBytes,
              webDavConfig = webDavConfig,
              webDavBusy = webDavBusy,
              koReaderConfig = koReaderConfig,
              s3Config = s3Config,
              oAuthConfig = oAuthConfig,
              cloudSyncBusy = cloudSyncBusy,
              speechConfig = speechConfig,
              hasAzureTtsKey = hasAzureTtsKey,
              offlineVoices = offlineVoices,
              selectedOfflineVoice = selectedOfflineVoice,
              installedVoicePacks = installedVoicePacks,
              voiceDownloadProgress = voiceDownloadProgress,
              isRecordingAsr = isRecordingAsr,
              lastTranscript = lastTranscript,
              onToggleDarkTheme = { viewModel.toggleAppDarkTheme(isDarkTheme) },
              onSelectAppLanguage = { viewModel.setAppLanguage(it) },
              onUpdateAppearance = { viewModel.updateAppearance(it) },
              onExportThemeJson = {
                pendingExportContent = viewModel.exportThemeJson()
                saveFileLauncher.launch("open_reader_theme.json")
              },
              onImportThemeClick = {
                importThemeLauncher.launch(arrayOf("application/json", "*/*"))
              },
              onSaveProvider = { p, secret -> viewModel.saveProvider(p, secret) },
              onTestProvider = { viewModel.testProvider(it) },
              onExportAnnotations = { fmt ->
                scope.launch {
                  pendingExportContent = viewModel.buildExportAnnotations(fmt)
                  saveFileLauncher.launch("open_reader_annotations.${fmt.lowercase()}")
                }
              },
              onExportEncryptedBackup = { pass ->
                scope.launch {
                  viewModel.buildEncryptedBackup(pass).fold(
                    onSuccess = { encrypted ->
                      pendingExportContent = encrypted
                      saveFileLauncher.launch("open_reader_backup.enc.json")
                    },
                    onFailure = { snackbarHostState.showSnackbar("Backup failed: ${it.message}") }
                  )
                }
              },
              onRestoreBackupClick = {
                restoreBackupLauncher.launch(arrayOf("application/json", "*/*"))
              },
              onSaveWebDavConfig = { url, user, pass, file ->
                viewModel.saveWebDavConfig(url, user, pass, file)
              },
              onTestWebDavConnection = { viewModel.testWebDavConnection() },
              onUploadBackupToWebDav = { pass -> viewModel.uploadBackupToWebDav(pass) },
              onPullBackupFromWebDav = { pass -> viewModel.pullBackupFromWebDav(pass) },
              onSaveKoReader = { url, user, pass -> viewModel.coordinator.saveKoReaderConfig(url, user, pass) },
              onTestKoReader = { registerIfMissing -> viewModel.coordinator.testKoReader(registerIfMissing) },
              onSaveS3 = { ep, bucket, region, key, ak, sk -> viewModel.coordinator.saveS3Config(ep, bucket, region, key, ak, sk) },
              onUploadS3 = { pass -> viewModel.coordinator.uploadBackupToS3(pass) },
              onPullS3 = { pass -> viewModel.coordinator.pullBackupFromS3(pass) },
              onSaveOAuthClientIds = { driveId, oneDriveId -> viewModel.coordinator.saveOAuthClientIds(driveId, oneDriveId) },
              onConnectOAuth = { provider -> viewModel.coordinator.beginOAuth(provider) },
              onUploadOAuth = { provider, pass -> viewModel.coordinator.uploadBackupToOAuth(provider, pass) },
              onPullOAuth = { provider, pass -> viewModel.coordinator.pullBackupFromOAuth(provider, pass) },
              onSaveSpeechConfig = { cfg, azureKey -> viewModel.coordinator.saveSpeechConfig(cfg, azureKey) },
              onSelectOfflineVoice = { voiceName ->
                if (viewModel.ttsManager.selectOfflineVoice(voiceName)) {
                  selectedOfflineVoice = voiceName
                }
              },
              onDownloadVoicePack = { model -> viewModel.coordinator.downloadVoicePack(model) },
              onDeleteVoicePack = { pack -> viewModel.coordinator.deleteVoicePack(pack) },
              onToggleAsrRecording = { viewModel.coordinator.toggleAsrRecording() },
              onInspectGgufClick = {
                inspectGgufLauncher.launch(arrayOf("*/*"))
              },
              onInstallGgufFileClick = {
                installGgufLauncher.launch(arrayOf("*/*"))
              },
              onDownloadGgufUrl = { url, name, sha ->
                viewModel.downloadGgufFromUrl(url, name, sha)
              },
              onCancelModelInstall = { viewModel.cancelModelInstall() },
              onSelectActiveModel = { viewModel.selectActiveModel(it) },
              onActivateGgufForAi = { model -> viewModel.activateGgufForAi(model) },
              onDeleteInstalledModel = { viewModel.deleteInstalledModel(it) },
              onClearPrivacyLogs = { viewModel.clearPrivacyLogs() },
            )
          }
        }
      }
    }
  }
}
