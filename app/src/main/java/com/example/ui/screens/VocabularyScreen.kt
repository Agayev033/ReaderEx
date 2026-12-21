package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.example.data.db.AnnotationEntity
import com.example.data.db.BookEntity
import com.example.data.db.DictionaryEntryEntity
import com.example.data.db.VocabEntity

private enum class StudyTab(val label: String) {
  FLASHCARDS("Flashcards"),
  DICTIONARY("Dictionary"),
  NOTES("Notes"),
}

@Composable
fun VocabularyScreen(
  vocabList: List<VocabEntity>,
  annotations: List<AnnotationEntity>,
  books: List<BookEntity>,
  dictionaryCount: Int,
  dictionaryQuery: String,
  dictionaryResults: List<DictionaryEntryEntity>,
  onAddVocab: (word: String, translation: String, context: String) -> Unit,
  onReview: (VocabEntity, Int) -> Unit,
  onDelete: (String) -> Unit,
  onDeleteAnnotation: (String) -> Unit,
  onDictionaryQueryChange: (String) -> Unit,
  onImportDictionaryClick: () -> Unit,
  onClearDictionary: () -> Unit,
  onExportVocab: (String) -> Unit = {},
  onImportVocabClick: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var activeTab by remember { mutableStateOf(StudyTab.FLASHCARDS) }
  var showAddDialog by remember { mutableStateOf(false) }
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

  Box(modifier = modifier.fillMaxSize()) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 760.dp).align(Alignment.TopCenter),
      contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 96.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        Text("Knowledge", style = MaterialTheme.typography.displayLarge)
        Text(
          "${vocabList.size} flashcards • $dictionaryCount dict entries • ${annotations.size} notes",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          StudyTab.entries.forEach { tab ->
            FilterChip(
              selected = activeTab == tab,
              onClick = { activeTab = tab },
              label = { Text(tab.label) },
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
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { showAnswer = !showAnswer }
                  .testTag("flashcard_review_card"),
              ) {
                Column(
                  modifier = Modifier.padding(22.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Text(
                    "DUE FOR REVIEW (${activeCard.sourceLang.uppercase()} → ${activeCard.targetLang.uppercase()})",
                    style = MaterialTheme.typography.labelSmall,
                  )
                  Text(activeCard.word, style = MaterialTheme.typography.headlineMedium)
                  if (showAnswer) {
                    Text(activeCard.translation, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    if (activeCard.context.isNotBlank()) {
                      Text("“${activeCard.context}”", style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                      OutlinedButton(onClick = { onReview(activeCard, 0); showAnswer = false }, modifier = Modifier.weight(1f)) { Text("Again") }
                      OutlinedButton(onClick = { onReview(activeCard, 3); showAnswer = false }, modifier = Modifier.weight(1f)) { Text("Hard") }
                      Button(onClick = { onReview(activeCard, 4); showAnswer = false }, modifier = Modifier.weight(1f)) { Text("Good") }
                      Button(onClick = { onReview(activeCard, 5); showAnswer = false }, modifier = Modifier.weight(1f)) { Text("Easy") }
                    }
                  } else {
                    Text(
                      "Tap card to reveal translation",
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                    )
                  }
                }
              }
            }
          } else if (vocabList.isEmpty()) {
            item {
              Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                  Icon(Icons.Outlined.School, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                  Spacer(Modifier.height(10.dp))
                  Text("No vocabulary cards yet", style = MaterialTheme.typography.titleMedium)
                  Text("Save words from Translator, Dictionary, or tap + to create SM-2 flashcards.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
              }
            }
          }

          item {
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.fillMaxWidth().testTag("vocab_deck_io_card"),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Deck Backup & Anki Export", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  OutlinedButton(
                    onClick = { onExportVocab("TSV") },
                    enabled = vocabList.isNotEmpty(),
                    modifier = Modifier.weight(1f).testTag("export_vocab_tsv_button"),
                  ) { Text("Anki .TSV") }
                  OutlinedButton(
                    onClick = { onExportVocab("JSON") },
                    enabled = vocabList.isNotEmpty(),
                    modifier = Modifier.weight(1f).testTag("export_vocab_json_button"),
                  ) { Text(".JSON") }
                  Button(
                    onClick = onImportVocabClick,
                    modifier = Modifier.weight(1f).testTag("import_vocab_button"),
                  ) { Text("Import") }
                }
              }
            }
          }

          if (vocabList.isNotEmpty()) {
            item { Text("All Cards", style = MaterialTheme.typography.titleMedium) }
            items(vocabList, key = { it.id }) { card ->
              Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(card.word, style = MaterialTheme.typography.titleMedium)
                    Text(card.translation, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    Text("Interval: ${card.intervalDays}d • Ease: ${"%.2f".format(card.easeFactor)} • Reps: ${card.repetitions}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  }
                  IconButton(onClick = { onDelete(card.id) }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete card")
                  }
                }
              }
            }
          }
        }

        StudyTab.DICTIONARY -> {
          item {
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
              shape = RoundedCornerShape(18.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Offline Dictionary ($dictionaryCount entries)", style = MaterialTheme.typography.titleMedium)
                Text(
                  "Import TSV (word\\tdefinition[\\tphonetic]) or JSON array ([{\"word\":\"...\",\"definition\":\"...\"}]). Lookups run 100% offline.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  Button(onClick = onImportDictionaryClick, modifier = Modifier.weight(1f).testTag("import_dictionary_button")) {
                    Text("Import Dictionary")
                  }
                  if (dictionaryCount > 0) {
                    OutlinedButton(onClick = onClearDictionary) { Text("Clear") }
                  }
                }
              }
            }
          }
          item {
            OutlinedTextField(
              value = dictionaryQuery,
              onValueChange = onDictionaryQueryChange,
              label = { Text("Search offline dictionary…") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("dictionary_search_input"),
            )
          }
          items(dictionaryResults, key = { it.id }) { entry ->
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(entry.headword, style = MaterialTheme.typography.titleMedium)
                  if (entry.phonetic.isNotBlank()) {
                    Text(entry.phonetic, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                  }
                  Text(entry.definition, style = MaterialTheme.typography.bodyMedium)
                }
                IconButton(onClick = { onAddVocab(entry.headword, entry.definition.take(120), entry.phonetic) }) {
                  Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Add to flashcards")
                }
              }
            }
          }
        }

        StudyTab.NOTES -> {
          if (annotations.isEmpty()) {
            item {
              Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                  Icon(Icons.Outlined.MenuBook, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                  Spacer(Modifier.height(10.dp))
                  Text("No highlights or notes yet", style = MaterialTheme.typography.titleMedium)
                  Text("Add highlights from inside any book to browse them here across your library.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
              }
            }
          } else {
            item {
              OutlinedTextField(
                value = notesQuery,
                onValueChange = { notesQuery = it },
                label = { Text("Search highlights, notes, or book title…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("notes_search_input"),
              )
            }
            if (filteredNotes.isEmpty()) {
              item {
                Text(
                  "No highlights match \"$notesQuery\".",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(vertical = 16.dp),
                )
              }
            }
            items(filteredNotes, key = { it.id }) { ann ->
              Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                      "${bookTitles[ann.bookId] ?: "Book"} • Ch ${ann.chapterIndex + 1} (${ann.style}/${ann.color})",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                    Text("“${ann.quote}”", style = MaterialTheme.typography.bodyMedium)
                    if (ann.note.isNotBlank()) {
                      Text(ann.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                  }
                  IconButton(onClick = { onDeleteAnnotation(ann.id) }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete annotation")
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
        modifier = Modifier
          .align(Alignment.BottomEnd)
          .padding(20.dp)
          .testTag("add_vocab_fab"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = "Add vocabulary card")
      }
    }
  }

  if (showAddDialog) {
    var word by remember { mutableStateOf("") }
    var translation by remember { mutableStateOf("") }
    var context by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showAddDialog = false },
      title = { Text("Add Flashcard") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = word, onValueChange = { word = it }, label = { Text("Word or phrase") }, modifier = Modifier.fillMaxWidth().testTag("vocab_word_input"))
          OutlinedTextField(value = translation, onValueChange = { translation = it }, label = { Text("Meaning / translation") }, modifier = Modifier.fillMaxWidth().testTag("vocab_translation_input"))
          OutlinedTextField(value = context, onValueChange = { context = it }, label = { Text("Context sentence (optional)") }, modifier = Modifier.fillMaxWidth())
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
        ) { Text("Save") }
      },
      dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } },
    )
  }
}
