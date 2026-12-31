package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.AnnotationEntity
import com.example.data.db.BookEntity
import com.example.data.db.DictionaryEntryEntity
import com.example.data.db.NotebookEntity
import com.example.data.db.VocabEntity
import com.example.data.reader.WebLookupEntry
import com.example.data.repository.DefaultAnkiDeck
import com.example.data.repository.DefaultDictionary
import com.example.ui.components.ComfortSectionCard
import com.example.ui.components.DownloadableAnkiDecksSection
import com.example.ui.components.DownloadableDictionariesSection
import com.example.ui.components.InkSerializer
import com.example.ui.components.NotebookEditorSheet
import com.example.ui.components.SanctuaryHeader
import com.example.ui.state.LocalAppStrings

private enum class StudyTab {
  FLASHCARDS,
  DICTIONARY,
  NOTES,
  NOTEBOOKS,
}

@Composable
fun VocabularyScreen(
  vocabList: List<VocabEntity>,
  annotations: List<AnnotationEntity>,
  books: List<BookEntity>,
  notebooks: List<NotebookEntity> = emptyList(),
  dictionaryCount: Int,
  dictionaryQuery: String,
  dictionaryResults: List<DictionaryEntryEntity>,
  webLookupEntries: List<WebLookupEntry> = emptyList(),
  webLookupBusy: Boolean = false,
  webLookupError: String? = null,
  onAddVocab: (word: String, translation: String, context: String) -> Unit,
  onReview: (VocabEntity, Int) -> Unit,
  onDelete: (String) -> Unit,
  onDeleteAnnotation: (String) -> Unit,
  onDictionaryQueryChange: (String) -> Unit,
  onLookupWiktionary: (String) -> Unit = {},
  onLookupWikipedia: (String) -> Unit = {},
  onClearWebLookup: () -> Unit = {},
  onImportDictionaryClick: () -> Unit,
  onClearDictionary: () -> Unit,
  onSaveNotebook: (NotebookEntity) -> Unit = {},
  onDeleteNotebook: (String) -> Unit = {},
  onExportVocab: (String) -> Unit = {},
  onImportVocabClick: () -> Unit = {},
  preferredLangCode: String = "system",
  downloadingAnkiDeckId: String? = null,
  onDownloadDefaultAnkiDeck: (DefaultAnkiDeck) -> Unit = {},
  onDownloadCustomAnkiUrl: (url: String, sourceLang: String, targetLang: String) -> Unit = { _, _, _ -> },
  downloadingDictionaryId: String? = null,
  onDownloadDefaultDictionary: (DefaultDictionary) -> Unit = {},
  onDownloadCustomDictionaryUrl: (url: String, sourceLang: String, targetLang: String) -> Unit = { _, _, _ -> },
  modifier: Modifier = Modifier,
) {
  val appStrings = LocalAppStrings.current
  var activeTab by remember { mutableStateOf(StudyTab.FLASHCARDS) }
  var showAddDialog by remember { mutableStateOf(false) }
  var editingNotebook by remember { mutableStateOf<NotebookEntity?>(null) }
  var creatingNewNotebook by remember { mutableStateOf(false) }
  var showAnswer by remember { mutableStateOf(false) }
  var notesQuery by remember { mutableStateOf("") }
  val bookTitles = remember(books) { books.associate { it.id to it.title } }
  val filteredNotes = remember(annotations, notesQuery, bookTitles) {
    if (notesQuery.isBlank()) annotations
    else annotations.filter { ann ->
      val bTitle = bookTitles[ann.bookId].orEmpty()
      ann.quote.contains(notesQuery, ignoreCase = true) ||
        ann.note.contains(notesQuery, ignoreCase = true) ||
        bTitle.contains(notesQuery, ignoreCase = true) ||
        ann.style.contains(notesQuery, ignoreCase = true)
    }
  }
  val now = System.currentTimeMillis()
  val dueCards = remember(vocabList) { vocabList.filter { it.nextReviewMs <= now } }
  val activeCard = dueCards.firstOrNull()

  fun tabLabel(tab: StudyTab): String = when (tab) {
    StudyTab.FLASHCARDS -> appStrings.vocabTabFlashcards
    StudyTab.DICTIONARY -> appStrings.dictionaryTab
    StudyTab.NOTES -> appStrings.bookmarksAndNotes
    StudyTab.NOTEBOOKS -> appStrings.notebooksTab
  }

  Box(modifier = modifier.fillMaxSize()) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 820.dp)
        .align(Alignment.TopCenter),
      contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 104.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        SanctuaryHeader(
          title = appStrings.vocabTitle,
          subtitle = "${vocabList.size} ${appStrings.vocabTabFlashcards} • $dictionaryCount ${appStrings.dictionaryTab} • ${annotations.size} ${appStrings.bookmarksAndNotes} • ${notebooks.size} ${appStrings.notebooksTab}",
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(StudyTab.entries) { tab ->
            FilterChip(
              selected = activeTab == tab,
              onClick = { activeTab = tab },
              label = { Text(tabLabel(tab)) },
              shape = RoundedCornerShape(999.dp),
              modifier = Modifier.testTag("study_tab_${tab.name.lowercase()}"),
            )
          }
        }
      }

      when (activeTab) {
        StudyTab.FLASHCARDS -> {
          if (activeCard != null) {
            item {
              Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { showAnswer = !showAnswer }
                  .testTag("flashcard_review_card"),
              ) {
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp),
                  ) {
                    Text(
                      "${appStrings.vocabDueReview} • ${activeCard.sourceLang.uppercase()} → ${activeCard.targetLang.uppercase()}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                      modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                  }
                  Text(
                    activeCard.word,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                  )
                  if (showAnswer) {
                    Text(
                      activeCard.translation,
                      style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                      color = MaterialTheme.colorScheme.primary,
                      textAlign = TextAlign.Center,
                    )
                    if (activeCard.context.isNotBlank()) {
                      Text(
                        "“${activeCard.context}”",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                      )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      OutlinedButton(
                        onClick = { onReview(activeCard, 0); showAnswer = false },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                      ) { Text(appStrings.vocabAgain, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                      OutlinedButton(
                        onClick = { onReview(activeCard, 3); showAnswer = false },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                      ) { Text(appStrings.vocabHard, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                      Button(
                        onClick = { onReview(activeCard, 4); showAnswer = false },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                      ) { Text(appStrings.vocabGood, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                      Button(
                        onClick = { onReview(activeCard, 5); showAnswer = false },
                        colors = ButtonDefaults.buttonColors(
                          containerColor = MaterialTheme.colorScheme.secondary,
                          contentColor = MaterialTheme.colorScheme.onSecondary,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f),
                      ) { Text(appStrings.vocabEasy, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                  } else {
                    Text(
                      appStrings.vocabTapReveal,
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                      textAlign = TextAlign.Center,
                    )
                  }
                }
              }
            }
          } else if (vocabList.isEmpty()) {
            item {
              ComfortSectionCard {
                Column(
                  modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    Icons.Outlined.School,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = MaterialTheme.colorScheme.primary,
                  )
                  Text(appStrings.vocabEmptyTitle, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                  Text(
                    appStrings.vocabEmptyDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                  )
                }
              }
            }
          }

          item {
            ComfortSectionCard(modifier = Modifier.testTag("vocab_deck_io_card")) {
              Text(appStrings.vocabDeckIo, style = MaterialTheme.typography.titleSmall)
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                  onClick = { onExportVocab("TSV") },
                  enabled = vocabList.isNotEmpty(),
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.weight(1f).testTag("export_vocab_tsv_button"),
                ) { Text("Anki .TSV", maxLines = 1) }
                OutlinedButton(
                  onClick = { onExportVocab("JSON") },
                  enabled = vocabList.isNotEmpty(),
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.weight(1f).testTag("export_vocab_json_button"),
                ) { Text(".JSON", maxLines = 1) }
                Button(
                  onClick = onImportVocabClick,
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.weight(1f).testTag("import_vocab_button"),
                ) { Text(appStrings.vocabImport, maxLines = 1) }
              }
            }
          }

          item {
            DownloadableAnkiDecksSection(
              preferredLangCode = preferredLangCode,
              downloadingDeckId = downloadingAnkiDeckId,
              onDownloadDeck = onDownloadDefaultAnkiDeck,
              onDownloadCustomUrl = onDownloadCustomAnkiUrl,
            )
          }

          if (vocabList.isNotEmpty()) {
            item { Text("${appStrings.vocabAllCards} (${vocabList.size})", style = MaterialTheme.typography.titleMedium) }
            items(vocabList, key = { it.id }) { card ->
              Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(card.word, style = MaterialTheme.typography.titleMedium)
                    Text(card.translation, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    Text(
                      "${card.sourceLang.uppercase()}→${card.targetLang.uppercase()} • ${card.intervalDays}d • ${"%.2f".format(card.easeFactor)} • ×${card.repetitions}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  IconButton(onClick = { onDelete(card.id) }) {
                    Icon(Icons.Outlined.Delete, contentDescription = appStrings.libraryRemoveBtn)
                  }
                }
              }
            }
          }
        }

        StudyTab.DICTIONARY -> {
          item {
            ComfortSectionCard {
              Text("${appStrings.dictOfflineTitle} ($dictionaryCount)", style = MaterialTheme.typography.titleMedium)
              Text(
                "Yomitan / Yomichan .zip, TSV, JSON",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = onImportDictionaryClick,
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.weight(1f).testTag("import_dictionary_button"),
                ) {
                  Text(appStrings.vocabImport)
                }
                if (dictionaryCount > 0) {
                  OutlinedButton(
                    onClick = onClearDictionary,
                    shape = RoundedCornerShape(14.dp),
                  ) { Text(appStrings.dictClear) }
                }
              }
            }
          }
          item {
            DownloadableDictionariesSection(
              preferredLangCode = preferredLangCode,
              downloadingDictionaryId = downloadingDictionaryId,
              onDownloadDictionary = onDownloadDefaultDictionary,
              onDownloadCustomUrl = onDownloadCustomDictionaryUrl,
            )
          }
          item {
            OutlinedTextField(
              value = dictionaryQuery,
              onValueChange = onDictionaryQueryChange,
              label = { Text(appStrings.dictSearchHint) },
              shape = RoundedCornerShape(16.dp),
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("dictionary_search_input"),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { onLookupWiktionary(dictionaryQuery) },
                enabled = dictionaryQuery.isNotBlank() && !webLookupBusy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).testTag("vocab_wiktionary_button"),
              ) {
                Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Wiktionary")
              }
              OutlinedButton(
                onClick = { onLookupWikipedia(dictionaryQuery) },
                enabled = dictionaryQuery.isNotBlank() && !webLookupBusy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f).testTag("vocab_wikipedia_button"),
              ) {
                Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Wikipedia")
              }
            }
          }
          if (webLookupError != null) {
            item {
              Text(webLookupError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
          }
          if (webLookupEntries.isNotEmpty() || webLookupError != null) {
            item {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                  onClick = onClearWebLookup,
                  modifier = Modifier.testTag("vocab_clear_web_lookup_button"),
                ) {
                  Text(appStrings.dictClear)
                }
              }
            }
          }
          if (webLookupEntries.isNotEmpty()) {
            items(webLookupEntries) { web ->
              Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${web.source} • ${web.subtitle}", style = MaterialTheme.typography.labelSmall)
                    Text(web.title, style = MaterialTheme.typography.titleMedium)
                    Text(web.summary, style = MaterialTheme.typography.bodyMedium)
                  }
                  IconButton(onClick = { onAddVocab(web.title, web.summary.take(140), web.source) }) {
                    Icon(Icons.Outlined.BookmarkAdd, contentDescription = appStrings.translatorSaveVocab)
                  }
                }
              }
            }
          }
          items(dictionaryResults, key = { it.id }) { entry ->
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
              shape = RoundedCornerShape(18.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(entry.headword, style = MaterialTheme.typography.titleMedium)
                  if (entry.phonetic.isNotBlank()) {
                    Text(entry.phonetic, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                  }
                  Text(entry.definition, style = MaterialTheme.typography.bodyMedium)
                }
                IconButton(onClick = { onAddVocab(entry.headword, entry.definition.take(120), entry.phonetic) }) {
                  Icon(Icons.Outlined.BookmarkAdd, contentDescription = appStrings.translatorSaveVocab)
                }
              }
            }
          }
        }

        StudyTab.NOTES -> {
          if (annotations.isEmpty()) {
            item {
              ComfortSectionCard {
                Column(
                  modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(Icons.Outlined.MenuBook, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
                  Text(appStrings.notesEmptyTitle, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                  Text(
                    appStrings.notesEmptyDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                  )
                }
              }
            }
          } else {
            item {
              OutlinedTextField(
                value = notesQuery,
                onValueChange = { notesQuery = it },
                label = { Text(appStrings.notesSearchHint) },
                shape = RoundedCornerShape(16.dp),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("notes_search_input"),
              )
            }
            if (filteredNotes.isEmpty()) {
              item {
                Text(
                  appStrings.libraryNoMatch,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(vertical = 16.dp),
                )
              }
            }
            items(filteredNotes, key = { it.id }) { ann ->
              Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                      "${bookTitles[ann.bookId] ?: "Book"} • #${ann.chapterIndex + 1} (${ann.style}/${ann.color})",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                    Text("“${ann.quote}”", style = MaterialTheme.typography.bodyMedium)
                    if (ann.note.isNotBlank()) {
                      Text(ann.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                  }
                  IconButton(onClick = { onDeleteAnnotation(ann.id) }) {
                    Icon(Icons.Outlined.Delete, contentDescription = appStrings.libraryRemoveBtn)
                  }
                }
              }
            }
          }
        }

        StudyTab.NOTEBOOKS -> {
          item {
            Button(
              onClick = { creatingNewNotebook = true },
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("new_notebook_button"),
            ) {
              Icon(Icons.Outlined.EditNote, contentDescription = null)
              Spacer(Modifier.width(8.dp))
              Text(appStrings.notebooksNewBtn)
            }
          }
          if (notebooks.isEmpty()) {
            item {
              ComfortSectionCard {
                Column(
                  modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(Icons.Outlined.Draw, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
                  Text(appStrings.notebooksEmptyTitle, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                  Text(
                    appStrings.notebooksEmptyDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                  )
                }
              }
            }
          } else {
            items(notebooks, key = { it.id }) { nb ->
              val strokeCount = remember(nb.inkStrokesJson) { InkSerializer.decode(nb.inkStrokesJson).size }
              Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth().clickable { editingNotebook = nb },
              ) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(nb.title, style = MaterialTheme.typography.titleMedium)
                    val linkedTitle = nb.bookId?.let { bookTitles[it] } ?: appStrings.libraryFilterAll
                    Text(
                      "$linkedTitle • ${nb.markdownContent.length} ch • $strokeCount ink",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                    if (nb.markdownContent.isNotBlank()) {
                      Text(
                        nb.markdownContent.take(120),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                  IconButton(onClick = { onDeleteNotebook(nb.id) }) {
                    Icon(Icons.Outlined.Delete, contentDescription = appStrings.libraryRemoveBtn)
                  }
                }
              }
            }
          }
        }
      }
    }

    if (activeTab == StudyTab.FLASHCARDS) {
      FloatingActionButton(
        onClick = { showAddDialog = true },
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .padding(20.dp)
          .testTag("add_vocab_fab"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = appStrings.vocabAddCard)
      }
    }
  }

  if (creatingNewNotebook) {
    NotebookEditorSheet(
      initialNotebook = null,
      bookId = books.firstOrNull()?.id,
      bookTitle = books.firstOrNull()?.title.orEmpty(),
      onAutoSave = onSaveNotebook,
      onDismiss = { creatingNewNotebook = false },
    )
  }

  editingNotebook?.let { nb ->
    NotebookEditorSheet(
      initialNotebook = nb,
      bookId = nb.bookId,
      bookTitle = nb.bookId?.let { bookTitles[it] }.orEmpty(),
      onAutoSave = onSaveNotebook,
      onDeleteNotebook = onDeleteNotebook,
      onDismiss = { editingNotebook = null },
    )
  }

  if (showAddDialog) {
    var word by remember { mutableStateOf("") }
    var translation by remember { mutableStateOf("") }
    var context by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showAddDialog = false },
      title = { Text(appStrings.vocabAddCard) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = word,
            onValueChange = { word = it },
            label = { Text(appStrings.translatorFrom) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("vocab_word_input"),
          )
          OutlinedTextField(
            value = translation,
            onValueChange = { translation = it },
            label = { Text(appStrings.translatorTo) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("vocab_translation_input"),
          )
          OutlinedTextField(
            value = context,
            onValueChange = { context = it },
            label = { Text(appStrings.bookmarksAndNotes) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (word.isNotBlank() && translation.isNotBlank()) {
              onAddVocab(word, translation, context)
              showAddDialog = false
            }
          },
          modifier = Modifier.testTag("vocab_save_button"),
        ) { Text(appStrings.vocabSave) }
      },
      dismissButton = {
        TextButton(onClick = { showAddDialog = false }) { Text(appStrings.libraryCancel) }
      },
    )
  }
}
