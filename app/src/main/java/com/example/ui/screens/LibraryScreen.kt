package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.BookEntity
import com.example.data.repository.ReadingStatsCalculator
import com.example.ui.components.BookCoverCardArt
import com.example.ui.components.BookMetadataDialog
import com.example.ui.components.StatusPill

private enum class LibrarySort(val label: String) {
  RECENT("Recent"),
  TITLE("Title A–Z"),
  PROGRESS("Progress"),
  SHORTEST("Shortest"),
  LONGEST("Longest"),
}

@Composable
fun LibraryScreen(
  books: List<BookEntity>,
  onImportClick: () -> Unit,
  onLoadSampleClick: () -> Unit,
  onOpenCatalogClick: () -> Unit,
  onOpenBook: (String) -> Unit,
  onToggleFavorite: (BookEntity) -> Unit,
  onUpdateBook: (BookEntity, String, String, String, String, Boolean, String) -> Unit = { _, _, _, _, _, _, _ -> },
  onDeleteBook: (BookEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  var searchQuery by remember { mutableStateOf("") }
  var selectedFilter by remember { mutableStateOf("All") }
  var selectedSort by remember { mutableStateOf(LibrarySort.RECENT) }
  var sortMenuExpanded by remember { mutableStateOf(false) }
  var pendingDelete by remember { mutableStateOf<BookEntity?>(null) }
  var editingBook by remember { mutableStateOf<BookEntity?>(null) }

  val customShelves = remember(books) {
    books.map { it.shelf.trim() }
      .filter { it.isNotBlank() }
      .distinctBy { it.lowercase() }
      .sorted()
  }
  val filters = remember(customShelves) {
    val base = listOf("All", "Favorites", "Finished")
    val shelfChips = customShelves.filterNot { it.equals("General", ignoreCase = true) }.map { "Shelf: $it" }
    base + shelfChips + listOf("EPUB", "PDF", "FB2", "CBZ", "TXT", "MD", "HTML")
  }
  val continueReadingBook = remember(books, searchQuery, selectedFilter) {
    if (searchQuery.isBlank() && selectedFilter == "All" && books.size > 1) {
      books.filter { !it.isFinished }.maxByOrNull { it.lastOpenedMs }
    } else null
  }
  val filtered = remember(books, searchQuery, selectedFilter, selectedSort) {
    val matching = books.filter { b ->
      val matchQuery = searchQuery.isBlank() ||
        b.title.contains(searchQuery, ignoreCase = true) ||
        b.author.contains(searchQuery, ignoreCase = true) ||
        b.shelf.contains(searchQuery, ignoreCase = true) ||
        b.tags.contains(searchQuery, ignoreCase = true)
      val matchFilter = when {
        selectedFilter == "All" -> true
        selectedFilter == "Favorites" -> b.isFavorite
        selectedFilter == "Finished" -> b.isFinished
        selectedFilter.startsWith("Shelf: ") -> {
          val shelfName = selectedFilter.removePrefix("Shelf: ")
          b.shelf.equals(shelfName, ignoreCase = true)
        }
        else -> b.format.equals(selectedFilter, ignoreCase = true)
      }
      matchQuery && matchFilter
    }
    when (selectedSort) {
      LibrarySort.RECENT -> matching.sortedByDescending { it.lastOpenedMs }
      LibrarySort.TITLE -> matching.sortedBy { it.title.lowercase() }
      LibrarySort.PROGRESS -> matching.sortedByDescending { ReadingStatsCalculator.bookProgressFraction(it) }
      LibrarySort.SHORTEST -> matching.sortedBy { it.totalWords }
      LibrarySort.LONGEST -> matching.sortedByDescending { it.totalWords }
    }
  }

  Box(modifier = modifier.fillMaxSize()) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 760.dp)
        .align(Alignment.TopCenter),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column {
            Text("Library", style = MaterialTheme.typography.displayLarge)
            Text(
              "${books.size} ${if (books.size == 1) "book" else "books"} stored locally",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (books.size > 1) {
              Box {
                IconButton(
                  onClick = { sortMenuExpanded = true },
                  modifier = Modifier.testTag("library_sort_button"),
                ) {
                  Icon(
                    Icons.Outlined.Sort,
                    contentDescription = "Sort books",
                    tint = MaterialTheme.colorScheme.primary,
                  )
                }
                DropdownMenu(
                  expanded = sortMenuExpanded,
                  onDismissRequest = { sortMenuExpanded = false },
                ) {
                  LibrarySort.entries.forEach { option ->
                    DropdownMenuItem(
                      text = {
                        Text(if (option == selectedSort) "✓ ${option.label}" else option.label)
                      },
                      onClick = {
                        selectedSort = option
                        sortMenuExpanded = false
                      },
                      modifier = Modifier.testTag("library_sort_${option.name.lowercase()}"),
                    )
                  }
                }
              }
            }
            IconButton(
              onClick = onOpenCatalogClick,
              modifier = Modifier.testTag("library_catalog_button"),
            ) {
              Icon(
                Icons.Outlined.Public,
                contentDescription = stringResource(R.string.cd_opds_catalog),
                tint = MaterialTheme.colorScheme.primary,
              )
            }
            StatusPill(text = stringResource(R.string.privacy_local_only), isLocal = true)
          }
        }

        if (books.isNotEmpty()) {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search title, author, shelf, tag…") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.cd_search)) },
            trailingIcon = {
              if (searchQuery.isNotEmpty()) {
                IconButton(onClick = { searchQuery = "" }) {
                  Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                }
              }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("library_search_input"),
          )

          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filters) { f ->
              FilterChip(
                selected = selectedFilter == f,
                onClick = { selectedFilter = f },
                label = { Text(f) },
                modifier = Modifier.testTag("library_filter_${f.lowercase().replace(": ", "_").replace(" ", "_")}"),
              )
            }
          }
        }
      }

      if (books.isEmpty()) {
        EmptyLibraryView(
          onImportClick = onImportClick,
          onLoadSampleClick = onLoadSampleClick,
          onOpenCatalogClick = onOpenCatalogClick,
          modifier = Modifier.weight(1f),
        )
      } else if (filtered.isEmpty()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
          Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            Icon(
              Icons.Outlined.AutoStories,
              contentDescription = null,
              modifier = Modifier.size(44.dp),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Text("No books match your filter.", style = MaterialTheme.typography.titleMedium)
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier.weight(1f),
          contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 96.dp, top = 4.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          continueReadingBook?.let { hero ->
            item(key = "continue_reading_hero") {
              ContinueReadingCard(book = hero, onResume = { onOpenBook(hero.id) })
            }
          }
          items(filtered, key = { it.id }) { book ->
            BookRowCard(
              book = book,
              onOpen = { onOpenBook(book.id) },
              onToggleFavorite = { onToggleFavorite(book) },
              onEdit = { editingBook = book },
              onDelete = { pendingDelete = book },
            )
          }
        }
      }
    }

    FloatingActionButton(
      onClick = onImportClick,
      containerColor = MaterialTheme.colorScheme.primary,
      contentColor = MaterialTheme.colorScheme.onPrimary,
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(20.dp)
        .testTag("import_book_fab"),
    ) {
      Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.cd_import_book))
    }
  }

  editingBook?.let { book ->
    BookMetadataDialog(
      book = book,
      existingShelves = customShelves,
      onDismiss = { editingBook = null },
      onSave = { title, author, shelf, tags, finished, accent ->
        onUpdateBook(book, title, author, shelf, tags, finished, accent)
        editingBook = null
      },
    )
  }

  pendingDelete?.let { book ->
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      title = { Text("Remove book?") },
      text = { Text("Delete \"${book.title}\" and its local highlights from this device? Original files in your folders are untouched.") },
      confirmButton = {
        Button(
          onClick = {
            onDeleteBook(book)
            pendingDelete = null
          },
          modifier = Modifier.testTag("confirm_delete_book_button"),
        ) {
          Text("Remove")
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun ContinueReadingCard(
  book: BookEntity,
  onResume: () -> Unit,
) {
  val progress = ReadingStatsCalculator.bookProgressFraction(book)
  val readMinutes = book.readingSeconds / 60L
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    shape = RoundedCornerShape(20.dp),
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onResume)
      .testTag("continue_reading_card"),
  ) {
    Row(
      modifier = Modifier.padding(16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      BookCoverCardArt(
        title = book.title,
        format = book.format,
        accentHex = book.accentColorHex,
        modifier = Modifier.size(width = 52.dp, height = 74.dp),
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          "Continue Reading",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
          book.title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        LinearProgressIndicator(
          progress = { progress },
          modifier = Modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(RoundedCornerShape(4.dp)),
        )
        Text(
          "${(progress * 100).toInt()}% • ${if (readMinutes > 0) "${readMinutes}m read" else "Just started"}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
      }
      Button(onClick = onResume, modifier = Modifier.testTag("resume_reading_button")) {
        Text("Resume")
      }
    }
  }
}

@Composable
private fun EmptyLibraryView(
  onImportClick: () -> Unit,
  onLoadSampleClick: () -> Unit,
  onOpenCatalogClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 28.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Image(
      painter = painterResource(id = R.drawable.img_library_empty_1797868442227),
      contentDescription = stringResource(R.string.cd_empty_library_art),
      contentScale = ContentScale.Crop,
      modifier = Modifier
        .fillMaxWidth()
        .height(210.dp)
        .clip(RoundedCornerShape(22.dp)),
    )
    Spacer(Modifier.height(22.dp))
    Text("Your quiet reading sanctuary", style = MaterialTheme.typography.headlineMedium)
    Spacer(Modifier.height(8.dp))
    Text(
      "Import EPUB, PDF, FB2, CBZ, TXT, Markdown, or HTML books directly from your device. Everything stays offline and encrypted.",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(22.dp))
    Button(
      onClick = onImportClick,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("empty_import_button"),
    ) {
      Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(8.dp))
      Text("Import Book from Device")
    }
    Spacer(Modifier.height(10.dp))
    OutlinedButton(
      onClick = onLoadSampleClick,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("load_sample_book_button"),
    ) {
      Icon(Icons.Outlined.AutoStories, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(8.dp))
      Text("Open Public-Domain Excerpt")
    }
    Spacer(Modifier.height(10.dp))
    TextButton(
      onClick = onOpenCatalogClick,
      modifier = Modifier.testTag("empty_open_catalog_button"),
    ) {
      Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(8.dp))
      Text("Browse Public-Domain OPDS Catalog")
    }
  }
}

