package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.ViewColumn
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.BookEntity
import com.example.data.repository.ReadingStatsCalculator
import com.example.ui.components.BookCoverCardArt
import com.example.ui.components.BookMetadataDialog
import com.example.ui.components.SanctuaryHeader
import com.example.ui.components.StatusPill
import com.example.ui.state.AppStrings
import com.example.ui.state.LocalAppStrings

private enum class LibrarySort {
  RECENT,
  TITLE,
  PROGRESS,
  SHORTEST,
  LONGEST,
}

private fun LibrarySort.localizedLabel(strings: AppStrings): String = when (this) {
  LibrarySort.RECENT -> strings.librarySortRecent
  LibrarySort.TITLE -> strings.librarySortTitle
  LibrarySort.PROGRESS -> strings.librarySortProgress
  LibrarySort.SHORTEST -> strings.librarySortShortest
  LibrarySort.LONGEST -> strings.librarySortLongest
}

private const val FILTER_ALL = "ALL"
private const val FILTER_FAVORITES = "FAVORITES"
private const val FILTER_FINISHED = "FINISHED"
private const val FILTER_SHELF_PREFIX = "SHELF:"

@Composable
fun LibraryScreen(
  books: List<BookEntity>,
  onImportClick: () -> Unit,
  onLoadSampleClick: () -> Unit,
  onOpenCatalogClick: () -> Unit,
  onOpenBook: (String) -> Unit,
  onOpenParallelReader: () -> Unit = {},
  onToggleFavorite: (BookEntity) -> Unit,
  onUpdateBook: (BookEntity, String, String, String, String, Boolean, String) -> Unit = { _, _, _, _, _, _, _ -> },
  onDeleteBook: (BookEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  val appStrings = LocalAppStrings.current
  var searchQuery by remember { mutableStateOf("") }
  var selectedFilter by remember { mutableStateOf(FILTER_ALL) }
  var selectedSort by remember { mutableStateOf(LibrarySort.RECENT) }
  var sortMenuExpanded by remember { mutableStateOf(false) }
  var isGridView by remember { mutableStateOf(false) }
  var pendingDelete by remember { mutableStateOf<BookEntity?>(null) }
  var editingBook by remember { mutableStateOf<BookEntity?>(null) }

  val customShelves = remember(books) {
    books.map { it.shelf.trim() }
      .filter { it.isNotBlank() }
      .distinctBy { it.lowercase() }
      .sorted()
  }
  val filterOptions = remember(customShelves, appStrings) {
    val base = listOf(
      FILTER_ALL to appStrings.libraryFilterAll,
      FILTER_FAVORITES to appStrings.libraryFilterFavorites,
      FILTER_FINISHED to appStrings.libraryFilterFinished,
    )
    val shelfChips = customShelves
      .filterNot { it.equals("General", ignoreCase = true) }
      .map { "$FILTER_SHELF_PREFIX$it" to it }
    val formatChips = listOf("EPUB", "PDF", "MOBI", "AZW3", "DJVU", "FB2", "CBZ", "TXT", "MD", "HTML")
      .map { it to it }
    base + shelfChips + formatChips
  }
  val continueReadingBook = remember(books, searchQuery, selectedFilter) {
    if (searchQuery.isBlank() && selectedFilter == FILTER_ALL && books.isNotEmpty()) {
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
        selectedFilter == FILTER_ALL -> true
        selectedFilter == FILTER_FAVORITES -> b.isFavorite
        selectedFilter == FILTER_FINISHED -> b.isFinished
        selectedFilter.startsWith(FILTER_SHELF_PREFIX) -> {
          val shelfName = selectedFilter.removePrefix(FILTER_SHELF_PREFIX)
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
        .widthIn(max = 820.dp)
        .align(Alignment.TopCenter),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        SanctuaryHeader(
          title = appStrings.libraryTitle,
          subtitle = "${books.size} • ${appStrings.libraryBooksStored}",
          trailingContent = {
            StatusPill(text = appStrings.privacyLocalOnly, isLocal = true)
          },
        )

        if (books.isNotEmpty()) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            OutlinedTextField(
              value = searchQuery,
              onValueChange = { searchQuery = it },
              placeholder = {
                Text(
                  appStrings.librarySearchHint,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.cd_search)) },
              trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                  IconButton(onClick = { searchQuery = "" }) {
                    Icon(Icons.Outlined.Close, contentDescription = appStrings.dictClear)
                  }
                }
              },
              singleLine = true,
              shape = RoundedCornerShape(18.dp),
              modifier = Modifier
                .weight(1f)
                .testTag("library_search_input"),
            )
            Box {
              IconButton(
                onClick = { sortMenuExpanded = true },
                modifier = Modifier.testTag("library_sort_button"),
              ) {
                Icon(
                  Icons.Outlined.Sort,
                  contentDescription = selectedSort.localizedLabel(appStrings),
                  tint = MaterialTheme.colorScheme.primary,
                )
              }
              DropdownMenu(
                expanded = sortMenuExpanded,
                onDismissRequest = { sortMenuExpanded = false },
              ) {
                LibrarySort.entries.forEach { option ->
                  val label = option.localizedLabel(appStrings)
                  DropdownMenuItem(
                    text = { Text(if (option == selectedSort) "✓ $label" else label) },
                    onClick = {
                      selectedSort = option
                      sortMenuExpanded = false
                    },
                    modifier = Modifier.testTag("library_sort_${option.name.lowercase()}"),
                  )
                }
              }
            }
            IconButton(
              onClick = { isGridView = !isGridView },
              modifier = Modifier.testTag("library_view_toggle_button"),
            ) {
              Icon(
                if (isGridView) Icons.Outlined.ViewAgenda else Icons.Outlined.GridView,
                contentDescription = if (isGridView) appStrings.libraryViewList else appStrings.libraryViewGrid,
                tint = MaterialTheme.colorScheme.primary,
              )
            }
          }

          // Quick action strip + format/shelf filter chips
          LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            item(key = "quick_opds") {
              FilterChip(
                selected = false,
                onClick = onOpenCatalogClick,
                leadingIcon = { Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(appStrings.opdsCatalog) },
                modifier = Modifier.testTag("library_catalog_button"),
              )
            }
            item(key = "quick_split") {
              FilterChip(
                selected = false,
                onClick = onOpenParallelReader,
                leadingIcon = { Icon(Icons.Outlined.ViewColumn, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(appStrings.splitReader) },
                modifier = Modifier.testTag("library_split_reader_button"),
              )
            }
            items(filterOptions, key = { it.first }) { (key, displayLabel) ->
              FilterChip(
                selected = selectedFilter == key,
                onClick = { selectedFilter = key },
                label = { Text(displayLabel) },
                modifier = Modifier.testTag("library_filter_${key.lowercase().replace(":", "_").replace(" ", "_")}"),
              )
            }
          }
        }
      }

      if (books.isEmpty()) {
        EmptyLibraryView(
          appStrings = appStrings,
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
              modifier = Modifier.size(48.dp),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Text(appStrings.libraryNoMatch, style = MaterialTheme.typography.titleMedium)
          }
        }
      } else {
        AnimatedContent(
          targetState = isGridView,
          label = "library_layout_switch",
          modifier = Modifier.weight(1f),
        ) { grid ->
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 104.dp, top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            continueReadingBook?.let { hero ->
              item(key = "continue_reading_hero") {
                ContinueReadingCard(
                  book = hero,
                  appStrings = appStrings,
                  onResume = { onOpenBook(hero.id) },
                )
              }
            }
            if (grid) {
              val rows = filtered.chunked(2)
              items(rows, key = { row -> row.joinToString("_") { it.id } }) { pair ->
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  pair.forEach { book ->
                    BookGridCard(
                      book = book,
                      appStrings = appStrings,
                      onOpen = { onOpenBook(book.id) },
                      onToggleFavorite = { onToggleFavorite(book) },
                      onEdit = { editingBook = book },
                      onDelete = { pendingDelete = book },
                      modifier = Modifier.weight(1f),
                    )
                  }
                  if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
              }
            } else {
              items(filtered, key = { it.id }) { book ->
                BookRowCard(
                  book = book,
                  appStrings = appStrings,
                  onOpen = { onOpenBook(book.id) },
                  onToggleFavorite = { onToggleFavorite(book) },
                  onEdit = { editingBook = book },
                  onDelete = { pendingDelete = book },
                )
              }
            }
          }
        }
      }
    }

    FloatingActionButton(
      onClick = onImportClick,
      containerColor = MaterialTheme.colorScheme.primary,
      contentColor = MaterialTheme.colorScheme.onPrimary,
      shape = RoundedCornerShape(18.dp),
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
      title = { Text(appStrings.libraryRemoveTitle) },
      text = { Text("${book.title} — ${appStrings.libraryRemoveConfirm}") },
      confirmButton = {
        Button(
          onClick = {
            onDeleteBook(book)
            pendingDelete = null
          },
          modifier = Modifier.testTag("confirm_delete_book_button"),
        ) {
          Text(appStrings.libraryRemoveBtn)
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDelete = null }) { Text(appStrings.libraryCancel) }
      },
    )
  }
}

