package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.audio.ReaderMediaService
import com.example.data.audio.TtsEngineMode
import com.example.data.audio.TtsUiState
import com.example.data.db.AnnotationEntity
import com.example.data.db.BookEntity
import com.example.data.db.ChapterEntity
import com.example.data.db.ChapterTranslationEntity
import com.example.data.db.DictionaryEntryEntity
import com.example.data.db.NotebookEntity
import com.example.data.reader.BionicTextTransformer
import com.example.data.reader.BookTranslationChunker
import com.example.data.reader.CbzParser
import com.example.data.reader.NativeDjvuBridge
import com.example.data.reader.OfflineOcrManager
import com.example.data.reader.PdfPageRenderer
import com.example.data.reader.QuoteCardGenerator
import com.example.data.reader.WebLookupEntry
import com.example.data.repository.ReadingStatsCalculator
import com.example.data.rust.RustCoreBridge
import com.example.ui.components.NotebookEditorSheet
import com.example.ui.state.LocalAppStrings
import com.example.ui.state.ReaderAppearance
import com.example.ui.theme.ReaderThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

enum class ReadingDisplayMode(val label: String) {
  ORIGINAL("Original"),
  TRANSLATED("Translated"),
  BILINGUAL("Bilingual"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
  book: BookEntity,
  chapters: List<ChapterEntity>,
  chapterTranslations: List<ChapterTranslationEntity> = emptyList(),
  preferredTranslationLang: String? = null,
  initialDisplayMode: ReadingDisplayMode = ReadingDisplayMode.ORIGINAL,
  annotations: List<AnnotationEntity>,
  appearance: ReaderAppearance,
  ttsState: TtsUiState,
  snackbarHostState: SnackbarHostState? = null,
  dictionaryQuery: String = "",
  dictionaryResults: List<DictionaryEntryEntity> = emptyList(),
  onDictionaryQueryChange: (String) -> Unit = {},
  onSaveVocab: (word: String, definition: String, phonetic: String) -> Unit = { _, _, _ -> },
  onBack: () -> Unit,
  onUpdateAppearance: ((ReaderAppearance) -> ReaderAppearance) -> Unit,
  onChangeChapter: (Int) -> Unit,
  onChangePdfPage: (Int) -> Unit,
  onAddAnnotation: (chapterIdx: Int, chapterTitle: String, quote: String, note: String, color: String, style: String) -> Unit,
  onDeleteAnnotation: (String) -> Unit,
  onToggleBookmark: (chapterIdx: Int, chapterTitle: String, existingBookmarkId: String?) -> Unit,
  onTranslateQuote: (String) -> Unit,
  onAskAiQuote: (String) -> Unit,
  onPlayTts: (text: String, languageTag: String?) -> Unit,
  onPlayBilingualTts: (orig: String, trans: String, origLang: String?, transLang: String?) -> Unit = { _, _, _, _ -> },
  onSkipPrevTts: () -> Unit = {},
  onSkipNextTts: () -> Unit = {},
  onStopTts: () -> Unit,
  onSetTtsRate: (Float) -> Unit,
  onSetSleepTimer: (Int) -> Unit,
  onRecordReadingSeconds: (Long) -> Unit,
  notebooks: List<NotebookEntity> = emptyList(),
  onSaveNotebook: (NotebookEntity) -> Unit = {},
  onDeleteNotebook: (String) -> Unit = {},
  onOpenParallelReader: () -> Unit = {},
  webLookupEntries: List<WebLookupEntry> = emptyList(),
  webLookupBusy: Boolean = false,
  webLookupError: String? = null,
  onLookupWiktionary: (String) -> Unit = {},
  onLookupWikipedia: (String) -> Unit = {},
  onClearWebLookup: () -> Unit = {},
  ttsEngineMode: TtsEngineMode = TtsEngineMode.DEVICE_OFFLINE,
  onSelectTtsEngine: (TtsEngineMode) -> Unit = {},
) {
  BackHandler(onBack = onBack)
  val appStrings = LocalAppStrings.current
  fun modeLabel(mode: ReadingDisplayMode): String = when (mode) {
    ReadingDisplayMode.ORIGINAL -> appStrings.readerModeOriginal
    ReadingDisplayMode.TRANSLATED -> appStrings.readerModeTranslated
    ReadingDisplayMode.BILINGUAL -> appStrings.readerModeBilingual
  }

  val openTimestamp = remember(book.id) { System.currentTimeMillis() }
  DisposableEffect(book.id) {
    onDispose {
      val elapsedSec = ((System.currentTimeMillis() - openTimestamp) / 1000L).coerceAtLeast(0L)
      onRecordReadingSeconds(elapsedSec)
    }
  }

  var chapterIdx by remember(book.id) {
    mutableIntStateOf(book.currentChapter.coerceAtLeast(0))
  }
  var initialChapterRestored by remember(book.id) { mutableStateOf(false) }
  LaunchedEffect(book.id, chapters.size) {
    if (chapters.isNotEmpty()) {
      if (!initialChapterRestored) {
        chapterIdx = book.currentChapter.coerceIn(0, chapters.lastIndex)
        initialChapterRestored = true
      } else if (chapterIdx >= chapters.size) {
        chapterIdx = chapters.lastIndex
      }
    }
  }
  var pdfPage by remember(book.id, book.currentPage) {
    mutableIntStateOf(book.currentPage.coerceIn(0, (book.totalPages - 1).coerceAtLeast(0)))
  }
  var showChrome by remember { mutableStateOf(true) }
  var showTocSheet by remember { mutableStateOf(false) }
  var showStyleSheet by remember { mutableStateOf(false) }
  var showAnnotateSheet by remember { mutableStateOf(false) }
  var showSearchSheet by remember { mutableStateOf(false) }
  var showOcrSheet by remember { mutableStateOf(false) }
  var showDictionarySheet by remember { mutableStateOf(false) }
  var showNotebookSheet by remember { mutableStateOf(false) }
  var showToolsSheet by remember { mutableStateOf(false) }
  var showTtsBar by remember { mutableStateOf(false) }
  var displayMode by remember(book.id, initialDisplayMode) { mutableStateOf(initialDisplayMode) }
  val isDjvuRaster = book.format == "DJVU" && NativeDjvuBridge.isAvailable()
  val isPageBased = book.format == "PDF" || book.format == "CBZ" || isDjvuRaster
  val activityContext = androidx.compose.ui.platform.LocalContext.current
  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) {
    // Proceed starting foreground narration regardless; notification shade simply hides on API 33+ if denied.
    ReaderMediaService.startBookNarration(activityContext, book.id)
  }

