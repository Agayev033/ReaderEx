package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.db.NotebookEntity
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class InkPoint(val x: Float, val y: Float)

data class InkStroke(
  val colorHex: String = "#1E4D45",
  val strokeWidthDp: Float = 3.5f,
  val points: List<InkPoint> = emptyList(),
)

object InkSerializer {
  fun encode(strokes: List<InkStroke>): String {
    val arr = JSONArray()
    strokes.forEach { stroke ->
      val ptsArr = JSONArray()
      stroke.points.forEach { p ->
        ptsArr.put(JSONArray().put(p.x.toDouble()).put(p.y.toDouble()))
      }
      arr.put(
        JSONObject().apply {
          put("c", stroke.colorHex)
          put("w", stroke.strokeWidthDp.toDouble())
          put("p", ptsArr)
        }
      )
    }
    return arr.toString()
  }

  fun decode(json: String): List<InkStroke> {
    if (json.isBlank()) return emptyList()
    return runCatching {
      val arr = JSONArray(json)
      buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val ptsArr = obj.optJSONArray("p") ?: continue
          val pts = buildList {
            for (j in 0 until ptsArr.length()) {
              val pair = ptsArr.optJSONArray(j) ?: continue
              if (pair.length() >= 2) {
                add(
                  InkPoint(
                    pair.optDouble(0, 0.0).toFloat().coerceIn(0f, 1f),
                    pair.optDouble(1, 0.0).toFloat().coerceIn(0f, 1f),
                  )
                )
              }
            }
          }
          if (pts.isNotEmpty()) {
            add(
              InkStroke(
                colorHex = obj.optString("c", "#1E4D45"),
                strokeWidthDp = obj.optDouble("w", 3.5).toFloat().coerceIn(1f, 16f),
                points = pts,
              )
            )
          }
        }
      }
    }.getOrDefault(emptyList())
  }
}

@Composable
fun StylusInkCanvas(
  strokes: List<InkStroke>,
  penColorHex: String,
  strokeWidthDp: Float,
  onStrokeComplete: (InkStroke) -> Unit,
  modifier: Modifier = Modifier,
) {
  var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
  val activePoints = remember { mutableStateListOf<InkPoint>() }

  Box(
    modifier = modifier
      .clip(RoundedCornerShape(14.dp))
      .background(MaterialTheme.colorScheme.surfaceContainerLowest)
      .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
      .onSizeChanged { canvasSize = IntSize(it.width.coerceAtLeast(1), it.height.coerceAtLeast(1)) }
      .pointerInput(penColorHex, strokeWidthDp) {
        detectDragGestures(
          onDragStart = { offset ->
            activePoints.clear()
            activePoints.add(
              InkPoint(
                (offset.x / canvasSize.width).coerceIn(0f, 1f),
                (offset.y / canvasSize.height).coerceIn(0f, 1f),
              )
            )
          },
          onDrag = { change, _ ->
            change.consume()
            val pos = change.position
            activePoints.add(
              InkPoint(
                (pos.x / canvasSize.width).coerceIn(0f, 1f),
                (pos.y / canvasSize.height).coerceIn(0f, 1f),
              )
            )
          },
          onDragEnd = {
            if (activePoints.isNotEmpty()) {
              onStrokeComplete(InkStroke(penColorHex, strokeWidthDp, activePoints.toList()))
            }
            activePoints.clear()
          },
          onDragCancel = { activePoints.clear() },
        )
      }
      .testTag("stylus_ink_canvas"),
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      // Faint notebook ruling lines
      val lineGap = 32.dp.toPx()
      var y = lineGap
      while (y < size.height) {
        drawLine(
          color = Color(0x18888888),
          start = Offset(0f, y),
          end = Offset(size.width, y),
          strokeWidth = 1.dp.toPx(),
        )
        y += lineGap
      }

      fun drawStroke(pts: List<InkPoint>, hex: String, widthDp: Float) {
        if (pts.isEmpty()) return
        val color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color(0xFF1E4D45))
        if (pts.size == 1) {
          drawCircle(
            color = color,
            radius = widthDp.dp.toPx() / 2f,
            center = Offset(pts[0].x * size.width, pts[0].y * size.height),
          )
          return
        }
        val path = Path().apply {
          moveTo(pts[0].x * size.width, pts[0].y * size.height)
          for (i in 1 until pts.size) {
            lineTo(pts[i].x * size.width, pts[i].y * size.height)
          }
        }
        drawPath(
          path = path,
          color = color,
          style = Stroke(
            width = widthDp.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
          ),
        )
      }

      strokes.forEach { s -> drawStroke(s.points, s.colorHex, s.strokeWidthDp) }
      if (activePoints.isNotEmpty()) {
        drawStroke(activePoints, penColorHex, strokeWidthDp)
      }
    }
  }
}

