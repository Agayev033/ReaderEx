package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.repository.DefaultDictionary
import com.example.data.repository.DefaultDictionaryCatalog
import com.example.ui.state.AppLanguageCatalog
import com.example.ui.state.LocalAppStrings

@Composable
fun DownloadableDictionariesSection(
  preferredLangCode: String,
  downloadingDictionaryId: String?,
  onDownloadDictionary: (DefaultDictionary) -> Unit,
  onDownloadCustomUrl: (url: String, sourceLang: String, targetLang: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val appStrings = LocalAppStrings.current
  var selectedFilter by remember(preferredLangCode) {
    val resolved = AppLanguageCatalog.resolveEffectiveCode(preferredLangCode)
    mutableStateOf(if (resolved in listOf("tr", "az", "ru", "en")) resolved else "essential")
  }
  var showAllDicts by remember { mutableStateOf(false) }
  var showCustomUrlDialog by remember { mutableStateOf(false) }

  val filterOptions = remember(appStrings.code) {
    listOf(
      "essential" to appStrings.ankiEssential,
      "all" to "${appStrings.ankiAll} (${DefaultDictionaryCatalog.defaultDictionaries.size})",
    ) + AppLanguageCatalog.languages.map { it.code to "${it.code.uppercase()} ${it.nativeName}" }
  }

  val matchingDicts = remember(selectedFilter) { DefaultDictionaryCatalog.forLanguage(selectedFilter) }
  val visibleDicts = remember(matchingDicts, showAllDicts) {
    if (showAllDicts) matchingDicts else matchingDicts.take(6)
  }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    shape = RoundedCornerShape(22.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    modifier = modifier.fillMaxWidth().testTag("dictionary_online_store_card"),
  ) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          "${appStrings.dictOfflineTitle} • Online",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          "Wiktionary TSV, Webster's JSON, Yomitan .zip (${DefaultDictionaryCatalog.defaultDictionaries.size} packs)",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(filterOptions, key = { it.first }) { (code, label) ->
          FilterChip(
            selected = selectedFilter == code,
            onClick = {
              selectedFilter = code
              showAllDicts = false
            },
            label = { Text(label) },
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.testTag("dict_filter_$code"),
          )
        }
      }

      visibleDicts.forEach { dict ->
        val isBusy = downloadingDictionaryId == dict.id
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainer,
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  if (dict.sourceLang == dict.targetLang) dict.sourceLang.uppercase()
                  else "${dict.sourceLang.uppercase()}→${dict.targetLang.uppercase()}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.Bold,
                )
                if (dict.essential) {
                  Text(
                    appStrings.ankiEssential.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold,
                  )
                }
                Text(
                  "${dict.formatLabel} • ${dict.entryCountEstimate}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Text(dict.title, style = MaterialTheme.typography.titleSmall)
              Text(
                "${dict.subtitle} (${dict.sourceRepo})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Button(
              onClick = { onDownloadDictionary(dict) },
              enabled = downloadingDictionaryId == null,
              shape = RoundedCornerShape(14.dp),
              modifier = Modifier.testTag("download_dict_${dict.id}"),
            ) {
              if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
              } else {
                Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text(appStrings.ankiGet)
              }
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (matchingDicts.size > 6) {
          OutlinedButton(
            onClick = { showAllDicts = !showAllDicts },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.weight(1f).testTag("dict_toggle_show_all"),
          ) {
            Text(
              if (showAllDicts) appStrings.ankiShowFewer
              else "${appStrings.ankiShowAll} (${matchingDicts.size})",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        AssistChip(
          onClick = { showCustomUrlDialog = true },
          enabled = downloadingDictionaryId == null,
          leadingIcon = { Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(18.dp)) },
          label = { Text(appStrings.ankiCustomUrl, maxLines = 1, overflow = TextOverflow.Ellipsis) },
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.testTag("dict_custom_url_button"),
        )
      }
    }
  }

  if (showCustomUrlDialog) {
    var url by remember { mutableStateOf("") }
    var srcLang by remember { mutableStateOf("tr") }
    var tgtLang by remember { mutableStateOf("en") }
    AlertDialog(
      onDismissRequest = { showCustomUrlDialog = false },
      title = { Text("${appStrings.dictOfflineTitle} • ${appStrings.ankiCustomUrl}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            "HTTPS .zip (Yomitan/Yomichan), .tsv, .json",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("https://... (.zip, .tsv, .json)") },
            shape = RoundedCornerShape(14.dp),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("dict_custom_url_input"),
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = srcLang,
              onValueChange = { srcLang = it.take(8) },
              label = { Text(appStrings.translatorFrom) },
              shape = RoundedCornerShape(14.dp),
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = tgtLang,
              onValueChange = { tgtLang = it.take(8) },
              label = { Text(appStrings.translatorTo) },
              shape = RoundedCornerShape(14.dp),
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
          }
        }
      },
      confirmButton = {
        Button(
          enabled = url.trim().startsWith("https://"),
          onClick = {
            onDownloadCustomUrl(url.trim(), srcLang.trim().ifBlank { "en" }, tgtLang.trim().ifBlank { "tr" })
            showCustomUrlDialog = false
          },
          modifier = Modifier.testTag("dict_custom_url_confirm"),
        ) { Text(appStrings.settingsGgufDownload) }
      },
      dismissButton = {
        TextButton(onClick = { showCustomUrlDialog = false }) { Text(appStrings.libraryCancel) }
      },
    )
  }
}