  val scopedTranslations = remember(chapterTranslations, preferredTranslationLang) {
    if (chapterTranslations.isEmpty()) emptyList()
    else {
      val lang = preferredTranslationLang?.takeIf { it.isNotBlank() }
        ?: chapterTranslations.maxByOrNull { it.updatedAtMs }?.targetLang
      if (lang == null) chapterTranslations else chapterTranslations.filter { it.targetLang == lang }
    }
  }
  val currentChapter = chapters.getOrNull(chapterIdx)
  val currentTranslation = remember(scopedTranslations, chapterIdx) {
    scopedTranslations.firstOrNull { it.spineIndex == chapterIdx }
  }
  val bg = remember(appearance) {
    runCatching { Color(android.graphics.Color.parseColor(appearance.effectiveBgHex)) }
      .getOrDefault(appearance.themeMode.bgColor)
  }
  val fg = remember(appearance) {
    runCatching { Color(android.graphics.Color.parseColor(appearance.effectiveFgHex)) }
      .getOrDefault(appearance.themeMode.fgColor)
  }

  Box(modifier = Modifier.fillMaxSize()) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(bg)
      .windowInsetsPadding(WindowInsets.statusBars)
      .windowInsetsPadding(WindowInsets.navigationBars),
  ) {
    AnimatedVisibility(visible = showChrome) {
      Surface(color = bg, tonalElevation = 2.dp) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = onBack, modifier = Modifier.testTag("reader_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back), tint = fg)
          }
          Column(
            modifier = Modifier
              .weight(1f)
              .clickable { showChrome = !showChrome },
          ) {
            Text(
              book.title,
              style = MaterialTheme.typography.titleMedium,
              color = fg,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              if (isPageBased) "Page ${pdfPage + 1} of ${book.totalPages}"
              else currentChapter?.title ?: "Reading",
              style = MaterialTheme.typography.labelMedium,
              color = fg.copy(alpha = 0.72f),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (!isPageBased) {
            IconButton(onClick = { showTtsBar = !showTtsBar }, modifier = Modifier.testTag("reader_tts_button")) {
              Icon(Icons.Outlined.Headphones, contentDescription = appStrings.readAloud, tint = if (showTtsBar) MaterialTheme.colorScheme.primary else fg)
            }
          }
          val currentLocIdx = if (isPageBased) pdfPage else chapterIdx
          val currentLocTitle = if (isPageBased) "Page ${pdfPage + 1}" else (currentChapter?.title ?: "Chapter ${chapterIdx + 1}")
          val existingBookmark = remember(annotations, currentLocIdx) {
            annotations.firstOrNull { it.style == "bookmark" && it.chapterIndex == currentLocIdx }
          }
          IconButton(
            onClick = { onToggleBookmark(currentLocIdx, currentLocTitle, existingBookmark?.id) },
            modifier = Modifier.testTag("reader_bookmark_toggle_button"),
          ) {
            Icon(
              if (existingBookmark != null) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
              contentDescription = stringResource(R.string.cd_toggle_bookmark),
              tint = if (existingBookmark != null) MaterialTheme.colorScheme.secondary else fg,
            )
          }
          if (!isPageBased) {
            IconButton(onClick = { showStyleSheet = true }, modifier = Modifier.testTag("reader_style_button")) {
              Icon(Icons.Outlined.TextFields, contentDescription = appStrings.readerStyle, tint = fg)
            }
          }
          IconButton(onClick = { showTocSheet = true }, modifier = Modifier.testTag("reader_toc_button")) {
            Icon(Icons.Outlined.FormatListBulleted, contentDescription = appStrings.readerChapters, tint = fg)
          }
          IconButton(onClick = { showToolsSheet = true }, modifier = Modifier.testTag("reader_more_tools_button")) {
            Icon(Icons.Rounded.MoreVert, contentDescription = appStrings.readerMoreTools, tint = fg)
          }
        }
      }
    }

    HorizontalDivider(color = fg.copy(alpha = 0.1f))

    // Main Reading Viewport
    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      when {
        book.format == "PDF" -> PdfViewport(filePath = book.filePath, pageIndex = pdfPage)
        book.format == "CBZ" -> CbzViewport(filePath = book.filePath, pageIndex = pdfPage)
        isDjvuRaster -> DjvuViewport(filePath = book.filePath, pageIndex = pdfPage)
        currentChapter != null -> SandboxedHtmlViewport(
          chapter = currentChapter,
          translation = currentTranslation,
          displayMode = displayMode,
          appearance = appearance,
        )
        else -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Text("No readable content loaded.", color = fg)
        }
      }
      if (appearance.readingRulerEnabled) {
        ReadingRulerOverlay(fgColor = fg)
      }
    }

    // Active TTS Control Bar
    AnimatedVisibility(visible = showTtsBar && !isPageBased) {
      Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 4.dp) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
          if (ttsState.activeSentence.isNotBlank()) {
            val sentenceText = ttsState.activeSentence
            val highlightColor = MaterialTheme.colorScheme.primaryContainer
            val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
            val annotated = remember(sentenceText, ttsState.activeWordStart, ttsState.activeWordEnd, highlightColor, highlightFg) {
              buildAnnotatedString {
                append(sentenceText)
                val ws = ttsState.activeWordStart
                val we = ttsState.activeWordEnd
                if (ws in 0 until we && we <= sentenceText.length) {
                  addStyle(
                    SpanStyle(
                      background = highlightColor,
                      color = highlightFg,
                      fontWeight = FontWeight.SemiBold,
                    ),
                    start = ws,
                    end = we,
                  )
                }
              }
            }
            Text(
              text = annotated,
              style = MaterialTheme.typography.bodyMedium,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
          }
          ttsState.languageNote?.let { note ->
            Text(
              note,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.secondary,
            )
            Spacer(Modifier.height(4.dp))
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            if (ttsState.isPlaying) {
              IconButton(onClick = onSkipPrevTts, modifier = Modifier.testTag("tts_prev_button")) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous sentence")
              }
              IconButton(onClick = onStopTts, modifier = Modifier.testTag("tts_stop_button")) {
                Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.cd_tts_stop))
              }
              IconButton(onClick = onSkipNextTts, modifier = Modifier.testTag("tts_next_button")) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next sentence")
              }
              if (ttsState.totalSentences > 0) {
                Text(
                  "${ttsState.currentSentenceIndex + 1}/${ttsState.totalSentences}",
                  style = MaterialTheme.typography.labelSmall,
                )
              }
            } else {
              Button(
                onClick = {
                  when {
                    displayMode == ReadingDisplayMode.BILINGUAL && currentTranslation != null && currentChapter != null -> {
                      onPlayBilingualTts(
                        currentChapter.plainText,
                        currentTranslation.translatedText,
                        currentTranslation.sourceLang,
                        currentTranslation.targetLang,
                      )
                    }
                    displayMode == ReadingDisplayMode.TRANSLATED && currentTranslation != null -> {
                      onPlayTts(currentTranslation.translatedText, currentTranslation.targetLang)
                    }
                    else -> {
                      currentChapter?.plainText?.takeIf { it.isNotBlank() }?.let { onPlayTts(it, null) }
                    }
                  }
                },
                modifier = Modifier.testTag("tts_start_button"),
              ) {
                Text(
                  when {
                    displayMode == ReadingDisplayMode.BILINGUAL && currentTranslation != null -> modeLabel(ReadingDisplayMode.BILINGUAL)
                    displayMode == ReadingDisplayMode.TRANSLATED && currentTranslation != null -> "${appStrings.readAloud} (${currentTranslation.targetLang.uppercase()})"
                    else -> appStrings.readAloud
                  }
                )
              }
            }
            Spacer(Modifier.weight(0.05f))
            Text("${"%.1f".format(ttsState.rate)}×", style = MaterialTheme.typography.labelSmall)
            Slider(
              value = ttsState.rate,
              onValueChange = onSetTtsRate,
              valueRange = 0.7f..1.8f,
              modifier = Modifier.weight(1f),
            )
            FilterChip(
              selected = ttsState.sleepMinutesRemaining > 0,
              onClick = { onSetSleepTimer(if (ttsState.sleepMinutesRemaining > 0) 0 else 15) },
              label = { Text(if (ttsState.sleepMinutesRemaining > 0) "${ttsState.sleepMinutesRemaining}m" else "Timer") },
            )
          }
          LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
          ) {
            items(TtsEngineMode.entries) { engine ->
              FilterChip(
                selected = ttsEngineMode == engine,
                onClick = { onSelectTtsEngine(engine) },
                label = { Text(engine.label) },
                modifier = Modifier.testTag("tts_engine_${engine.name.lowercase()}"),
              )
            }
          }
        }
      }
    }

    // Bottom Page / Chapter Navigator
    AnimatedVisibility(visible = showChrome) {
      Surface(color = bg, tonalElevation = 2.dp) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          val canPrev = if (isPageBased) pdfPage > 0 else chapterIdx > 0
          val canNext = if (isPageBased) pdfPage + 1 < book.totalPages else chapterIdx + 1 < chapters.size
          IconButton(
            enabled = canPrev,
            onClick = {
              if (isPageBased) {
                pdfPage -= 1
                onChangePdfPage(pdfPage)
              } else {
                chapterIdx -= 1
                onChangeChapter(chapterIdx)
              }
            },
            modifier = Modifier.testTag("reader_prev_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = appStrings.readerPrev, tint = if (canPrev) fg else fg.copy(alpha = 0.3f))
          }
          val progressFrac = if (isPageBased) {
            RustCoreBridge.computeProgress(pdfPage, book.totalPages.coerceAtLeast(1), 1f)
          } else {
            RustCoreBridge.computeProgress(chapterIdx, chapters.size.coerceAtLeast(1), 1f)
          }
          val pct = (progressFrac * 100f).toInt().coerceIn(0, 100)
          val etaMins = remember(book.totalWords, progressFrac) {
            ReadingStatsCalculator.estimateRemainingMinutes(book.totalWords, progressFrac)
          }
          val etaSuffix = etaMins?.let { " • ~${it}m" }.orEmpty()
          Text(
            text = if (isPageBased) "${pdfPage + 1}/${book.totalPages} ($pct%)$etaSuffix"
            else "${chapterIdx + 1}/${chapters.size.coerceAtLeast(1)} ($pct%)$etaSuffix • ${annotations.size} ${appStrings.readerHighlights}",
            style = MaterialTheme.typography.labelSmall,
            color = fg.copy(alpha = 0.8f),
          )
          IconButton(
            enabled = canNext,
            onClick = {
              if (isPageBased) {
                pdfPage += 1
                onChangePdfPage(pdfPage)
              } else {
                chapterIdx += 1
                onChangeChapter(chapterIdx)
              }
            },
            modifier = Modifier.testTag("reader_next_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = appStrings.readerNext, tint = if (canNext) fg else fg.copy(alpha = 0.3f))
          }
        }
      }
    }
  }
    snackbarHostState?.let { host ->
      SnackbarHost(
        hostState = host,
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .windowInsetsPadding(WindowInsets.navigationBars)
          .padding(bottom = 58.dp),
      )
    }
  }

  if (showTocSheet) {
    ModalBottomSheet(onDismissRequest = { showTocSheet = false }) {
      Text(appStrings.readerChapters, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
      Spacer(Modifier.height(10.dp))
      LazyColumn(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(340.dp)) {
        if (isPageBased) {
          items((0 until book.totalPages).toList()) { p ->
            Text(
              "Page ${p + 1}",
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  pdfPage = p
                  onChangePdfPage(p)
                  showTocSheet = false
                }
                .padding(14.dp),
            )
          }
        } else {
          items(chapters) { ch ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  chapterIdx = ch.spineIndex
                  onChangeChapter(ch.spineIndex)
                  showTocSheet = false
                }
                .padding(14.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(ch.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text("${ch.wordCount}w", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
        }
        if (annotations.isNotEmpty()) {
          item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text("Saved Highlights (${annotations.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(8.dp))
          }
          items(annotations, key = { it.id }) { ann ->
            Row(
              modifier = Modifier.fillMaxWidth().padding(8.dp),
              verticalAlignment = Alignment.Top,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Ch ${ann.chapterIndex + 1} • ${ann.style} (${ann.color})", style = MaterialTheme.typography.labelSmall)
                Text("“${ann.quote}”", style = MaterialTheme.typography.bodyMedium)
                if (ann.note.isNotBlank()) Text(ann.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              IconButton(onClick = {
                QuoteCardGenerator.shareQuoteCardImage(
                  context = activityContext,
                  quote = ann.quote,
                  bookTitle = book.title,
                  author = book.author,
                  chapterTitle = currentChapter?.title ?: "Ch ${ann.chapterIndex + 1}",
                  appearance = appearance,
                ).onSuccess { cardIntent ->
                  activityContext.startActivity(Intent.createChooser(cardIntent, "Share stylized quote card"))
                }
              }) {
                Icon(Icons.Outlined.Image, contentDescription = "Share PNG quote card")
              }
              IconButton(onClick = {
                val shareText = buildString {
                  append("“").append(ann.quote).append("”")
                  if (ann.note.isNotBlank()) append("\n\n").append(ann.note)
                  append("\n— ").append(book.title)
                  if (book.author.isNotBlank()) append(" (${book.author})")
                }
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                  type = "text/plain"
                  putExtra(Intent.EXTRA_TEXT, shareText)
                }
                activityContext.startActivity(Intent.createChooser(sendIntent, "Share quote"))
              }) {
                Icon(Icons.Outlined.Share, contentDescription = "Share quote")
              }
              androidx.compose.material3.TextButton(onClick = { onDeleteAnnotation(ann.id) }) {
                Text("Delete")
              }
            }
          }
        }
      }
      Spacer(Modifier.height(20.dp))
    }
  }

  if (showStyleSheet) {
    ModalBottomSheet(onDismissRequest = { showStyleSheet = false }) {
      Column(
        modifier = Modifier
          .padding(horizontal = 20.dp, vertical = 12.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(appStrings.readerStyle, style = MaterialTheme.typography.titleLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(ReaderThemeMode.entries) { mode ->
            FilterChip(
              selected = appearance.themeMode == mode,
              onClick = { onUpdateAppearance { it.copy(themeMode = mode) } },
              label = { Text(mode.label) },
              modifier = Modifier.testTag("reader_theme_${mode.name.lowercase()}"),
            )
          }
        }
        Text("Font Size: ${appearance.fontSizeSp}px", style = MaterialTheme.typography.labelLarge)
        Slider(
          value = appearance.fontSizeSp.toFloat(),
          onValueChange = { v -> onUpdateAppearance { it.copy(fontSizeSp = v.toInt()) } },
          valueRange = 13f..28f,
        )
        Text("Line Spacing: ${"%.2f".format(appearance.lineHeight)}", style = MaterialTheme.typography.labelLarge)
        Slider(
          value = appearance.lineHeight,
          onValueChange = { v -> onUpdateAppearance { it.copy(lineHeight = v) } },
          valueRange = 1.25f..2.2f,
        )
        Text("Horizontal Margin: ${appearance.horizontalPaddingPx}px", style = MaterialTheme.typography.labelLarge)
        Slider(
          value = appearance.horizontalPaddingPx.toFloat(),
          onValueChange = { v -> onUpdateAppearance { it.copy(horizontalPaddingPx = v.toInt()) } },
          valueRange = 12f..56f,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = !appearance.paginatedMode,
            onClick = { onUpdateAppearance { it.copy(paginatedMode = false) } },
            label = { Text("Scroll") },
            modifier = Modifier.testTag("reader_layout_scroll"),
          )
          FilterChip(
            selected = appearance.paginatedMode,
            onClick = { onUpdateAppearance { it.copy(paginatedMode = true) } },
            label = { Text("Paginated Columns") },
            modifier = Modifier.testTag("reader_layout_paginated"),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("Serif" to "Georgia, serif", "Sans" to "sans-serif", "Mono" to "monospace").forEach { (label, css) ->
            FilterChip(
              selected = appearance.fontFamilyCss == css,
              onClick = { onUpdateAppearance { it.copy(fontFamilyCss = css) } },
              label = { Text(label) },
            )
          }
        }
        Text("Writing Mode", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("LTR" to "Horizontal", "RTL" to "RTL", "VERTICAL" to "Vertical").forEach { (mode, label) ->
            FilterChip(
              selected = appearance.writingMode == mode,
              onClick = { onUpdateAppearance { it.copy(writingMode = mode) } },
              label = { Text(label) },
              modifier = Modifier.testTag("reader_writing_${mode.lowercase()}"),
            )
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Reading Ruler", style = MaterialTheme.typography.labelLarge)
            Text("Draggable focus guide line over the page", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Switch(
            checked = appearance.readingRulerEnabled,
            onCheckedChange = { enabled -> onUpdateAppearance { it.copy(readingRulerEnabled = enabled) } },
            modifier = Modifier.testTag("reader_ruler_toggle"),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Bionic Reading Stems", style = MaterialTheme.typography.labelLarge)
            Text("Bold word openings for faster eye fixation", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Switch(
            checked = appearance.bionicReadingEnabled,
            onCheckedChange = { enabled -> onUpdateAppearance { it.copy(bionicReadingEnabled = enabled) } },
            modifier = Modifier.testTag("reader_bionic_toggle"),
          )
        }
        if (scopedTranslations.isNotEmpty()) {
          Text(appStrings.translatorTitle, style = MaterialTheme.typography.labelLarge)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReadingDisplayMode.entries.forEach { m ->
              FilterChip(
                selected = displayMode == m,
                onClick = { displayMode = m },
                label = { Text(modeLabel(m)) },
                modifier = Modifier.testTag("reader_lang_mode_${m.name.lowercase()}"),
              )
            }
          }
        }
        Spacer(Modifier.height(12.dp))
      }
    }
  }

  if (showAnnotateSheet) {
    var quote by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var style by remember { mutableStateOf("highlight") }
    var color by remember { mutableStateOf("amber") }
    ModalBottomSheet(onDismissRequest = { showAnnotateSheet = false }) {
      Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Add Highlight / Note", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
          value = quote,
          onValueChange = { quote = it },
          label = { Text("Passage / quote") },
          modifier = Modifier.fillMaxWidth().testTag("annotation_quote_input"),
          maxLines = 3,
        )
        OutlinedTextField(
          value = note,
          onValueChange = { note = it },
          label = { Text("Personal note (optional)") },
          modifier = Modifier.fillMaxWidth().testTag("annotation_note_input"),
          maxLines = 3,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("highlight", "underline", "strikethrough").forEach { s ->
            FilterChip(selected = style == s, onClick = { style = s }, label = { Text(s) })
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("amber", "teal", "rose", "sage").forEach { c ->
            FilterChip(selected = color == c, onClick = { color = c }, label = { Text(c) })
          }
        }
        Button(
          onClick = {
            if (quote.isNotBlank()) {
              val chIdx = if (isPageBased) pdfPage else chapterIdx
              val chTitle = if (isPageBased) "Page ${pdfPage + 1}" else (currentChapter?.title ?: "Chapter")
              onAddAnnotation(chIdx, chTitle, quote, note, color, style)
              showAnnotateSheet = false
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("save_annotation_button"),
        ) {
          Text("Save Annotation")
        }
        if (quote.isNotBlank()) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            androidx.compose.material3.OutlinedButton(
              onClick = {
                onDictionaryQueryChange(quote.trim().split(Regex("\\s+")).firstOrNull().orEmpty())
                showAnnotateSheet = false
                showDictionarySheet = true
              },
              modifier = Modifier.weight(1f).testTag("quote_lookup_button"),
            ) { Text("Dictionary") }
            androidx.compose.material3.OutlinedButton(
              onClick = {
                showAnnotateSheet = false
                onTranslateQuote(quote)
              },
              modifier = Modifier.weight(1f).testTag("quote_translate_button"),
            ) { Text("Translate") }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            androidx.compose.material3.OutlinedButton(
              onClick = {
                QuoteCardGenerator.shareQuoteCardImage(
                  context = activityContext,
                  quote = quote,
                  bookTitle = book.title,
                  author = book.author,
                  chapterTitle = currentChapter?.title ?: "Chapter ${chapterIdx + 1}",
                  appearance = appearance,
                ).onSuccess { cardIntent ->
                  activityContext.startActivity(Intent.createChooser(cardIntent, "Share quote card PNG"))
                }
              },
              modifier = Modifier.weight(1f).testTag("quote_card_png_button"),
            ) { Text("Quote Card PNG") }
            androidx.compose.material3.OutlinedButton(
              onClick = {
                showAnnotateSheet = false
                onAskAiQuote(quote)
              },
              modifier = Modifier.weight(1f).testTag("quote_ask_ai_button"),
            ) { Text("Ask AI") }
          }
        }
        Spacer(Modifier.height(10.dp))
      }
    }
  }

  if (showDictionarySheet) {
    ModalBottomSheet(onDismissRequest = { showDictionarySheet = false }) {
      Column(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp).height(460.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(appStrings.readerDictionary, style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
          value = dictionaryQuery,
          onValueChange = onDictionaryQueryChange,
          placeholder = { Text(appStrings.dictSearchHint) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("reader_dict_input"),
        )
        if (dictionaryQuery.isNotBlank()) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            androidx.compose.material3.OutlinedButton(
              onClick = { onLookupWiktionary(dictionaryQuery) },
              enabled = !webLookupBusy,
              modifier = Modifier.weight(1f).testTag("reader_wiktionary_button"),
            ) { Text(if (webLookupBusy) "…" else "Wiktionary") }
            androidx.compose.material3.OutlinedButton(
              onClick = { onLookupWikipedia(dictionaryQuery) },
              enabled = !webLookupBusy,
              modifier = Modifier.weight(1f).testTag("reader_wikipedia_button"),
            ) { Text("Wikipedia") }
          }
        }
        if (webLookupEntries.isNotEmpty() || webLookupError != null) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            androidx.compose.material3.TextButton(
              onClick = onClearWebLookup,
              modifier = Modifier.testTag("reader_clear_web_lookup_button"),
            ) { Text(appStrings.dictClear) }
          }
        }
        webLookupError?.let { err ->
          Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
        if (dictionaryResults.isEmpty() && webLookupEntries.isEmpty()) {
          Text(
            if (dictionaryQuery.isBlank()) "Import Yomitan .zip, TSV, or JSON dictionaries in Vocab tab, or tap Wiktionary / Wikipedia for online definitions."
            else "No offline matches for \"$dictionaryQuery\". Tap Wiktionary or Wikipedia above for live lookup.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(dictionaryResults, key = { it.id }) { entry ->
              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(12.dp).fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.Top,
                ) {
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                      buildString {
                        append(entry.headword)
                        if (entry.phonetic.isNotBlank()) append("  [${entry.phonetic}]")
                      },
                      style = MaterialTheme.typography.titleMedium,
                    )
                    Text(entry.definition, style = MaterialTheme.typography.bodyMedium)
                    Text(entry.sourceName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  }
                  androidx.compose.material3.TextButton(
                    onClick = { onSaveVocab(entry.headword, entry.definition, entry.phonetic) },
                    modifier = Modifier.testTag("reader_dict_save_${entry.id}"),
                  ) {
                    Text("+ Card")
                  }
                }
              }
            }
            items(webLookupEntries, key = { "${it.source}_${it.title}_${it.subtitle}" }) { web ->
              Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(12.dp).fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.Top,
                ) {
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${web.title} (${web.source} • ${web.subtitle})", style = MaterialTheme.typography.titleSmall)
                    Text(web.summary, style = MaterialTheme.typography.bodySmall)
                  }
                  androidx.compose.material3.TextButton(
                    onClick = { onSaveVocab(web.title, web.summary, web.subtitle) },
                  ) {
                    Text("+ Card")
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  if (showToolsSheet) {
    ModalBottomSheet(onDismissRequest = { showToolsSheet = false }) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 8.dp)
          .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(appStrings.readerMoreTools, style = MaterialTheme.typography.titleLarge)
        if (!isPageBased && scopedTranslations.isNotEmpty()) {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ReadingDisplayMode.entries) { m ->
              FilterChip(
                selected = displayMode == m,
                onClick = { displayMode = m; showToolsSheet = false },
                label = { Text(modeLabel(m)) },
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("reader_cycle_translation_mode_button"),
              )
            }
          }
        }
        val toolItems = buildList {
          if (!isPageBased) {
            add(Triple(appStrings.searchInBook, Icons.Outlined.Search, "reader_search_button") to { showToolsSheet = false; showSearchSheet = true })
            add(Triple(appStrings.readerDictionary, Icons.Outlined.MenuBook, "reader_dictionary_button") to { showToolsSheet = false; showDictionarySheet = true })
          } else {
            add(Triple("Offline OCR", Icons.Outlined.DocumentScanner, "reader_ocr_button") to { showToolsSheet = false; showOcrSheet = true })
          }
          add(Triple(appStrings.bookmarksAndNotes, Icons.Outlined.BookmarkAdd, "reader_annotate_button") to { showToolsSheet = false; showAnnotateSheet = true })
          add(Triple(appStrings.notebooksTab, Icons.Outlined.EditNote, "reader_notebook_button") to { showToolsSheet = false; showNotebookSheet = true })
          add(Triple(appStrings.splitReader, Icons.Outlined.ViewColumn, "reader_split_view_button") to { showToolsSheet = false; onOpenParallelReader() })
          if (!isPageBased) {
            add(Triple(appStrings.readAloud, Icons.Outlined.Headphones, "reader_background_audio_button") to {
              showToolsSheet = false
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(activityContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
              ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              } else {
                ReaderMediaService.startBookNarration(activityContext, book.id)
              }
            })
          }
        }
        toolItems.forEach { (meta, action) ->
          val (label, icon, tag) = meta
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
              .fillMaxWidth()
              .clickable(onClick = action)
              .testTag(tag),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Text(label, style = MaterialTheme.typography.titleSmall)
            }
          }
        }
      }
    }
  }

  if (showNotebookSheet) {
    val existingNotebook = remember(notebooks, book.id) { notebooks.firstOrNull { it.bookId == book.id } }
    NotebookEditorSheet(
      initialNotebook = existingNotebook,
      bookId = book.id,
      bookTitle = book.title,
      onAutoSave = onSaveNotebook,
      onDeleteNotebook = { id ->
        onDeleteNotebook(id)
        showNotebookSheet = false
      },
      onDismiss = { showNotebookSheet = false },
    )
  }

  if (showSearchSheet) {
    var query by remember { mutableStateOf("") }
    val hits = remember(query, chapters) {
      if (query.length < 2) emptyList()
      else chapters.mapNotNull { ch ->
        val idx = ch.plainText.indexOf(query, ignoreCase = true)
        if (idx < 0) null
        else Triple(ch.spineIndex, ch.title, ch.plainText.substring((idx - 40).coerceAtLeast(0), (idx + 120).coerceAtMost(ch.plainText.length)))
      }.take(20)
    }
    ModalBottomSheet(onDismissRequest = { showSearchSheet = false }) {
      Column(modifier = Modifier.padding(20.dp).height(380.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(appStrings.searchInBook, style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = { Text(appStrings.dictSearchHint) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("reader_inbook_search_input"),
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          items(hits) { (sIdx, t, snippet) ->
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  chapterIdx = sIdx
                  onChangeChapter(sIdx)
                  showSearchSheet = false
                },
            ) {
              Column(modifier = Modifier.padding(10.dp)) {
                Text("Ch ${sIdx + 1}: $t", style = MaterialTheme.typography.labelLarge)
                Text("…$snippet…", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }
      }
    }
  }

  if (showOcrSheet && isPageBased) {
    var ocrLoading by remember(book.id, pdfPage) { mutableStateOf(true) }
    var ocrText by remember(book.id, pdfPage) { mutableStateOf("") }
    var ocrError by remember(book.id, pdfPage) { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(book.id, pdfPage) {
      ocrLoading = true
      ocrError = null
      val bmp = withContext(Dispatchers.IO) {
        when {
          book.format == "CBZ" -> CbzParser.decodePage(File(book.filePath), pdfPage, maxDimensionPx = 2200)
          isDjvuRaster -> NativeDjvuBridge.renderPage(File(book.filePath), pdfPage, targetWidthPx = 1600)
          else -> PdfPageRenderer.renderPage(book.filePath, pdfPage, targetWidthPx = 1600)
        }
      }
      if (bmp == null) {
        ocrLoading = false
        ocrError = "Could not render page ${pdfPage + 1} for OCR."
        return@LaunchedEffect
      }
      OfflineOcrManager.recognizeBitmap(bmp).fold(
        onSuccess = { extracted ->
          ocrText = extracted
          ocrLoading = false
        },
        onFailure = { err ->
          ocrError = err.message ?: "Offline OCR failed."
          ocrLoading = false
        },
      )
    }

    ModalBottomSheet(onDismissRequest = { showOcrSheet = false }) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 12.dp)
          .height(420.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text("Offline OCR — Page ${pdfPage + 1}", style = MaterialTheme.typography.titleLarge)
        Text(
          "Runs 100% on-device via ML Kit (Latin text). No images leave your phone.",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
          ocrLoading -> {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
              Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.CircularProgressIndicator()
                Text("Scanning page ${pdfPage + 1}…", style = MaterialTheme.typography.bodyMedium)
              }
            }
          }
          ocrError != null -> {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
              Text(ocrError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
          }
          ocrText.isBlank() -> {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
              Text("No readable Latin text detected on this page.", style = MaterialTheme.typography.bodyMedium)
            }
          }
          else -> {
            Text(
              "${OfflineOcrManager.wordCount(ocrText)} words extracted",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
              Text(
                ocrText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
              )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              androidx.compose.material3.OutlinedButton(
                onClick = {
                  val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                  cm?.setPrimaryClip(android.content.ClipData.newPlainText("OCR Page ${pdfPage + 1}", ocrText))
                },
                modifier = Modifier.weight(1f).testTag("ocr_copy_button"),
              ) { Text("Copy") }
              androidx.compose.material3.OutlinedButton(
                onClick = {
                  onAddAnnotation(pdfPage, "Page ${pdfPage + 1}", ocrText.take(400), "OCR extract", "teal", "highlight")
                  showOcrSheet = false
                },
                modifier = Modifier.weight(1f).testTag("ocr_save_note_button"),
              ) { Text("Save Note") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              Button(
                onClick = {
                  showOcrSheet = false
                  onTranslateQuote(ocrText)
                },
                modifier = Modifier.weight(1f).testTag("ocr_translate_button"),
              ) { Text("Translate") }
              androidx.compose.material3.OutlinedButton(
                onClick = {
                  showOcrSheet = false
                  onAskAiQuote(ocrText)
                },
                modifier = Modifier.weight(1f).testTag("ocr_ask_ai_button"),
              ) { Text("Ask AI") }
            }
          }
        }
        Spacer(Modifier.height(8.dp))
      }
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SandboxedHtmlViewport(
  chapter: ChapterEntity,
  translation: ChapterTranslationEntity?,
  displayMode: ReadingDisplayMode,
  appearance: ReaderAppearance,
) {
  val isVertical = appearance.writingMode == "VERTICAL"
  val isRtl = appearance.writingMode == "RTL"
  val htmlDir = if (isRtl) " dir=\"rtl\"" else ""
  val writingCss = when {
    isVertical -> """
      body {
        writing-mode: vertical-rl;
        text-orientation: mixed;
        height: 82vh;
        max-width: none;
        overflow-x: auto;
        overflow-y: hidden;
      }
    """.trimIndent()
    isRtl -> "body { direction: rtl; }"
    else -> ""
  }
  val paginatedCss = if (appearance.paginatedMode && !isVertical) {
    """
    body {
      height: 82vh;
      column-width: 90vw;
      column-gap: 32px;
      overflow-x: auto;
      overflow-y: hidden;
    }
    """.trimIndent()
  } else ""
  val effectiveTitle = when {
    displayMode == ReadingDisplayMode.TRANSLATED && translation != null -> translation.translatedTitle
    else -> chapter.title
  }
  val effectiveBodyHtml = when {
    displayMode == ReadingDisplayMode.TRANSLATED && translation != null ->
      BookTranslationChunker.toSafeHtml(translation.translatedText)
    displayMode == ReadingDisplayMode.BILINGUAL && translation != null ->
      BookTranslationChunker.toBilingualHtml(chapter.plainText, translation.translatedText, translation.targetLang)
    else -> chapter.sanitizedHtml
  }.let { rawBody ->
    if (appearance.bionicReadingEnabled) BionicTextTransformer.applyToHtml(rawBody) else rawBody
  }
  val htmlDoc = remember(chapter.id, translation?.id, displayMode, appearance) {
    """
    <!doctype html>
    <html$htmlDir>
    <head>
      <meta name="viewport" content="width=device-width, initial-scale=1.0" />
      <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline';" />
      <style>
        body {
          background-color: ${appearance.effectiveBgHex};
          color: ${appearance.effectiveFgHex};
          font-family: ${appearance.fontFamilyCss};
          font-size: ${appearance.fontSizeSp}px;
          line-height: ${appearance.lineHeight};
          padding: 20px ${appearance.horizontalPaddingPx}px 64px ${appearance.horizontalPaddingPx}px;
          margin: 0;
          max-width: ${if (appearance.paginatedMode || isVertical) "none" else "720px"};
          margin-left: auto;
          margin-right: auto;
          word-wrap: break-word;
          overflow-wrap: break-word;
        }
        $paginatedCss
        $writingCss
        h1, h2, h3 { line-height: 1.3; margin-top: 1.4em; margin-bottom: 0.6em; color: ${appearance.effectiveAccentHex}; }
        p { margin-top: 0; margin-bottom: 1.05em; text-align: start; }
        ruby { ruby-align: center; }
        rt { font-size: 0.56em; opacity: 0.8; line-height: 1; }
        blockquote { border-inline-start: 3px solid ${appearance.effectiveAccentHex}; padding-inline-start: 14px; margin-inline-start: 0; opacity: 0.9; font-style: italic; }
      </style>
    </head>
    <body>
      <h2>${com.example.data.security.ArchiveSanitizer.escapeHtml(effectiveTitle)}</h2>
      $effectiveBodyHtml
    </body>
    </html>
    """.trimIndent()
  }

  AndroidView(
    factory = { ctx ->
      WebView(ctx).apply {
        // Hardened sandbox: JS, file access, content access, and external navigation disabled.
        settings.javaScriptEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.setSupportZoom(true)
        settings.builtInZoomControls = false
        webViewClient = object : WebViewClient() {
          override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val target = request?.url?.toString().orEmpty()
            return !target.startsWith("about:blank#")
          }
        }
      }
    },
    update = { webView ->
      if (webView.tag != htmlDoc) {
        webView.tag = htmlDoc
        webView.loadDataWithBaseURL(null, htmlDoc, "text/html", "UTF-8", null)
      }
    },
    modifier = Modifier.fillMaxSize(),
  )
}

@Composable
private fun ReadingRulerOverlay(fgColor: Color) {
  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val maxPx = with(density) { (maxHeight - 72.dp).toPx().coerceAtLeast(100f) }
    var offsetYPx by remember { mutableFloatStateOf(maxPx * 0.38f) }

    Box(
      modifier = Modifier
        .offset { IntOffset(0, offsetYPx.roundToInt()) }
        .fillMaxWidth()
        .height(54.dp)
        .background(fgColor.copy(alpha = 0.08f))
        .pointerInput(maxPx) {
          detectVerticalDragGestures { change, dragAmount ->
            change.consume()
            offsetYPx = (offsetYPx + dragAmount).coerceIn(0f, maxPx)
          }
        }
        .testTag("reading_ruler_overlay"),
    ) {
      HorizontalDivider(color = fgColor.copy(alpha = 0.32f), thickness = 1.dp, modifier = Modifier.align(Alignment.TopCenter))
      HorizontalDivider(color = fgColor.copy(alpha = 0.32f), thickness = 1.dp, modifier = Modifier.align(Alignment.BottomCenter))
    }
  }
}

@Composable
private fun PdfViewport(filePath: String, pageIndex: Int) {
  var bitmap by remember(filePath, pageIndex) { mutableStateOf<Bitmap?>(null) }
  LaunchedEffect(filePath, pageIndex) {
    bitmap = PdfPageRenderer.renderPage(filePath, pageIndex)
  }
  Box(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(12.dp),
    contentAlignment = Alignment.TopCenter,
  ) {
    val bmp = bitmap
    if (bmp != null) {
      Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = "PDF page ${pageIndex + 1}",
        contentScale = ContentScale.FillWidth,
        modifier = Modifier.fillMaxWidth(),
      )
    } else {
      Spacer(Modifier.height(48.dp))
      Text("Rendering PDF page ${pageIndex + 1}…", style = MaterialTheme.typography.bodyMedium)
    }
  }
}

@Composable
private fun CbzViewport(filePath: String, pageIndex: Int) {
  var bitmap by remember(filePath, pageIndex) { mutableStateOf<Bitmap?>(null) }
  var failed by remember(filePath, pageIndex) { mutableStateOf(false) }
  LaunchedEffect(filePath, pageIndex) {
    failed = false
    bitmap = withContext(Dispatchers.IO) {
      CbzParser.decodePage(File(filePath), pageIndex)
    }
    if (bitmap == null) failed = true
  }
  Box(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(8.dp),
    contentAlignment = Alignment.TopCenter,
  ) {
    val bmp = bitmap
    when {
      bmp != null -> Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = "Comic page ${pageIndex + 1}",
        contentScale = ContentScale.FillWidth,
        modifier = Modifier.fillMaxWidth(),
      )
      failed -> Text("Could not decode comic page ${pageIndex + 1}.", style = MaterialTheme.typography.bodyMedium)
      else -> Text("Loading comic page ${pageIndex + 1}…", style = MaterialTheme.typography.bodyMedium)
    }
  }
}

@Composable
private fun DjvuViewport(filePath: String, pageIndex: Int) {
  var bitmap by remember(filePath, pageIndex) { mutableStateOf<Bitmap?>(null) }
  var failed by remember(filePath, pageIndex) { mutableStateOf(false) }
  LaunchedEffect(filePath, pageIndex) {
    failed = false
    bitmap = NativeDjvuBridge.renderPage(File(filePath), pageIndex)
    if (bitmap == null) failed = true
  }
  Box(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(12.dp),
    contentAlignment = Alignment.TopCenter,
  ) {
    val bmp = bitmap
    when {
      bmp != null -> Image(
        bitmap = bmp.asImageBitmap(),
        contentDescription = "DjVu page ${pageIndex + 1}",
        contentScale = ContentScale.FillWidth,
        modifier = Modifier.fillMaxWidth(),
      )
      failed -> Text("Could not render DjVu page ${pageIndex + 1}.", style = MaterialTheme.typography.bodyMedium)
      else -> Text("Rendering DjVu page ${pageIndex + 1}…", style = MaterialTheme.typography.bodyMedium)
    }
  }
}
