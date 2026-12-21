package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.db.AiProviderEntity
import com.example.data.db.BookEntity
import com.example.data.db.ChapterTranslationEntity
import com.example.data.db.TranslationCacheEntity
import com.example.ui.components.BookTranslationJobState
import com.example.ui.components.BookTranslatorPanel
import com.example.ui.components.StatusPill
import com.example.ui.state.TranslationUiResult

private val priorityLanguages = listOf(
  "az" to "Azerbaijani",
  "tr" to "Turkish",
  "en" to "English",
  "ru" to "Russian",
  "de" to "German",
  "zh" to "Chinese",
  "ja" to "Japanese",
  "es" to "Spanish",
  "fr" to "French",
)

@Composable
fun TranslatorScreen(
  books: List<BookEntity>,
  selectedBookId: String?,
  chapterTranslations: List<ChapterTranslationEntity>,
  bookJobState: BookTranslationJobState,
  providers: List<AiProviderEntity>,
  result: TranslationUiResult,
  history: List<TranslationCacheEntity>,
  prefillText: String = "",
  onPrefillConsumed: () -> Unit = {},
  onTargetLangChanged: (String) -> Unit = {},
  onSelectBook: (String) -> Unit = {},
  onTranslate: (text: String, src: String, tgt: String, provider: AiProviderEntity) -> Unit,
  onStartTranslateBook: (book: BookEntity, src: String, tgt: String, provider: AiProviderEntity, glossary: String) -> Unit = { _, _, _, _, _ -> },
  onCancelTranslateBook: () -> Unit = {},
  onReadTranslatedBook: (BookEntity, String) -> Unit = { _, _ -> },
  onExportTranslatedEpub: (BookEntity, String) -> Unit = { _, _ -> },
  onExportTranslatedBook: (BookEntity, String, String) -> Unit = { _, _, _ -> },
  onClearBookTranslations: (BookEntity, String) -> Unit = { _, _ -> },
  onSaveVocab: (word: String, translation: String, src: String, tgt: String) -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var activeTab by remember { mutableIntStateOf(0) }
  var sourceText by remember { mutableStateOf("") }
  androidx.compose.runtime.LaunchedEffect(prefillText) {
    if (prefillText.isNotBlank()) {
      sourceText = prefillText
      activeTab = 0
      onPrefillConsumed()
    }
  }
  var srcLang by remember { mutableStateOf("en") }
  var tgtLang by remember { mutableStateOf("az") }
  androidx.compose.runtime.LaunchedEffect(tgtLang) {
    onTargetLangChanged(tgtLang)
  }
  val available = remember(providers) {
    providers.filter { it.kind == "TRANSLATION" || it.kind == "AI_CHAT" }
  }
  var selectedProviderId by remember(available) {
    mutableStateOf(available.firstOrNull { it.isEnabled }?.id ?: available.firstOrNull()?.id.orEmpty())
  }
  val selectedProvider = available.firstOrNull { it.id == selectedProviderId }

  Column(
    modifier = modifier
      .fillMaxSize()
      .widthIn(max = 760.dp),
  ) {
    LazyColumn(
      contentPadding = PaddingValues(20.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        Text("Translator", style = MaterialTheme.typography.displayLarge)
        Text(
          "Cached locally. Cloud providers ask explicit consent before sending text.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      item {
        PrimaryTabRow(selectedTabIndex = activeTab) {
          Tab(
            selected = activeTab == 0,
            onClick = { activeTab = 0 },
            text = { Text("Quick Text") },
            modifier = Modifier.testTag("translator_tab_quick"),
          )
          Tab(
            selected = activeTab == 1,
            onClick = { activeTab = 1 },
            text = { Text("Full Book") },
            modifier = Modifier.testTag("translator_tab_full_book"),
          )
        }
      }

      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("From: ${priorityLanguages.first { it.first == srcLang }.second}", style = MaterialTheme.typography.labelLarge)
          IconButton(
            onClick = {
              val tmp = srcLang
              srcLang = tgtLang
              tgtLang = tmp
            },
            modifier = Modifier.testTag("swap_languages_button"),
          ) {
            Icon(Icons.Outlined.SwapHoriz, contentDescription = "Swap languages")
          }
          Text("To: ${priorityLanguages.first { it.first == tgtLang }.second}", style = MaterialTheme.typography.labelLarge)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(priorityLanguages) { (code, name) ->
            FilterChip(
              selected = tgtLang == code,
              onClick = { tgtLang = code },
              label = { Text(name) },
              modifier = Modifier.testTag("target_lang_$code"),
            )
          }
        }
      }

      item {
        Text("Provider", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(available) { p ->
            FilterChip(
              selected = p.id == selectedProviderId,
              onClick = { selectedProviderId = p.id },
              label = { Text(p.displayName) },
            )
          }
        }
      }

      if (activeTab == 1) {
        item {
          BookTranslatorPanel(
            books = books,
            selectedBookId = selectedBookId,
            selectedProvider = selectedProvider,
            srcLang = srcLang,
            tgtLang = tgtLang,
            translatedChapters = chapterTranslations,
            jobState = bookJobState,
            onSelectBook = onSelectBook,
            onStartTranslateBook = { book, prov, glossary -> onStartTranslateBook(book, srcLang, tgtLang, prov, glossary) },
            onCancelTranslateBook = onCancelTranslateBook,
            onReadTranslated = { book -> onReadTranslatedBook(book, tgtLang) },
            onExportEpub = { book -> onExportTranslatedEpub(book, tgtLang) },
            onExportMarkdown = { book -> onExportTranslatedBook(book, tgtLang, "MD") },
            onExportText = { book -> onExportTranslatedBook(book, tgtLang, "TXT") },
            onClearTranslations = { book -> onClearBookTranslations(book, tgtLang) },
          )
        }
      } else {
        item {
          OutlinedTextField(
            value = sourceText,
            onValueChange = { sourceText = it },
            label = { Text("Word, sentence, or paragraph") },
            minLines = 4,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().testTag("translator_input"),
          )
          Spacer(Modifier.height(10.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
              enabled = sourceText.isNotBlank() && selectedProvider != null && !result.isLoading,
              onClick = { selectedProvider?.let { onTranslate(sourceText, srcLang, tgtLang, it) } },
              modifier = Modifier.weight(1f).testTag("translate_submit_button"),
            ) {
              Icon(Icons.Outlined.Translate, contentDescription = null)
              Spacer(Modifier.width(8.dp))
              Text("Translate")
            }
            OutlinedButton(onClick = onOpenSettings, modifier = Modifier.testTag("translator_configure_button")) {
              Text("API Keys")
            }
          }
        }

        if (result.isLoading) {
          item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        if (result.error != null) {
          item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
              Text(result.error, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(14.dp))
            }
          }
        }

        if (result.translatedText.isNotBlank()) {
          item {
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
                  StatusPill(
                    text = result.providerLabel,
                    isLocal = result.fromCache || (selectedProvider?.isLocal == true),
                  )
                  IconButton(
                    onClick = { onSaveVocab(result.sourceText, result.translatedText, srcLang, tgtLang) },
                    modifier = Modifier.testTag("save_translation_vocab_button"),
                  ) {
                    Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Save to vocabulary")
                  }
                }
                Text(result.sourceText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(result.translatedText, style = MaterialTheme.typography.titleLarge)
              }
            }
          }
        }

        if (history.isNotEmpty()) {
          item {
            Text("Recent Cache & History", style = MaterialTheme.typography.titleMedium)
          }
          items(history.take(15), key = { it.id }) { h ->
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${h.sourceLang.uppercase()} → ${h.targetLang.uppercase()} • ${h.providerId}", style = MaterialTheme.typography.labelSmall)
                Text(h.sourceText, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                Text(h.translatedText, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
              }
            }
          }
        }
      }
    }
  }
}