@Composable
private fun ContinueReadingCard(
  book: BookEntity,
  appStrings: AppStrings,
  onResume: () -> Unit,
) {
  val progress = ReadingStatsCalculator.bookProgressFraction(book)
  val readMinutes = book.readingSeconds / 60L
  val primaryContainer = MaterialTheme.colorScheme.primaryContainer
  val tertiaryTint = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
  Card(
    shape = RoundedCornerShape(24.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
    colors = CardDefaults.cardColors(containerColor = primaryContainer),
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onResume)
      .testTag("continue_reading_card"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .background(Brush.linearGradient(listOf(primaryContainer, tertiaryTint)))
        .padding(18.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      BookCoverCardArt(
        title = book.title,
        format = book.format,
        accentHex = book.accentColorHex,
        modifier = Modifier.size(width = 62.dp, height = 88.dp),
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          appStrings.libraryContinueReading.uppercase(),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
        )
        Text(
          book.title,
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        LinearProgressIndicator(
          progress = { progress },
          modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(999.dp)),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            "${(progress * 100).toInt()}% • ${readMinutes}m",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
          )
          Button(
            onClick = onResume,
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.testTag("resume_reading_button"),
          ) {
            Text(appStrings.libraryResume)
          }
        }
      }
    }
  }
}

