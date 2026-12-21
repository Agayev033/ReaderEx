package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.AnnotationEntity
import com.example.data.db.BookEntity
import com.example.data.db.ReadingSessionEntity
import com.example.data.db.VocabEntity
import com.example.data.repository.ReadingStatsCalculator

@Composable
fun StatsScreen(
  books: List<BookEntity>,
  annotations: List<AnnotationEntity>,
  vocab: List<VocabEntity>,
  sessions: List<ReadingSessionEntity>,
  modifier: Modifier = Modifier,
) {
  val snapshot = remember(books, sessions) { ReadingStatsCalculator.compute(books, sessions) }
  val masteredVocab = remember(vocab) { vocab.count { it.repetitions >= 3 } }
  val primaryColor = MaterialTheme.colorScheme.primary
  val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh

  LazyColumn(
    modifier = modifier.fillMaxSize().widthIn(max = 760.dp),
    contentPadding = PaddingValues(20.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Text("Statistics", style = MaterialTheme.typography.displayLarge)
      Text(
        "Computed strictly on-device from your real reading activity.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetricCard(
          label = "Streak",
          value = "${snapshot.currentStreakDays}d",
          subtitle = "${snapshot.activeDaysLast7}/7 active days",
          modifier = Modifier.weight(1f).testTag("stats_streak_card"),
        )
        MetricCard(
          label = "Reading Time",
          value = "${snapshot.totalReadingMinutes}m",
          subtitle = "~${snapshot.estimatedWordsPerMinute} wpm pace",
          modifier = Modifier.weight(1f).testTag("stats_time_card"),
        )
      }
    }
    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetricCard(
          label = "Books Finished",
          value = "${snapshot.finishedBooks}/${snapshot.totalBooks}",
          subtitle = "${snapshot.totalWords / 1000}k words indexed",
          modifier = Modifier.weight(1f),
        )
        MetricCard(
          label = "Highlights",
          value = "${annotations.size}",
          subtitle = "$masteredVocab/${vocab.size} vocab mastered",
          modifier = Modifier.weight(1f),
        )
      }
    }

    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().testTag("stats_weekly_chart_card"),
      ) {
        Column(modifier = Modifier.padding(18.dp)) {
          Text("Last 7 Days Reading Activity", style = MaterialTheme.typography.titleMedium)
          Spacer(Modifier.height(14.dp))
          Canvas(modifier = Modifier.fillMaxWidth().height(140.dp)) {
            val maxVal = (snapshot.last7Days.maxOfOrNull { it.seconds } ?: 0L).coerceAtLeast(60L).toFloat()
            val gap = 14.dp.toPx()
            val barWidth = (size.width - gap * 6) / 7f
            snapshot.last7Days.forEachIndexed { idx, point ->
              val x = idx * (barWidth + gap)
              drawRoundRect(
                color = trackColor,
                topLeft = Offset(x, 0f),
                size = Size(barWidth, size.height),
                cornerRadius = CornerRadius(10f, 10f),
              )
              val barH = (point.seconds.toFloat() / maxVal) * size.height
              if (barH > 2f) {
                drawRoundRect(
                  color = primaryColor,
                  topLeft = Offset(x, size.height - barH),
                  size = Size(barWidth, barH),
                  cornerRadius = CornerRadius(10f, 10f),
                )
              }
            }
          }
          Spacer(Modifier.height(8.dp))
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
                  style = MaterialTheme.typography.labelSmall,
                  color = if (point.seconds > 0L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
          Spacer(Modifier.height(8.dp))
          Text(
            if (sessions.isEmpty()) "Open a book to start logging real reading sessions."
            else "Total logged sessions: ${sessions.size}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    if (snapshot.bookSummaries.isNotEmpty()) {
      item {
        Text("Per-Book Progress & Pace", style = MaterialTheme.typography.titleMedium)
      }
      items(snapshot.bookSummaries, key = { it.bookId }) { item ->
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.fillMaxWidth().testTag("stats_book_row_${item.bookId}"),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                if (item.isFinished) "Finished" else "${item.progressPercent}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            LinearProgressIndicator(
              progress = { item.progressFraction },
              modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
            )
            val etaLabel = when {
              item.isFinished -> "Completed"
              item.estimatedRemainingMinutes != null -> {
                val m = item.estimatedRemainingMinutes
                if (m >= 60L) "~${m / 60L}h ${m % 60L}m left" else "~${m}m left"
              }
              else -> "${item.format} book"
            }
            Text(
              "${item.readingMinutes}m read • $etaLabel",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
  modifier: Modifier = Modifier,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    shape = RoundedCornerShape(18.dp),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
      Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
