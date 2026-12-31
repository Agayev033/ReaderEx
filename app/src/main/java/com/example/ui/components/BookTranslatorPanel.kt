package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.AiProviderEntity
import com.example.data.db.BookEntity
import com.example.data.db.ChapterTranslationEntity
import com.example.ui.state.LocalAppStrings

data class BookTranslationJobState(
  val isRunning: Boolean = false,
  val bookId: String? = null,
  val targetLang: String = "",
  val completedChapters: Int = 0,
  val totalChapters: Int = 0,
  val currentChapterTitle: String = "",
  val currentChunk: Int = 0,
  val totalChunks: Int = 0,
  val error: String? = null,
)

@Composable
fun BookTranslatorPanel(
  books: List<BookEntity>,
  selectedBookId: String?,
  selectedProvider: AiProviderEntity?,
  srcLang: String,
  tgtLang: String,
  translatedChapters: List<ChapterTranslationEntity>,
  jobState: BookTranslationJobState,
  onSelectBook: (String) -> Unit,
  onStartTranslateBook: (BookEntity, AiProviderEntity, String) -> Unit,
  onCancelTranslateBook: () -> Unit,
  onReadTranslated: (BookEntity) -> Unit,
  onExportEpub: (BookEntity) -> Unit,
  onExportMarkdown: (BookEntity) -> Unit,
  onExportText: (BookEntity) -> Unit,
  onClearTranslations: (BookEntity) -> Unit,
) {
  val appStrings = LocalAppStrings.current
  var glossaryText by remember { mutableStateOf("") }
  val textBooks = books.filter { it.format != "PDF" && it.format != "CBZ" }
  val activeBook = textBooks.firstOrNull { it.id == selectedBookId } ?: textBooks.firstOrNull()
  val isThisJobRunning = jobState.isRunning && jobState.bookId == activeBook?.id

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(
      "Translate an entire EPUB, FB2, TXT, MD, or HTML book chapter by chapter. Each chapter is saved locally so you can pause, resume, read bilingual/translated, or export.",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (textBooks.isEmpty()) {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          "Import an EPUB, TXT, MD, or HTML book in Library first. (PDF full-book translation requires text extraction / OCR.)",
          modifier = Modifier.padding(16.dp),
          style = MaterialTheme.typography.bodyMedium,
        )
      }
      return
    }

    Text(appStrings.readerSelectBook, style = MaterialTheme.typography.labelLarge)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      items(textBooks, key = { it.id }) { b ->
        FilterChip(
          selected = b.id == activeBook?.id,
          onClick = { onSelectBook(b.id) },
          label = { Text(b.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier.testTag("book_translate_pick_${b.id}"),
        )
      }
    }

    activeBook?.let { book ->
      val doneCount = translatedChapters.size
      val totalCount = book.totalChapters.coerceAtLeast(1)
      val progress = (doneCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
      val isComplete = doneCount >= totalCount

      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
              Text(
                "${srcLang.uppercase()} → ${tgtLang.uppercase()} • $doneCount / $totalCount chapters translated",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (isComplete) {
              Icon(Icons.Outlined.CheckCircle, contentDescription = "Translation complete", tint = MaterialTheme.colorScheme.primary)
            }
          }

          LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth(),
          )

          if (isThisJobRunning) {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  "Translating chapter ${jobState.completedChapters + 1} / ${jobState.totalChapters}: ${jobState.currentChapterTitle}",
                  style = MaterialTheme.typography.labelLarge,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (jobState.totalChunks > 0) {
                  Text(
                    "Chunk ${jobState.currentChunk} of ${jobState.totalChunks}",
                    style = MaterialTheme.typography.labelSmall,
                  )
                }
              }
            }
          }

          jobState.error?.takeIf { jobState.bookId == book.id }?.let { err ->
            Surface(
              color = MaterialTheme.colorScheme.errorContainer,
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                err,
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(10.dp),
              )
            }
          }

          if (selectedProvider?.kind == "AI_CHAT") {
            OutlinedTextField(
              value = glossaryText,
              onValueChange = { glossaryText = it },
              label = { Text("Terminology glossary (optional, AI providers)") },
              placeholder = { Text("Marcus Aurelius = Mark Avreli\nStoicism = Stoisizm") },
              minLines = 2,
              maxLines = 4,
              modifier = Modifier.fillMaxWidth().testTag("book_translation_glossary_input"),
            )
          }

          if (isThisJobRunning) {
            OutlinedButton(
              onClick = onCancelTranslateBook,
              modifier = Modifier.fillMaxWidth().testTag("cancel_book_translation_button"),
            ) {
              Icon(Icons.Outlined.StopCircle, contentDescription = null)
              Spacer(Modifier.width(8.dp))
              Text("Pause / Stop (keeps saved chapters)")
            }
          } else {
            Button(
              enabled = selectedProvider != null && !isComplete && !jobState.isRunning,
              onClick = { selectedProvider?.let { onStartTranslateBook(book, it, glossaryText) } },
              modifier = Modifier.fillMaxWidth().testTag("start_book_translation_button"),
            ) {
              Icon(Icons.Outlined.Translate, contentDescription = null)
              Spacer(Modifier.width(8.dp))
              Text(
                when {
                  isComplete -> "All Chapters Translated"
                  doneCount > 0 -> "Resume Remaining (${totalCount - doneCount} ch)"
                  else -> "Translate Entire Book"
                }
              )
            }
          }

          if (doneCount > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              OutlinedButton(
                onClick = { onReadTranslated(book) },
                modifier = Modifier.weight(1.2f).testTag("read_translated_book_button"),
              ) {
                Icon(Icons.Outlined.AutoStories, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Read")
              }
              Button(
                onClick = { onExportEpub(book) },
                modifier = Modifier.weight(1f).testTag("export_translated_epub_button"),
              ) { Text(".EPUB") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              OutlinedButton(
                onClick = { onExportMarkdown(book) },
                modifier = Modifier.weight(1f).testTag("export_translated_md_button"),
              ) { Text("Export .MD") }
              OutlinedButton(
                onClick = { onExportText(book) },
                modifier = Modifier.weight(1f).testTag("export_translated_txt_button"),
              ) { Text("Export .TXT") }
            }
            TextButton(
              enabled = !isThisJobRunning,
              onClick = { onClearTranslations(book) },
              modifier = Modifier.testTag("clear_book_translations_button"),
            ) {
              Text("Clear ${tgtLang.uppercase()} translation")
            }
          }
        }
      }

      if (translatedChapters.isNotEmpty()) {
        Spacer(Modifier.height(4.dp))
        Text("Saved Chapters (${translatedChapters.size})", style = MaterialTheme.typography.titleMedium)
        translatedChapters.take(12).forEach { ch ->
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text("Ch ${ch.spineIndex + 1} • ${ch.translatedTitle}", style = MaterialTheme.typography.labelLarge)
              Text(
                ch.translatedText.take(180),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}