@Composable
private fun EmptyLibraryView(
  appStrings: AppStrings,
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
        .clip(RoundedCornerShape(24.dp)),
    )
    Spacer(Modifier.height(22.dp))
    Text(
      appStrings.libraryEmptyTitle,
      style = MaterialTheme.typography.headlineMedium,
      textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(8.dp))
    Text(
      appStrings.libraryEmptyDesc,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(22.dp))
    Button(
      onClick = onImportClick,
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier
        .fillMaxWidth()
        .height(52.dp)
        .testTag("empty_import_button"),
    ) {
      Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(8.dp))
      Text(appStrings.libraryImportDevice)
    }
    Spacer(Modifier.height(10.dp))
    OutlinedButton(
      onClick = onLoadSampleClick,
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier
        .fillMaxWidth()
        .height(50.dp)
        .testTag("load_sample_book_button"),
    ) {
      Icon(Icons.Outlined.AutoStories, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(8.dp))
      Text(appStrings.libraryOpenSample)
    }
    Spacer(Modifier.height(8.dp))
    TextButton(
      onClick = onOpenCatalogClick,
      modifier = Modifier.testTag("empty_open_catalog_button"),
    ) {
      Icon(Icons.Outlined.Public, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(8.dp))
      Text(appStrings.libraryBrowseOpds)
    }
  }
}

@Composable
private fun BookGridCard(
  book: BookEntity,
  appStrings: AppStrings,
  onOpen: () -> Unit,
  onToggleFavorite: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val progress = ReadingStatsCalculator.bookProgressFraction(book)
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    shape = RoundedCornerShape(20.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    modifier = modifier
      .clickable(onClick = onOpen)
      .testTag("book_item_card_${book.id}"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      BookCoverCardArt(
        title = book.title,
        format = book.format,
        accentHex = book.accentColorHex,
        modifier = Modifier
          .fillMaxWidth()
          .height(132.dp),
      )
      Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          book.title,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (book.author.isNotBlank()) {
          Text(
            book.author,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        LinearProgressIndicator(
          progress = { progress },
          modifier = Modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(RoundedCornerShape(999.dp)),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            if (book.isFinished) appStrings.libraryFilterFinished else "${(progress * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onToggleFavorite, modifier = Modifier.testTag("favorite_book_button")) {
              Icon(
                if (book.isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = stringResource(R.string.cd_favorite),
                tint = if (book.isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
            IconButton(onClick = onEdit, modifier = Modifier.testTag("edit_book_button")) {
              Icon(
                Icons.Outlined.Edit,
                contentDescription = appStrings.readerStyle,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun BookRowCard(
  book: BookEntity,
  appStrings: AppStrings,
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
    shape = RoundedCornerShape(20.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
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
        modifier = Modifier.size(width = 62.dp, height = 88.dp),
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
            .clip(RoundedCornerShape(999.dp)),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val locLabel = when {
            book.isFinished -> appStrings.statsFinished
            book.format == "PDF" || book.format == "CBZ" -> "P.${book.currentPage + 1}/${book.totalPages}"
            else -> "Ch ${book.currentChapter + 1}/${book.totalChapters}"
          }
          Surface(
            color = if (book.isFinished) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(8.dp),
          ) {
            Text(
              text = "$locLabel • ${(progress * 100).toInt()}%",
              style = MaterialTheme.typography.labelSmall,
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = onEdit,
              modifier = Modifier.testTag("edit_book_button"),
            ) {
              Icon(
                Icons.Outlined.Edit,
                contentDescription = appStrings.readerStyle,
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
