package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.reader.OpdsEntry
import com.example.data.reader.OpdsFeed
import com.example.data.reader.OpdsLink
import com.example.data.reader.OpdsNetworkClient
import com.example.data.reader.OpdsParser
import com.example.ui.state.LocalAppStrings

data class OpdsUiState(
  val currentUrl: String = OpdsNetworkClient.CURATED_PUBLIC_DOMAIN_FEEDS.first().second,
  val history: List<String> = emptyList(),
  val isLoading: Boolean = false,
  val feed: OpdsFeed? = null,
  val error: String? = null,
  val downloadingEntryId: String? = null,
  val allowLoopbackHttp: Boolean = false,
  val username: String = "",
  val password: String = "",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpdsCatalogSheet(
  state: OpdsUiState,
  libraryBookTitles: Set<String> = emptySet(),
  onDismiss: () -> Unit,
  onLoadFeed: (url: String, recordHistory: Boolean) -> Unit,
  onGoBack: () -> Unit = {},
  onUpdateAuthSettings: (allowLoopbackHttp: Boolean, username: String, password: String) -> Unit = { _, _, _ -> },
  onDownloadEntry: (OpdsEntry, OpdsLink) -> Unit,
) {
  val appStrings = LocalAppStrings.current
  var urlInput by remember(state.currentUrl) { mutableStateOf(state.currentUrl) }
  var searchQuery by remember { mutableStateOf("") }
  var formatFilter by remember { mutableStateOf("ALL") }
  var showAdvanced by remember { mutableStateOf(false) }

  var loopbackToggle by remember(state.allowLoopbackHttp) { mutableStateOf(state.allowLoopbackHttp) }
  var userInput by remember(state.username) { mutableStateOf(state.username) }
  var passInput by remember(state.password) { mutableStateOf(state.password) }

  val filteredEntries = remember(state.feed, searchQuery, formatFilter) {
    val entries = state.feed?.entries.orEmpty()
    entries.filter { entry ->
      val matchesText = searchQuery.isBlank() ||
        entry.title.contains(searchQuery, ignoreCase = true) ||
        entry.author.contains(searchQuery, ignoreCase = true) ||
        entry.categories.any { it.contains(searchQuery, ignoreCase = true) }
      val matchesFormat = formatFilter == "ALL" ||
        (entry.navigationLink != null && entry.acquisitionLinks.isEmpty()) ||
        entry.acquisitionLinks.any { it.formatLabel.equals(formatFilter, ignoreCase = true) }
      matchesText && matchesFormat
    }
  }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          if (state.history.isNotEmpty()) {
            IconButton(onClick = onGoBack, modifier = Modifier.testTag("opds_back_button")) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Previous OPDS feed")
            }
          } else {
            Icon(Icons.Outlined.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          }
          Text(appStrings.opdsCatalog, style = MaterialTheme.typography.titleLarge)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
          TextButton(onClick = { showAdvanced = !showAdvanced }, modifier = Modifier.testTag("opds_auth_toggle")) {
            Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (showAdvanced) "Hide Auth" else "Calibre / Auth")
          }
          StatusPill(
            text = if (state.allowLoopbackHttp) "HTTPS + Local" else "HTTPS Only",
            isLocal = state.allowLoopbackHttp,
          )
        }
      }

      AnimatedVisibility(visible = showAdvanced) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                "Allow localhost HTTP (Calibre-Web on 127.0.0.1 / Termux)",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
              )
              Switch(
                checked = loopbackToggle,
                onCheckedChange = {
                  loopbackToggle = it
                  onUpdateAuthSettings(it, userInput, passInput)
                },
                modifier = Modifier.testTag("opds_loopback_switch"),
              )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                value = userInput,
                onValueChange = { userInput = it },
                label = { Text("OPDS Username") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = passInput,
                onValueChange = { passInput = it },
                label = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
            }
            OutlinedButton(
              onClick = { onUpdateAuthSettings(loopbackToggle, userInput, passInput) },
              modifier = Modifier.fillMaxWidth(),
            ) { Text("Apply Catalog Credentials") }
          }
        }
      }

      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(OpdsNetworkClient.CURATED_PUBLIC_DOMAIN_FEEDS) { (label, url) ->
          FilterChip(
            selected = urlInput == url,
            onClick = {
              val isLocalPreset = url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost")
              if (isLocalPreset && !loopbackToggle) {
                loopbackToggle = true
                onUpdateAuthSettings(true, userInput, passInput)
              }
              urlInput = url
              onLoadFeed(url, true)
            },
            label = { Text(label) },
            modifier = Modifier.testTag("opds_preset_${label.lowercase().replace(' ', '_').replace('/', '_')}"),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedTextField(
          value = urlInput,
          onValueChange = { urlInput = it },
          label = { Text("OPDS 1.2 Feed URL") },
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("opds_url_input"),
        )
        Button(
          onClick = { onLoadFeed(urlInput.trim(), true) },
          enabled = urlInput.isNotBlank() && !state.isLoading,
          modifier = Modifier.testTag("opds_fetch_button"),
        ) {
          Text("Load")
        }
      }

      // OPDS Search & Format Filter row
      if (state.feed != null) {
        val searchTemplate = state.feed.searchUrlTemplate
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = {
              Text(if (searchTemplate != null) "Search catalog or filter results" else "Filter current page")
            },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.weight(1f).testTag("opds_search_input"),
          )
          if (searchTemplate != null) {
            Button(
              onClick = {
                val target = OpdsParser.buildSearchUrl(searchTemplate, searchQuery, state.allowLoopbackHttp)
                if (target != null) {
                  urlInput = target
                  onLoadFeed(target, true)
                }
              },
              enabled = searchQuery.isNotBlank() && !state.isLoading,
              modifier = Modifier.testTag("opds_remote_search_button"),
            ) {
              Text("Search")
            }
          }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(listOf("ALL", "EPUB", "PDF", "MOBI", "AZW3", "FB2", "CBZ", "DJVU")) { fmt ->
            FilterChip(
              selected = formatFilter == fmt,
              onClick = { formatFilter = fmt },
              label = { Text(fmt) },
              modifier = Modifier.testTag("opds_fmt_${fmt.lowercase()}"),
            )
          }
        }

        if (state.feed.facetLinks.isNotEmpty()) {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.feed.facetLinks) { facet ->
              OutlinedButton(onClick = {
                urlInput = facet.href
                onLoadFeed(facet.href, true)
              }) {
                Text(if (facet.group.isNotBlank()) "${facet.group}: ${facet.title}" else facet.title)
              }
            }
          }
        }
      }

      state.error?.let { err ->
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

      if (state.isLoading) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
          Spacer(Modifier.width(10.dp))
          Text("Fetching catalog…", style = MaterialTheme.typography.bodyMedium)
        }
      } else if (state.feed != null) {
        val feed = state.feed
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            feed.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (feed.prevPageUrl != null) {
              OutlinedButton(onClick = { onLoadFeed(feed.prevPageUrl, false) }) { Text(appStrings.readerPrev) }
            }
            if (feed.nextPageUrl != null) {
              OutlinedButton(
                onClick = { onLoadFeed(feed.nextPageUrl, false) },
                modifier = Modifier.testTag("opds_next_page_button"),
              ) { Text(appStrings.readerNext) }
            }
          }
        }

        if (filteredEntries.isEmpty()) {
          Text(
            "No matching downloadable books or sub-feeds on this page.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().height(310.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(filteredEntries, key = { it.id }) { entry ->
              val alreadySaved = entry.title.trim().lowercase() in libraryBookTitles
              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      entry.title,
                      style = MaterialTheme.typography.titleSmall,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f),
                    )
                    if (alreadySaved) {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                      ) {
                        Icon(
                          Icons.Outlined.CheckCircle,
                          contentDescription = "Already in library",
                          tint = MaterialTheme.colorScheme.primary,
                          modifier = Modifier.size(16.dp),
                        )
                        Text(
                          "In Library",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.primary,
                        )
                      }
                    }
                  }
                  val subtitleParts = buildList {
                    if (entry.author.isNotBlank()) add(entry.author)
                    if (entry.language.isNotBlank()) add(entry.language.uppercase())
                    if (entry.categories.isNotEmpty()) add(entry.categories.take(2).joinToString(" • "))
                  }
                  if (subtitleParts.isNotEmpty()) {
                    Text(
                      subtitleParts.joinToString(" • "),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  if (entry.summary.isNotBlank()) {
                    Text(
                      entry.summary,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    entry.acquisitionLinks.take(3).forEach { link ->
                      val isDownloading = state.downloadingEntryId == entry.id
                      Button(
                        enabled = state.downloadingEntryId == null,
                        onClick = { onDownloadEntry(entry, link) },
                        modifier = Modifier.testTag("opds_download_${link.formatLabel.lowercase()}"),
                      ) {
                        if (isDownloading) {
                          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                          Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isDownloading) "Saving…" else link.formatLabel)
                      }
                    }
                    if (entry.acquisitionLinks.isEmpty() && entry.navigationLink != null) {
                      OutlinedButton(
                        onClick = {
                          urlInput = entry.navigationLink.href
                          onLoadFeed(entry.navigationLink.href, true)
                        },
                      ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open feed")
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
