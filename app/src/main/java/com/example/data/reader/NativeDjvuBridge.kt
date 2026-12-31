package com.example.data.reader

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Optional JNI bridge to `libdjvulibre.so` + `libreaderex_djvu.so` built via
 * `.github/workflows/djvulibre-android.yml` (bundled into `jniLibs/arm64-v8a/`).
 * Falls back cleanly to pure-Kotlin `TXTa` text extraction when native `.so` binaries are absent.
 */
object NativeDjvuBridge {
  @Volatile
  private var loaded: Boolean? = null

  fun isAvailable(): Boolean {
    loaded?.let { return it }
    val ok = runCatching {
      runCatching { System.loadLibrary("djvulibre") }
      System.loadLibrary("readerex_djvu")
      true
    }.getOrDefault(false)
    loaded = ok
    return ok
  }

  fun runtimeStatusLabel(): String =
    if (isAvailable()) "Native libdjvulibre raster renderer active (arm64-v8a)"
    else "Text-layer DjVu parser active (build libdjvulibre via djvulibre-android.yml)"

  suspend fun getPageCount(djvuFile: File): Int = withContext(Dispatchers.IO) {
    if (!isAvailable() || !djvuFile.isFile) return@withContext 0
    runCatching { nativeGetPageCount(djvuFile.absolutePath).coerceAtLeast(0) }.getOrDefault(0)
  }

  suspend fun renderPage(
    djvuFile: File,
    pageIndex: Int,
    targetWidthPx: Int = 1080,
  ): Bitmap? = withContext(Dispatchers.IO) {
    if (!isAvailable() || !djvuFile.isFile) return@withContext null
    runCatching {
      val width = targetWidthPx.coerceIn(256, 2200)
      val pixels = nativeRenderPageArgb(djvuFile.absolutePath, pageIndex.coerceAtLeast(0), width)
        ?: return@runCatching null
      if (pixels.size < 2) return@runCatching null
      val outW = pixels[0]
      val outH = pixels[1]
      if (outW <= 0 || outH <= 0 || pixels.size < outW * outH + 2) return@runCatching null
      Bitmap.createBitmap(pixels, 2, outW, outW, outH, Bitmap.Config.ARGB_8888)
    }.getOrNull()
  }

  @JvmStatic
  private external fun nativeGetPageCount(filePath: String): Int

  @JvmStatic
  private external fun nativeRenderPageArgb(
    filePath: String,
    pageIndex: Int,
    targetWidth: Int,
  ): IntArray?
}
