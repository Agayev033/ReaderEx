package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.ui.components.ComfortSectionCard
import com.example.ui.components.SanctuaryHeader
import com.example.ui.components.StatusPill
import com.example.ui.state.AppLanguageCatalog
import com.example.ui.state.LocalAppStrings
import com.example.ui.state.TranslationUiResult

private val supportedLanguages: List<Pair<String, String>> =
  AppLanguageCatalog.languages.map { it.code to it.nativeName }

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
  val appStrings = LocalAppStrings.current
  var activeTab by remember { mutableIntStateOf(0) }
  var sourceText by remember { mutableStateOf("") }
  LaunchedEffect(prefillText) {
    if (prefillText.isNotBlank()) {
      sourceText = prefillText
      activeTab = 0
      onPrefillConsumed()
    }
  }
  var srcLang by remember { mutableStateOf("en") }
  var tgtLang by remember { mutableStateOf("az") }
  LaunchedEffect(tgtLang) {
    onTargetLangChanged(tgtLang)
  }
  val available = remember(providers) {
    providers.filter { it.kind == "TRANSLATION" || it.kind == "AI_CHAT" }
  }
  var selectedProviderId by remember { mutableStateOf("") }
  LaunchedEffect(available) {
    if (available.none { it.id == selectedProviderId }) {
      selectedProviderId = available.firstOrNull { it.isEnabled }?.id ?: available.firstOrNull()?.id.orEmpty()
    }
  }
  val selectedProvider = available.firstOrNull { it.id == selectedProviderId }

  Column(
    modifier = modifier
      .fillMaxSize()
      .widthIn(max = 820.dp),
  ) {
    LazyColumn(
      contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 32.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        SanctuaryHeader(
          title = appStrings.translatorTitle,
          subtitle = appStrings.translatorSubtitle,
          trailingContent = {
            StatusPill(
              text = if (selectedProvider?.isLocal == true) appStrings.privacyLocalOnly else "Cloud",
              isLocal = selectedProvider?.isLocal != false,
            )
          },
        )
      }

      item {
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = RoundedCornerShape(18.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        ) {
          PrimaryTabRow(
            selectedTabIndex = activeTab,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
          ) {
            Tab(
              selected = activeTab == 0,
              onClick = { activeTab = 0 },
              text = { Text(appStrings.translatorTabQuick) },
              modifier = Modifier.testTag("translator_tab_quick"),
            )
            Tab(
              selected = activeTab == 1,
              onClick = { activeTab = 1 },
              text = { Text(appStrings.translatorTabFullBook) },
              modifier = Modifier.testTag("translator_tab_full_book"),
            )
          }
        }
      }

      item {
        ComfortSectionCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(appStrings.translatorFrom, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text(
                AppLanguageCatalog.findByCode(srcLang)?.nativeName ?: srcLang.uppercase(),
                style = MaterialTheme.typography.titleMedium,
              )
            }
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(999.dp),
            ) {
              IconButton(
                onClick = {
                  val tmp = srcLang
                  srcLang = tgtLang
                  tgtLang = tmp
                },
                modifier = Modifier.testTag("swap_languages_button"),
              ) {
                Icon(
                  Icons.Outlined.SwapHoriz,
                  contentDescription = "${appStrings.translatorFrom} ↔ ${appStrings.translatorTo}",
                  tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
              }
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
              Text(appStrings.translatorTo, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text(
                AppLanguageCatalog.findByCode(tgtLang)?.nativeName ?: tgtLang.uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }

          Text(
            "${appStrings.translatorTo} (${supportedLanguages.size})",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(supportedLanguages, key = { "tgt_${it.first}" }) { (code, name) ->
              FilterChip(
                selected = tgtLang == code,
                onClick = { tgtLang = code },
                label = { Text(name) },
                modifier = Modifier.testTag("target_lang_$code"),
              )
            }
          }

          Text(
            appStrings.translatorFrom,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(supportedLanguages, key = { "src_${it.first}" }) { (code, name) ->
              FilterChip(
                selected = srcLang == code,
                onClick = { srcLang = code },
                label = { Text(name) },
                modifier = Modifier.testTag("source_lang_$code"),
              )
            }
          }

          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(available, key = { it.id }) { p ->
              FilterChip(
                selected = p.id == selectedProviderId,
                onClick = { selectedProviderId = p.id },
                label = { Text(p.displayName) },
              )
            }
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
          ComfortSectionCard {
            OutlinedTextField(
              value = sourceText,
              onValueChange = { sourceText = it },
              label = { Text(appStrings.translatorEnterText) },
              minLines = 4,
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().testTag("translator_input"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
              Button(
                enabled = sourceText.isNotBlank() && selectedProvider != null && !result.isLoading,
                onClick = { selectedProvider?.let { onTranslate(sourceText, srcLang, tgtLang, it) } },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).height(50.dp).testTag("translate_submit_button"),
              ) {
                Icon(Icons.Outlined.Translate, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(appStrings.translatorTranslateBtn)
              }
              OutlinedButton(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(50.dp).testTag("translator_configure_button"),
              ) {
                Text(appStrings.translatorOpenSettings)
              }
            }
          }
        }

        if (result.isLoading) {
          item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        if (result.error != null) {
          item {
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
              shape = RoundedCornerShape(16.dp),
            ) {
              Text(result.error, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(14.dp))
            }
          }
        }

        if (result.translatedText.isNotBlank()) {
          item {
            ComfortSectionCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)) {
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
                  Icon(Icons.Outlined.BookmarkAdd, contentDescription = appStrings.translatorSaveVocab)
                }
              }
              Text(result.sourceText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text(result.translatedText, style = MaterialTheme.typography.titleLarge)
            }
          }
        }

        if (history.isNotEmpty()) {
          item {
            Text(appStrings.translatorRecentHistory, style = MaterialTheme.typography.titleMedium)
          }
          items(history.take(15), key = { it.id }) { h ->
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
              shape = RoundedCornerShape(16.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