/**
 * Rich auto-saving Notebook & Stylus Ink sheet usable both per-book inside the Reader
 * and across the entire library in the Knowledge Hub.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotebookEditorSheet(
  initialNotebook: NotebookEntity?,
  bookId: String?,
  bookTitle: String,
  onAutoSave: (NotebookEntity) -> Unit,
  onDeleteNotebook: (String) -> Unit = {},
  onDismiss: () -> Unit,
) {
  val appStrings = com.example.ui.state.LocalAppStrings.current
  val stableId = remember(initialNotebook?.id) { initialNotebook?.id ?: UUID.randomUUID().toString() }
  val createdAt = remember(initialNotebook?.id) { initialNotebook?.createdAtMs ?: System.currentTimeMillis() }
  var title by remember(stableId) {
    mutableStateOf(
      initialNotebook?.title?.takeIf { it.isNotBlank() }
        ?: if (bookTitle.isNotBlank()) "$bookTitle — Notes" else "Reading Notebook"
    )
  }
  var markdown by remember(stableId) { mutableStateOf(initialNotebook?.markdownContent.orEmpty()) }
  var strokes by remember(stableId) { mutableStateOf(InkSerializer.decode(initialNotebook?.inkStrokesJson.orEmpty())) }
  var useInkMode by remember { mutableStateOf(false) }
  var penColorHex by remember { mutableStateOf("#1E4D45") }
  var penWidthDp by remember { mutableFloatStateOf(3.5f) }
  var saveStatus by remember { mutableStateOf("Auto-save active") }

  // Auto-save debounced to Room whenever title, markdown, or ink strokes change
  LaunchedEffect(title, markdown, strokes) {
    if (markdown.isBlank() && strokes.isEmpty() && initialNotebook == null) return@LaunchedEffect
    saveStatus = "Saving…"
    delay(550)
    onAutoSave(
      NotebookEntity(
        id = stableId,
        bookId = bookId ?: initialNotebook?.bookId,
        title = title.trim().ifBlank { "Untitled Notebook" }.take(120),
        markdownContent = markdown,
        inkStrokesJson = InkSerializer.encode(strokes),
        createdAtMs = createdAt,
        updatedAtMs = System.currentTimeMillis(),
      )
    )
    saveStatus = "Saved automatically"
  }

  val inkColors = listOf("#1E4D45", "#1E1C18", "#B85D3B", "#2F5D8C", "#8C3B6E")

  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(appStrings.notebooksTab, style = MaterialTheme.typography.titleLarge)
          Text(saveStatus, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        if (initialNotebook != null) {
          IconButton(onClick = { onDeleteNotebook(stableId); onDismiss() }, modifier = Modifier.testTag("notebook_delete_button")) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = appStrings.libraryRemoveBtn)
          }
        }
      }

      OutlinedTextField(
        value = title,
        onValueChange = { title = it },
        label = { Text("Notebook Title") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("notebook_title_input"),
      )

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
          selected = !useInkMode,
          onClick = { useInkMode = false },
          leadingIcon = { Icon(Icons.Outlined.EditNote, contentDescription = null, modifier = Modifier.size(18.dp)) },
          label = { Text("Markdown Notes") },
          modifier = Modifier.testTag("notebook_mode_text"),
        )
        FilterChip(
          selected = useInkMode,
          onClick = { useInkMode = true },
          leadingIcon = { Icon(Icons.Outlined.Draw, contentDescription = null, modifier = Modifier.size(18.dp)) },
          label = { Text("Stylus Ink Pad (${strokes.size})") },
          modifier = Modifier.testTag("notebook_mode_ink"),
        )
      }

      if (!useInkMode) {
        OutlinedTextField(
          value = markdown,
          onValueChange = { markdown = it },
          placeholder = { Text("Write Markdown thoughts, character trees, chapter outlines…") },
          minLines = 7,
          maxLines = 11,
          modifier = Modifier.fillMaxWidth().testTag("notebook_markdown_input"),
        )
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            inkColors.forEach { hex ->
              val c = Color(android.graphics.Color.parseColor(hex))
              Box(
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .size(28.dp)
                  .clip(CircleShape)
                  .background(c)
                  .border(
                    width = if (penColorHex == hex) 3.dp else 1.dp,
                    color = if (penColorHex == hex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape,
                  )
                  .clickable { penColorHex = hex },
              )
            }
          }
          Row {
            IconButton(
              onClick = { if (strokes.isNotEmpty()) strokes = strokes.dropLast(1) },
              enabled = strokes.isNotEmpty(),
              modifier = Modifier.testTag("notebook_ink_undo"),
            ) {
              Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo ink stroke")
            }
            OutlinedButton(
              onClick = { strokes = emptyList() },
              enabled = strokes.isNotEmpty(),
              modifier = Modifier.testTag("notebook_ink_clear"),
            ) {
              Text(appStrings.dictClear)
            }
          }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Stroke", style = MaterialTheme.typography.labelMedium)
          Slider(
            value = penWidthDp,
            onValueChange = { penWidthDp = it },
            valueRange = 2f..10f,
            modifier = Modifier.weight(1f),
          )
        }
        StylusInkCanvas(
          strokes = strokes,
          penColorHex = penColorHex,
          strokeWidthDp = penWidthDp,
          onStrokeComplete = { strokes = strokes + it },
          modifier = Modifier.fillMaxWidth().height(250.dp),
        )
      }
      Spacer(Modifier.height(10.dp))
    }
  }
}
