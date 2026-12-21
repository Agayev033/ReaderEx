package com.example.data.reader

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Native Android PDF page renderer (zero extra binary bloat; mirrors ADR-004 cross-platform plan).
 */
object PdfPageRenderer {
  suspend fun renderPage(filePath: String, pageIndex: Int, targetWidthPx: Int = 1280): Bitmap? =
    withContext(Dispatchers.IO) {
      val file = File(filePath)
      if (!file.exists()) return@withContext null
      runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          PdfRenderer(pfd).use { renderer ->
            if (renderer.pageCount == 0) return@withContext null
            val safeIndex = pageIndex.coerceIn(0, renderer.pageCount - 1)
            renderer.openPage(safeIndex).use { page ->
              val scale = targetWidthPx.toFloat() / page.width.coerceAtLeast(1)
              val w = (page.width * scale).toInt().coerceAtLeast(1)
              val h = (page.height * scale).toInt().coerceAtLeast(1)
              val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
              bmp.eraseColor(Color.WHITE)
              page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
              bmp
            }
          }
        }
      }.getOrNull()
    }
}
