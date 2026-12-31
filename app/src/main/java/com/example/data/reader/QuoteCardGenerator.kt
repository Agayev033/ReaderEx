package com.example.data.reader

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.ui.state.ReaderAppearance
import java.io.File
import java.io.FileOutputStream

/** Renders a stylized, shareable PNG quote card using the reader's active color appearance. */
object QuoteCardGenerator {
  private const val WIDTH = 1080
  private const val HEIGHT = 1350
  private const val PADDING = 96
  private const val MAX_QUOTE_CHARS = 900

  fun shareQuoteCardImage(
    context: Context,
    quote: String,
    bookTitle: String,
    author: String,
    chapterTitle: String,
    appearance: ReaderAppearance,
  ): Result<Intent> = runCatching {
    require(quote.isNotBlank()) { "Quote is empty." }
    val bitmap = renderToBitmap(
      quote = quote.trim().take(MAX_QUOTE_CHARS),
      bookTitle = bookTitle.trim(),
      author = author.trim(),
      chapterTitle = chapterTitle.trim(),
      appearance = appearance,
    )
    val dir = File(context.cacheDir, "quote_cards").apply { if (!exists()) mkdirs() }
    val outFile = File(dir, "quote_card_${System.currentTimeMillis()}.png")
    FileOutputStream(outFile, false).use { out ->
      check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "Failed to encode quote card PNG." }
    }
    bitmap.recycle()
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
    Intent(Intent.ACTION_SEND).apply {
      type = "image/png"
      putExtra(Intent.EXTRA_STREAM, uri)
      putExtra(Intent.EXTRA_SUBJECT, "“${quote.trim().take(80)}” — $bookTitle")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  }

  private fun parseColor(hex: String, fallback: Int): Int = runCatching {
    val normalized = if (hex.startsWith("#")) hex else "#$hex"
    Color.parseColor(normalized)
  }.getOrDefault(fallback)

  internal fun renderToBitmap(
    quote: String,
    bookTitle: String,
    author: String,
    chapterTitle: String,
    appearance: ReaderAppearance,
  ): Bitmap {
    val bg = parseColor(appearance.effectiveBgHex, Color.rgb(251, 247, 239))
    val fg = parseColor(appearance.effectiveFgHex, Color.rgb(30, 28, 24))
    val accent = parseColor(appearance.effectiveAccentHex, Color.rgb(30, 77, 69))
    val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(bg)

    // Subtle framed border and accent bar
    val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      color = accent
      alpha = 60
      strokeWidth = 3f
    }
    canvas.drawRoundRect(RectF(40f, 40f, WIDTH - 40f, HEIGHT - 40f), 28f, 28f, framePaint)
    canvas.drawRoundRect(RectF(PADDING.toFloat(), 118f, PADDING + 68f, 130f), 6f, 6f,
      Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })

    val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = fg
      textSize = if (quote.length > 360) 40f else 48f
      typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
    }
    val availableWidth = WIDTH - 2 * PADDING
    val quoteLayout = StaticLayout.Builder.obtain(quote, 0, quote.length, quotePaint, availableWidth)
      .setAlignment(Layout.Alignment.ALIGN_NORMAL)
      .setLineSpacing(12f, 1f)
      .setIncludePad(false)
      .build()

    val maxQuoteHeight = HEIGHT - 520
    val top = 190
    val scale = if (quoteLayout.height > maxQuoteHeight) maxQuoteHeight.toFloat() / quoteLayout.height else 1f
    canvas.save()
    canvas.translate(PADDING.toFloat(), top.toFloat())
    if (scale < 1f) canvas.scale(scale, scale)
    quoteLayout.draw(canvas)
    canvas.restore()

    val metaTop = (top + quoteLayout.height * scale + 80f).coerceAtMost(HEIGHT - 300f)
    val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = accent
      alpha = 120
      strokeWidth = 2f
    }
    canvas.drawLine(PADDING.toFloat(), metaTop, (WIDTH - PADDING).toFloat(), metaTop, dividerPaint)

    val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = accent
      textSize = 26f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = fg
      textSize = 32f
      typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }
    val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = fg
      alpha = 180
      textSize = 24f
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }

    var y = metaTop + 56f
    if (chapterTitle.isNotBlank()) {
      canvas.drawText(chapterTitle.take(80), PADDING.toFloat(), y, labelPaint)
      y += 48f
    }
    if (bookTitle.isNotBlank()) {
      canvas.drawText(bookTitle.take(80), PADDING.toFloat(), y, metaPaint)
      y += 44f
    }
    if (author.isNotBlank()) {
      canvas.drawText("— ${author.take(80)}", PADDING.toFloat(), y, subPaint)
    }
    return bitmap
  }
}
