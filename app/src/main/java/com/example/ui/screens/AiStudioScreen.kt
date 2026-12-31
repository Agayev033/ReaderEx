package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.SpoilerMode
import com.example.data.db.AiProviderEntity
import com.example.data.db.BookEntity
import com.example.data.db.ChatMessageEntity
import com.example.ui.components.ComfortSectionCard
import com.example.ui.components.SanctuaryHeader
import com.example.ui.components.StatusPill
import com.example.ui.state.LocalAppStrings

@Composable
fun AiStudioScreen(
  books: List<BookEntity>,
  selectedBookId: String?,
  providers: List<AiProviderEntity>,
  spoilerMode: SpoilerMode,
  messages: List<ChatMessageEntity>,
  isBusy: Boolean,
  error: String?,
  prefillPrompt: String = "",
  onPrefillConsumed: () -> Unit = {},
  onSelectBook: (String) -> Unit,
  onSelectSpoilerMode: (SpoilerMode) -> Unit,
  onAsk: (question: String, provider: AiProviderEntity?) -> Unit,
  onClearChat: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val appStrings = LocalAppStrings.current
  var prompt by remember { mutableStateOf("") }
  LaunchedEffect(prefillPrompt) {
    if (prefillPrompt.isNotBlank()) {
      prompt = prefillPrompt
      onPrefillConsumed()
    }
  }
  val aiProviders = remember(providers) { providers.filter { it.kind == "AI_CHAT" } }
  var selectedProviderId by remember { mutableStateOf("local_rag_only") }
  val activeProvider = aiProviders.firstOrNull { it.id == selectedProviderId }
  val selectedBook = books.firstOrNull { it.id == selectedBookId } ?: books.firstOrNull()

  val quickPrompts = remember(appStrings) {
    listOf(
      appStrings.aiPromptSummarize,
      appStrings.aiPromptExplain,
      appStrings.aiPromptCharacters,
      appStrings.aiPromptQuiz,
      appStrings.aiPromptVocab,
    )
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .widthIn(max = 820.dp),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      SanctuaryHeader(
        title = appStrings.aiStudioTitle,
        subtitle = appStrings.aiStudioSubtitle,
        trailingContent = {
          if (selectedBook != null && messages.isNotEmpty()) {
            IconButton(onClick = { onClearChat(selectedBook.id) }, modifier = Modifier.testTag("ai_clear_chat_button")) {
              Icon(Icons.Outlined.DeleteOutline, contentDescription = appStrings.settingsClearLogs)
            }
          }
        },
      )

      if (books.isNotEmpty()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(books, key = { it.id }) { b ->
            FilterChip(
              selected = b.id == selectedBook?.id,
              onClick = { onSelectBook(b.id) },
              label = { Text(b.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
          }
        }
      }

      LazyRow(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        item {
          Text(appStrings.aiSpoilers, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 2.dp))
        }
        items(SpoilerMode.entries) { mode ->
          FilterChip(
            selected = spoilerMode == mode,
            onClick = { onSelectSpoilerMode(mode) },
            label = { Text(mode.label) },
            modifier = Modifier.testTag("spoiler_mode_${mode.name.lowercase()}"),
          )
        }
      }

      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
          FilterChip(
            selected = selectedProviderId == "local_rag_only",
            onClick = { selectedProviderId = "local_rag_only" },
            label = { Text(appStrings.aiOnDeviceRag) },
            modifier = Modifier.testTag("provider_local_rag_chip"),
          )
        }
        items(aiProviders, key = { it.id }) { p ->
          FilterChip(
            selected = selectedProviderId == p.id,
            onClick = { selectedProviderId = p.id },
            label = { Text(p.displayName) },
          )
        }
      }
    }

    if (isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

    error?.let {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp).fillMaxWidth(),
      ) {
        Text(it, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
      }
    }

    LazyColumn(
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (messages.isEmpty()) {
        item {
          ComfortSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Text(appStrings.aiTryPrompt, style = MaterialTheme.typography.titleMedium)
            }
            Text(
              "${appStrings.aiStudioSubtitle} (${spoilerMode.label})",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              items(quickPrompts) { qp ->
                FilterChip(
                  selected = false,
                  onClick = {
                    prompt = qp
                    onAsk(qp, activeProvider)
                  },
                  label = { Text(qp) },
                )
              }
            }
          }
        }
      } else {
        items(messages, key = { it.id }) { msg ->
          val isUser = msg.role == "user"
          Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart,
          ) {
            Card(
              colors = CardDefaults.cardColors(
                containerColor = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
              ),
              shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 6.dp,
                bottomEnd = if (isUser) 6.dp else 18.dp,
              ),
              border = BorderStroke(
                1.dp,
                if (isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
              ),
              modifier = Modifier.widthIn(max = 580.dp).fillMaxWidth(0.92f),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(if (isUser) appStrings.aiYou else msg.providerLabel, style = MaterialTheme.typography.labelLarge)
                  if (!isUser) {
                    StatusPill(
                      text = msg.spoilerMode.replace('_', ' '),
                      isLocal = msg.providerLabel.contains("RAG", ignoreCase = true) || msg.providerLabel.contains("Local", ignoreCase = true),
                    )
                  }
                }
                Text(msg.content, style = MaterialTheme.typography.bodyMedium)
                if (msg.citationsSummary.isNotBlank()) {
                  Text(
                    "${appStrings.aiVerifiedSources}: ${msg.citationsSummary}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
              }
            }
          }
        }
      }
    }

    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
      tonalElevation = 2.dp,
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedTextField(
          value = prompt,
          onValueChange = { prompt = it },
          placeholder = {
            Text(
              if (selectedBook == null) appStrings.aiImportFirst else "${appStrings.aiAskPlaceholder} (${selectedBook.title})",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
          singleLine = true,
          shape = RoundedCornerShape(24.dp),
          modifier = Modifier.weight(1f).testTag("ai_prompt_input"),
        )
        Spacer(Modifier.width(8.dp))
        Surface(
          color = if (prompt.isNotBlank() && selectedBook != null && !isBusy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
          shape = RoundedCornerShape(999.dp),
        ) {
          IconButton(
            enabled = prompt.isNotBlank() && selectedBook != null && !isBusy,
            onClick = {
              onAsk(prompt, activeProvider)
              prompt = ""
            },
            modifier = Modifier.testTag("ai_send_button"),
          ) {
            Icon(
              Icons.AutoMirrored.Rounded.Send,
              contentDescription = appStrings.aiAskPlaceholder,
              tint = if (prompt.isNotBlank() && selectedBook != null && !isBusy) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
