package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.data.db.BookEntity
import com.example.ui.state.LocalAppStrings

private val coverAccentSwatches = listOf(
  "#1E4D45" to "Forest Teal",
  "#B85D3B" to "Terracotta",
  "#2F4858" to "Slate Blue",
  "#6B4E71" to "Plum Ink",
  "#8A5A2B" to "Warm Sepia",
  "#355C4B" to "Pine Sage",
)

@Composable
fun BookMetadataDialog(
  book: BookEntity,
  existingShelves: List<String>,
  onDismiss: () -> Unit,
  onSave: (title: String, author: String, shelf: String, tags: String, isFinished: Boolean, accentHex: String) -> Unit,
) {
  val appStrings = LocalAppStrings.current
  var title by remember(book.id) { mutableStateOf(book.title) }
  var author by remember(book.id) { mutableStateOf(book.author) }
  var shelf by remember(book.id) { mutableStateOf(book.shelf) }
  var tags by remember(book.id) { mutableStateOf(book.tags) }
  var isFinished by remember(book.id) { mutableStateOf(book.isFinished) }
  var accentHex by remember(book.id) { mutableStateOf(book.accentColorHex) }

  val suggestedShelves = remember(existingShelves) {
    (listOf("General", "Reading", "To Read", "Study", "Reference") + existingShelves)
      .distinctBy { it.lowercase() }
      .take(10)
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Edit Book Details") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text("Title") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("edit_book_title_input"),
        )
        OutlinedTextField(
          value = author,
          onValueChange = { author = it },
          label = { Text("Author") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("edit_book_author_input"),
        )
        OutlinedTextField(
          value = shelf,
          onValueChange = { shelf = it },
          label = { Text("Shelf") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("edit_book_shelf_input"),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(suggestedShelves) { s ->
            FilterChip(
              selected = shelf.equals(s, ignoreCase = true),
              onClick = { shelf = s },
              label = { Text(s) },
            )
          }
        }
        OutlinedTextField(
          value = tags,
          onValueChange = { tags = it },
          label = { Text("Tags (comma-separated)") },
          placeholder = { Text("philosophy, classics") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("edit_book_tags_input"),
        )
        Text("Cover Accent", style = MaterialTheme.typography.labelLarge)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          coverAccentSwatches.forEach { (hex, label) ->
            val selected = accentHex.equals(hex, ignoreCase = true)
            val color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color(0xFF1E4D45))
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(34.dp)
                .clip(CircleShape)
                .background(color)
                .border(
                  width = if (selected) 2.5.dp else 1.dp,
                  color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                  shape = CircleShape,
                )
                .clickable(role = Role.RadioButton) { accentHex = hex }
                .testTag("cover_accent_${hex.removePrefix("#").lowercase()}"),
            ) {
              if (selected) {
                Icon(
                  Icons.Rounded.Check,
                  contentDescription = "Selected $label",
                  tint = Color.White,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(appStrings.libraryFilterFinished, style = MaterialTheme.typography.bodyMedium)
          Switch(
            checked = isFinished,
            onCheckedChange = { isFinished = it },
            modifier = Modifier.testTag("edit_book_finished_switch"),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(title, author, shelf, tags, isFinished, accentHex) },
        modifier = Modifier.testTag("save_book_metadata_button"),
      ) {
        Text(appStrings.vocabSave)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(appStrings.libraryCancel) }
    },
  )
}