@Composable
private fun BookRowCard(
  book: BookEntity,
  onOpen: () -> Unit,
  onToggleFavorite: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val progress = ReadingStatsCalculator.bookProgressFraction(book)
  val metaLabel = buildString {
    if (book.shelf.isNotBlank() && !book.shelf.equals("General", ignoreCase = true)) {
      append(book.shelf)
    }
    if (book.tags.isNotBlank()) {
      if (isNotEmpty()) append(" • ")
      append(book.tags)
    }
  }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    shape = RoundedCornerShape(18.dp),
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onOpen)
      .testTag("book_item_card_${book.id}"),
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BookCoverCardArt(
        title = book.title,
        format = book.format,
        accentHex = book.accentColorHex,
        modifier = Modifier.size(width = 62.dp, height = 86.dp),
      )
      Spacer(Modifier.width(14.dp))
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          book.title,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (book.author.isNotBlank()) {
          Text(
            book.author,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        if (metaLabel.isNotBlank()) {
          Text(
            metaLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(Modifier.height(2.dp))
        LinearProgressIndicator(
          progress = { progress },
          modifier = Modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(RoundedCornerShape(4.dp)),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val locLabel = when {
            book.isFinished -> "Finished"
            book.format == "PDF" || book.format == "CBZ" -> "Page ${book.currentPage + 1}/${book.totalPages}"
            else -> "Ch ${book.currentChapter + 1}/${book.totalChapters}"
          }
          Surface(
            color = if (book.isFinished) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(
              text = "$locLabel • ${(progress * 100).toInt()}%",
              style = MaterialTheme.typography.labelSmall,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = onEdit,
              modifier = Modifier.testTag("edit_book_button"),
            ) {
              Icon(
                Icons.Outlined.Edit,
                contentDescription = "Edit book details",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
              )
            }
            IconButton(
              onClick = onToggleFavorite,
              modifier = Modifier.testTag("favorite_book_button"),
            ) {
              Icon(
                if (book.isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = stringResource(R.string.cd_favorite),
                tint = if (book.isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
            }
            IconButton(
              onClick = onDelete,
              modifier = Modifier.testTag("delete_book_button"),
            ) {
              Icon(
                Icons.Outlined.Delete,
                contentDescription = stringResource(R.string.cd_delete),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }
    }
  }
}
