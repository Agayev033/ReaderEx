package com.example.ui.components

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
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.data.reader.OpdsEntry
import com.example.data.reader.OpdsFeed
import com.example.data.reader.OpdsLink
import com.example.data.reader.OpdsNetworkClient

data class OpdsUiState(
  val currentUrl: String = OpdsNetworkClient.CURATED_PUBLIC_DOMAIN_FEEDS.first().second,
  val isLoading: Boolean = false,
  val feed: OpdsFeed? = null,
  val error: String? = null,
  val downloadingEntryId: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpdsCatalogSheet(
  state: OpdsUiState,
  onDismiss: () -> Unit,
  onLoadFeed: (String) -> Unit,
  onDownloadEntry: (OpdsEntry, OpdsLink) -> Unit,
) {
  var urlInput by remember(state.currentUrl) { mutableStateOf(state.currentUrl) }

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Outlined.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Text("OPDS Catalog", style = MaterialTheme.typography.titleLarge)
        }
        StatusPill(text = "HTTPS Only", isLocal = false)
      }

      Text(
        "Read-only public-domain & OPDS 1.2 feeds. Your library is never uploaded.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(OpdsNetworkClient.CURATED_PUBLIC_DOMAIN_FEEDS) { (label, url) ->
          FilterChip(
            selected = urlInput == url,
            onClick = {
              urlInput = url
              onLoadFeed(url)
            },
            label = { Text(label) },
            modifier = Modifier.testTag("opds_preset_${label.lowercase().replace(' ', '_')}"),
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
          label = { Text("OPDS 1.2 Feed URL (HTTPS)") },
          singleLine = true,
          modifier = Modifier.weight(1f).testTag("opds_url_input"),
        )
        Button(
          onClick = { onLoadFeed(urlInput.trim()) },
          enabled = urlInput.isNotBlank() && !state.isLoading,
          modifier = Modifier.testTag("opds_fetch_button"),
        ) {
          Text("Load")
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
          if (feed.nextPageUrl != null) {
            OutlinedButton(
              onClick = { onLoadFeed(feed.nextPageUrl) },
              modifier = Modifier.testTag("opds_next_page_button"),
            ) {
              Text("Next page")
            }
          }
        }

        if (feed.entries.isEmpty()) {
          Text(
            "No downloadable books or sub-feeds found on this page.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().height(320.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(feed.entries, key = { it.id }) { entry ->
              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(
                    entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (entry.author.isNotBlank()) {
                    Text(
                      entry.author,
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
                    entry.acquisitionLinks.take(2).forEach { link ->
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
                        onClick = { onLoadFeed(entry.navigationLink.href) },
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
