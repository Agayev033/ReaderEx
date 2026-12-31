package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.db.BookEntity
import com.example.data.db.ChapterEntity
import com.example.data.reader.CbzParser
import com.example.data.reader.PdfPageRenderer
import com.example.data.security.ArchiveSanitizer
import com.example.ui.state.LocalAppStrings
import com.example.ui.state.ReaderAppearance
import java.io.File

private data class ParallelPaneState(
  val bookId: String?,
  val chapterIndex: Int = 0,
  val pageIndex: Int = 0,
)

@Composable
fun ParallelReaderScreen(
  books: List<BookEntity>,
  appearance: ReaderAppearance,
  initialBookId: String? = null,
  loadChapters: suspend (String) -> List<ChapterEntity>,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)
  val appStrings = LocalAppStrings.current

  var paneCount by remember { mutableIntStateOf(2) }
  var linkPanes by remember { mutableStateOf(true) }

  val panes = remember(books.size, initialBookId) {
    val defaultIds = List(4) { idx ->
      when {
        idx == 0 && initialBookId != null -> initialBookId
        idx < books.size -> books[idx].id
        else -> books.firstOrNull()?.id
      }
    }
    mutableStateListOf(
      ParallelPaneState(defaultIds[0], books.firstOrNull { it.id == defaultIds[0] }?.currentChapter ?: 0),
      ParallelPaneState(defaultIds.getOrNull(1), books.firstOrNull { it.id == defaultIds.getOrNull(1) }?.currentChapter ?: 0),
      ParallelPaneState(defaultIds.getOrNull(2), books.firstOrNull { it.id == defaultIds.getOrNull(2) }?.currentChapter ?: 0),
      ParallelPaneState(defaultIds.getOrNull(3), books.firstOrNull { it.id == defaultIds.getOrNull(3) }?.currentChapter ?: 0),
    )
  }

  val bg = remember(appearance) {
    runCatching { Color(android.graphics.Color.parseColor(appearance.effectiveBgHex)) }
      .getOrDefault(appearance.themeMode.bgColor)
  }
  val fg = remember(appearance) {
    runCatching { Color(android.graphics.Color.parseColor(appearance.effectiveFgHex)) }
      .getOrDefault(appearance.themeMode.fgColor)
  }

  fun stepPane(paneIdx: Int, delta: Int) {
    if (paneIdx == 0 && linkPanes) {
      for (i in 0 until paneCount) {
        val b = books.firstOrNull { it.id == panes[i].bookId } ?: continue
        val isPaged = b.format == "PDF" || b.format == "CBZ"
        panes[i] = if (isPaged) {
          panes[i].copy(pageIndex = (panes[i].pageIndex + delta).coerceIn(0, (b.totalPages - 1).coerceAtLeast(0)))
        } else {
          panes[i].copy(chapterIndex = (panes[i].chapterIndex + delta).coerceIn(0, (b.totalChapters - 1).coerceAtLeast(0)))
        }
      }
    } else {
      val b = books.firstOrNull { it.id == panes[paneIdx].bookId } ?: return
      val isPaged = b.format == "PDF" || b.format == "CBZ"
      panes[paneIdx] = if (isPaged) {
        panes[paneIdx].copy(pageIndex = (panes[paneIdx].pageIndex + delta).coerceIn(0, (b.totalPages - 1).coerceAtLeast(0)))
      } else {
        panes[paneIdx].copy(chapterIndex = (panes[paneIdx].chapterIndex + delta).coerceIn(0, (b.totalChapters - 1).coerceAtLeast(0)))
      }
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(bg)
      .windowInsetsPadding(WindowInsets.statusBars)
      .windowInsetsPadding(WindowInsets.navigationBars),
  ) {
    Surface(color = bg, tonalElevation = 2.dp) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("parallel_back_button")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close Parallel Reader", tint = fg)
        }
        Text(
          appStrings.readerParallelTitle,
          style = MaterialTheme.typography.titleMedium,
          color = fg,
          modifier = Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        listOf(2, 3, 4).forEach { count ->
          FilterChip(
            selected = paneCount == count,
            onClick = { paneCount = count },
            label = { Text("${count}P") },
            modifier = Modifier.testTag("parallel_count_$count"),
          )
        }
        IconButton(onClick = { linkPanes = !linkPanes }, modifier = Modifier.testTag("parallel_link_toggle")) {
          Icon(
            if (linkPanes) Icons.Outlined.Link else Icons.Outlined.LinkOff,
            contentDescription = if (linkPanes) "Linked chapters active" else "Independent chapters",
            tint = if (linkPanes) MaterialTheme.colorScheme.primary else fg,
          )
        }
      }
    }

    if (books.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(appStrings.readerParallelEmpty, color = fg)
      }
    } else {
      BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth().padding(6.dp)) {
        val isWide = maxWidth >= 600.dp
        when {
          paneCount == 2 && isWide -> {
            Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              for (i in 0..1) {
                ParallelBookPane(
                  paneIndex = i,
                  paneState = panes[i],
                  books = books,
                  appearance = appearance,
                  fg = fg,
                  bg = bg,
                  loadChapters = loadChapters,
                  onSelectBook = { b -> panes[i] = ParallelPaneState(b.id, b.currentChapter, b.currentPage) },
                  onStep = { delta -> stepPane(i, delta) },
                  modifier = Modifier.weight(1f).fillMaxHeight(),
                )
              }
            }
          }
          paneCount == 2 -> {
            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              for (i in 0..1) {
                ParallelBookPane(
                  paneIndex = i,
                  paneState = panes[i],
                  books = books,
                  appearance = appearance,
                  fg = fg,
                  bg = bg,
                  loadChapters = loadChapters,
                  onSelectBook = { b -> panes[i] = ParallelPaneState(b.id, b.currentChapter, b.currentPage) },
                  onStep = { delta -> stepPane(i, delta) },
                  modifier = Modifier.weight(1f).fillMaxWidth(),
                )
              }
            }
          }
          else -> {
            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0..1) {
                  ParallelBookPane(
                    paneIndex = i,
                    paneState = panes[i],
                    books = books,
                    appearance = appearance,
                    fg = fg,
                    bg = bg,
                    loadChapters = loadChapters,
                    onSelectBook = { b -> panes[i] = ParallelPaneState(b.id, b.currentChapter, b.currentPage) },
                    onStep = { delta -> stepPane(i, delta) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                  )
                }
              }
              Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 2 until paneCount) {
                  ParallelBookPane(
                    paneIndex = i,
                    paneState = panes[i],
                    books = books,
                    appearance = appearance,
                    fg = fg,
                    bg = bg,
                    loadChapters = loadChapters,
                    onSelectBook = { b -> panes[i] = ParallelPaneState(b.id, b.currentChapter, b.currentPage) },
                    onStep = { delta -> stepPane(i, delta) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ParallelBookPane(
  paneIndex: Int,
  paneState: ParallelPaneState,
  books: List<BookEntity>,
  appearance: ReaderAppearance,
  fg: Color,
  bg: Color,
  loadChapters: suspend (String) -> List<ChapterEntity>,
  onSelectBook: (BookEntity) -> Unit,
  onStep: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val book = books.firstOrNull { it.id == paneState.bookId } ?: books.firstOrNull()
  var chapters by remember(book?.id) { mutableStateOf<List<ChapterEntity>>(emptyList()) }
  var menuOpen by remember { mutableStateOf(false) }

  LaunchedEffect(book?.id) {
    chapters = if (book != null) loadChapters(book.id) else emptyList()
  }

  val appStrings = LocalAppStrings.current
  Surface(
    color = bg,
    shape = RoundedCornerShape(16.dp),
    modifier = modifier
      .border(1.dp, fg.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
      .testTag("parallel_pane_$paneIndex"),
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(fg.copy(alpha = 0.06f))
          .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(modifier = Modifier.weight(1f)) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { menuOpen = true }
              .padding(vertical = 6.dp, horizontal = 4.dp),
          ) {
            Text(
              book?.title ?: appStrings.readerSelectBook,
              style = MaterialTheme.typography.labelLarge,
              color = fg,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (book != null) {
              val posLabel = if (book.format == "PDF" || book.format == "CBZ") {
                "Page ${paneState.pageIndex + 1}/${book.totalPages}"
              } else {
                "Ch ${paneState.chapterIndex + 1}/${chapters.size.coerceAtLeast(1)}"
              }
              Text(posLabel, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f))
            }
          }
          DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            books.forEach { candidate ->
              DropdownMenuItem(
                text = { Text("${candidate.title} (${candidate.format})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                onClick = { onSelectBook(candidate); menuOpen = false },
              )
            }
          }
        }
        IconButton(onClick = { onStep(-1) }, modifier = Modifier.testTag("parallel_prev_$paneIndex")) {
          Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = appStrings.readerPrev, tint = fg)
        }
        IconButton(onClick = { onStep(1) }, modifier = Modifier.testTag("parallel_next_$paneIndex")) {
          Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = appStrings.readerNext, tint = fg)
        }
      }

      if (book != null) {
        when (book.format) {
          "PDF", "CBZ" -> {
            var bmp by remember(book.id, paneState.pageIndex) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(book.id, paneState.pageIndex) {
              bmp = if (book.format == "CBZ") {
                CbzParser.decodePage(File(book.filePath), paneState.pageIndex)
              } else {
                PdfPageRenderer.renderPage(book.filePath, paneState.pageIndex)
              }
            }
            Box(
              modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(6.dp),
              contentAlignment = Alignment.TopCenter,
            ) {
              bmp?.let {
                Image(bitmap = it.asImageBitmap(), contentDescription = book.title, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
              } ?: Text("Loading page…", color = fg.copy(alpha = 0.7f))
            }
          }
          else -> {
            val ch = chapters.getOrNull(paneState.chapterIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0)))
            if (ch != null) {
              val htmlDoc = remember(ch.id, appearance) {
                """
                <!doctype html><html><head>
                <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline';" />
                <style>
                  body { background: ${appearance.effectiveBgHex}; color: ${appearance.effectiveFgHex}; font-family: ${appearance.fontFamilyCss}; font-size: ${(appearance.fontSizeSp - 2).coerceAtLeast(12)}px; line-height: ${appearance.lineHeight}; padding: 12px; margin: 0; overflow-wrap: break-word; }
                  h3 { color: ${appearance.effectiveAccentHex}; margin-top: 0.4em; }
                </style></head>
                <body><h3>${ArchiveSanitizer.escapeHtml(ch.title)}</h3>${ch.sanitizedHtml}</body></html>
                """.trimIndent()
              }
              AndroidView(
                factory = { ctx ->
                  WebView(ctx).apply {
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                      override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        return !(request?.url?.toString().orEmpty().startsWith("about:blank#"))
                      }
                    }
                  }
                },
                update = { wv ->
                  if (wv.tag != htmlDoc) {
                    wv.tag = htmlDoc
                    wv.loadDataWithBaseURL(null, htmlDoc, "text/html", "UTF-8", null)
                  }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
              )
            } else {
              Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Loading chapter…", color = fg.copy(alpha = 0.7f))
              }
            }
          }
        }
      }
    }
  }
}
