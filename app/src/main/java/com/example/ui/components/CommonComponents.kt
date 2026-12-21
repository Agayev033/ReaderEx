package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.state.PendingConsentRequest

@Composable
fun ConsentDialog(
  request: PendingConsentRequest,
  onAllow: () -> Unit,
  onCancel: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onCancel,
    icon = {
      Icon(Icons.Outlined.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
    },
    title = { Text(stringResource(R.string.consent_title)) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          "This action sends selected text outside your device. No data is transmitted without your approval.",
          style = MaterialTheme.typography.bodyMedium,
        )
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Provider: ${request.provider.displayName}", style = MaterialTheme.typography.labelLarge)
            Text("Task: ${request.task}", style = MaterialTheme.typography.bodyMedium)
            Text("Payload: ~${request.byteCount} bytes", style = MaterialTheme.typography.labelSmall)
          }
        }
        Text(
          request.previewText,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 4,
          overflow = TextOverflow.Ellipsis,
        )
      }
    },
    confirmButton = {
      Button(onClick = onAllow, modifier = Modifier.testTag("consent_allow_button")) {
        Text(stringResource(R.string.consent_allow))
      }
    },
    dismissButton = {
      TextButton(onClick = onCancel, modifier = Modifier.testTag("consent_cancel_button")) {
        Text(stringResource(R.string.consent_cancel))
      }
    },
  )
}

@Composable
fun StatusPill(
  text: String,
  isLocal: Boolean,
  modifier: Modifier = Modifier,
) {
  val bg = if (isLocal) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
  val fg = if (isLocal) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
  Row(
    modifier = modifier
      .clip(RoundedCornerShape(999.dp))
      .background(bg)
      .padding(horizontal = 10.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    if (isLocal) {
      Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(13.dp), tint = fg)
    }
    Text(text = text, style = MaterialTheme.typography.labelMedium, color = fg)
  }
}

@Composable
fun BookCoverCardArt(
  title: String,
  format: String,
  accentHex: String,
  modifier: Modifier = Modifier,
) {
  val baseColor = runCatching { Color(android.graphics.Color.parseColor(accentHex)) }
    .getOrDefault(MaterialTheme.colorScheme.primary)
  val initials = title.split(" ")
    .filter { it.isNotBlank() }
    .take(2)
    .joinToString("") { it.first().uppercase() }
    .ifBlank { "BK" }

  Box(
    modifier = modifier
      .clip(RoundedCornerShape(10.dp))
      .background(baseColor),
    contentAlignment = Alignment.Center,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(6.dp)) {
      Text(
        text = initials,
        style = MaterialTheme.typography.titleLarge,
        color = Color(0xFFFBF8F3),
      )
      Spacer(Modifier.height(4.dp))
      Text(
        text = format,
        style = MaterialTheme.typography.labelSmall,
        color = Color(0xFFFBF8F3).copy(alpha = 0.8f),
      )
    }
  }
}
