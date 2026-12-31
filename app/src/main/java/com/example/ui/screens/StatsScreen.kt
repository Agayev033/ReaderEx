package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.AnnotationEntity
import com.example.data.db.BookEntity
import com.example.data.db.ReadingSessionEntity
import com.example.data.db.VocabEntity
import com.example.data.repository.ReadingStatsCalculator
import com.example.ui.components.ComfortSectionCard
import com.example.ui.components.SanctuaryHeader
import com.example.ui.state.LocalAppStrings

@Composable
fun StatsScreen(
  books: List<BookEntity>,
  annotations: List<AnnotationEntity>,
  vocab: List<VocabEntity>,
  sessions: List<ReadingSessionEntity>,
  modifier: Modifier = Modifier,
) {
  val appStrings = LocalAppStrings.current
  val snapshot = remember(books, sessions) { ReadingStatsCalculator.compute(books, sessions) }
  val masteredVocab = remember(vocab) { vocab.count { it.repetitions >= 3 } }
  val primaryColor = MaterialTheme.colorScheme.primary
  val secondaryColor = MaterialTheme.colorScheme.secondary
  val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh

  Box(modifier = modifier.fillMaxSize()) {
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .widthIn(max = 820.dp)
        .align(Alignment.TopCenter),
      contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        SanctuaryHeader(
          title = appStrings.statsTitle,
          subtitle = appStrings.statsSubtitle,
        )
      }

      item {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          MetricCard(
            label = appStrings.statsStreak,
            value = "${snapshot.currentStreakDays}d",
            subtitle = "${snapshot.activeDaysLast7}/7 ${appStrings.statsActiveDays}",
            icon = Icons.Outlined.LocalFireDepartment,
            tint = secondaryColor,
            modifier = Modifier.weight(1f).testTag("stats_streak_card"),
          )
          MetricCard(
            label = appStrings.statsReadingTime,
            value = "${snapshot.totalReadingMinutes}m",
            subtitle = "~${snapshot.estimatedWordsPerMinute} ${appStrings.statsWpmPace}",
            icon = Icons.Outlined.Schedule,
            tint = primaryColor,
            modifier = Modifier.weight(1f).testTag("stats_time_card"),
          )
        }
      }

      item {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          MetricCard(
            label = appStrings.statsBooksFinished,
            value = "${snapshot.finishedBooks}/${snapshot.totalBooks}",
            subtitle = "${snapshot.totalWords / 1000}k ${appStrings.statsWordsIndexed}",
            icon = Icons.Outlined.AutoStories,
            tint = primaryColor,
            modifier = Modifier.weight(1f),
          )
          MetricCard(
            label = appStrings.statsHighlights,
            value = "${annotations.size}",
            subtitle = "$masteredVocab/${vocab.size} ${appStrings.statsVocabMastered}",
            icon = Icons.Outlined.BookmarkBorder,
            tint = secondaryColor,
            modifier = Modifier.weight(1f),
          )
        }
      }

      item {
        ComfortSectionCard(modifier = Modifier.testTag("stats_weekly_chart_card")) {
          Text(appStrings.statsWeeklyActivity, style = MaterialTheme.typography.titleMedium)
          Spacer(Modifier.height(6.dp))
          Canvas(modifier = Modifier.fillMaxWidth().height(152.dp)) {
            val maxVal = (snapshot.last7Days.maxOfOrNull { it.seconds } ?: 0L).coerceAtLeast(60L).toFloat()
            val gap = 14.dp.toPx()
            val barWidth = (size.width - gap * 6) / 7f
            snapshot.last7Days.forEachIndexed { idx, point ->
              val x = idx * (barWidth + gap)
              drawRoundRect(
                color = trackColor,
                topLeft = Offset(x, 0f),
                size = Size(barWidth, size.height),
                cornerRadius = CornerRadius(14f, 14f),
              )
              val barH = (point.seconds.toFloat() / maxVal) * size.height
              if (barH > 2f) {
                drawRoundRect(
                  color = primaryColor,
                  topLeft = Offset(x, size.height - barH),
                  size = Size(barWidth, barH),
                  cornerRadius = CornerRadius(14f, 14f),
                )
              }
            }
          }
          Spacer(Modifier.height(4.dp))
          Row(modifier = Modifier.fillMaxWidth()) {
            snapshot.last7Days.forEach { point ->
              Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                  point.label,
                  style = MaterialTheme.typography.labelSmall,
                  textAlign = TextAlign.Center,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val mins = point.seconds / 60L
                Text(
                  if (mins > 0L) "${mins}m" else if (point.seconds > 0L) "<1m" else "—",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = if (point.seconds > 0L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
          Spacer(Modifier.height(2.dp))
          Text(
            if (sessions.isEmpty()) appStrings.statsOpenBookPrompt
            else "${appStrings.statsLoggedSessions}: ${sessions.size}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (snapshot.bookSummaries.isNotEmpty()) {
        item {
          Text(appStrings.statsPerBook, style = MaterialTheme.typography.titleMedium)
        }
        items(snapshot.bookSummaries, key = { it.bookId }) { item ->
          Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth().testTag("stats_book_row_${item.bookId}"),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  item.title,
                  style = MaterialTheme.typography.titleSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                Text(
                  if (item.isFinished) appStrings.statsFinished else "${item.progressPercent}%",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              LinearProgressIndicator(
                progress = { item.progressFraction },
                modifier = Modifier
                  .fillMaxWidth()
                  .height(6.dp)
                  .clip(RoundedCornerShape(999.dp)),
              )
              val etaLabel = when {
                item.isFinished -> appStrings.statsFinished
                item.estimatedRemainingMinutes != null -> {
                  val m = item.estimatedRemainingMinutes
                  if (m >= 60L) "~${m / 60L}h ${m % 60L}m" else "~${m}m"
                }
                else -> item.format
              }
              Text(
                "${item.readingMinutes}m • $etaLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun MetricCard(
  label: String,
  value: String,
  subtitle: String,
  icon: ImageVector,
  tint: Color,
  modifier: Modifier = Modifier,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    shape = RoundedCornerShape(22.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.12f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Text(
          label,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
      Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}
