package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.state.LocalAppStrings
import com.example.ui.state.PendingConsentRequest

@Composable
fun ConsentDialog(
  request: PendingConsentRequest,
  onAllow: () -> Unit,
  onCancel: () -> Unit,
) {
  val appStrings = LocalAppStrings.current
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
          shape = RoundedCornerShape(14.dp),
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
        Text(appStrings.libraryCancel)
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
      .padding(horizontal = 10.dp, vertical = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    if (isLocal) {
      Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(12.dp), tint = fg)
    }
    Text(text = text, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1)
  }
}

@Composable
fun SanctuaryHeader(
  title: String,
  subtitle: String,
  modifier: Modifier = Modifier,
  trailingContent: @Composable () -> Unit = {},
) {
  val glowColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
  val secondaryGlow = MaterialTheme.colorScheme.secondary.copy(alpha = 0.06f)
  Row(
    modifier = modifier
      .fillMaxWidth()
      .drawBehind {
        drawCircle(
          brush = Brush.radialGradient(
            colors = listOf(glowColor, Color.Transparent),
            center = Offset(size.width * 0.14f, size.height * 0.35f),
            radius = size.maxDimension * 0.55f,
          ),
          radius = size.maxDimension * 0.55f,
          center = Offset(size.width * 0.14f, size.height * 0.35f),
        )
        drawCircle(
          brush = Brush.radialGradient(
            colors = listOf(secondaryGlow, Color.Transparent),
            center = Offset(size.width * 0.88f, size.height * 0.25f),
            radius = size.maxDimension * 0.42f,
          ),
          radius = size.maxDimension * 0.42f,
          center = Offset(size.width * 0.88f, size.height * 0.25f),
        )
      }
      .padding(top = 8.dp, bottom = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.displayLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (subtitle.isNotBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    trailingContent()
  }
}

@Composable
fun ComfortActionPill(
  label: String,
  icon: ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  highlighted: Boolean = false,
) {
  Surface(
    color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
    shape = RoundedCornerShape(999.dp),
    border = BorderStroke(
      1.dp,
      if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
      else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
    ),
    modifier = modifier
      .height(48.dp)
      .clip(RoundedCornerShape(999.dp))
      .clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
      Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
  }
}

@Composable
fun ComfortSectionCard(
  modifier: Modifier = Modifier,
  containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
  content: @Composable ColumnScope.() -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = containerColor),
    shape = RoundedCornerShape(22.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
      content = content,
    )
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
  val darkerSpine = Color(
    red = (baseColor.red * 0.72f).coerceIn(0f, 1f),
    green = (baseColor.green * 0.72f).coerceIn(0f, 1f),
    blue = (baseColor.blue * 0.72f).coerceIn(0f, 1f),
    alpha = 1f,
  )
  val initials = title.split(" ")
    .filter { it.isNotBlank() }
    .take(2)
    .joinToString("") { it.first().uppercase() }
    .ifBlank { "BK" }

  Box(
    modifier = modifier
      .clip(RoundedCornerShape(12.dp))
      .background(
        Brush.linearGradient(
          colors = listOf(baseColor, darkerSpine),
        )
      ),
    contentAlignment = Alignment.Center,
  ) {
    // Tactile spine crease & page-edge detail
    Row(modifier = Modifier.fillMaxSize()) {
      Box(
        modifier = Modifier
          .width(6.dp)
          .fillMaxHeight()
          .background(Color.Black.copy(alpha = 0.16f)),
      )
      Box(
        modifier = Modifier
          .width(1.dp)
          .fillMaxHeight()
          .background(Color.White.copy(alpha = 0.22f)),
      )
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(6.dp)) {
      Text(
        text = initials,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        color = Color(0xFFFBF8F3),
      )
      Spacer(Modifier.height(4.dp))
      Surface(
        color = Color.Black.copy(alpha = 0.24f),
        shape = RoundedCornerShape(6.dp),
      ) {
        Text(
          text = format,
          style = MaterialTheme.typography.labelSmall,
          color = Color(0xFFFBF8F3),
          modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
      }
    }
  }
}
