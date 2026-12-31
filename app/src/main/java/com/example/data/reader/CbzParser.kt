package com.example.data.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.data.security.ArchiveSanitizer
import java.io.File
import java.util.zip.ZipFile

/**
 * Safe Comic Book ZIP (.cbz) reader enforcing Zip-Slip and entry-count limits via [ArchiveSanitizer].
 * Supports natural page sorting (page2.jpg < page10.jpg) and downsampled Bitmap decoding.
 */
object CbzParser {
  private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif")
  private val NATURAL_TOKEN_REGEX = Regex("(\\d+|\\D+)")

  fun listPageEntries(cbzFile: File): List<String> =
    ZipFile(cbzFile).use { listPageEntries(it) }

  private fun listPageEntries(zip: ZipFile): List<String> {
    val count = zip.size()
    require(count <= ArchiveSanitizer.MAX_ENTRY_COUNT) {
      "CBZ contains too many entries ($count)"
    }
    return zip.entries().asSequence()
      .filter { !it.isDirectory }
      .map { it.name }
      .filter { name ->
        val clean = name.replace('\\', '/')
        val segments = clean.split('/')
        !clean.startsWith("/") &&
          segments.none { it == ".." } &&
          !clean.contains("__MACOSX/") &&
          !clean.substringAfterLast('/').startsWith(".") &&
          clean.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS
      }
      .sortedWith(::naturalCompare)
      .toList()
  }

  fun decodePage(cbzFile: File, pageIndex: Int, maxDimensionPx: Int = 1800): Bitmap? = runCatching {
    ZipFile(cbzFile).use { zip ->
      val pages = listPageEntries(zip)
      val entryName = pages.getOrNull(pageIndex) ?: return null
      val entry = zip.getEntry(entryName) ?: return null
      if (entry.size > ArchiveSanitizer.MAX_SINGLE_ENTRY_BYTES) return null

      val imageBytes = zip.getInputStream(entry).use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
          val read = input.read(buf)
          if (read == -1) break
          total += read
          if (total > ArchiveSanitizer.MAX_SINGLE_ENTRY_BYTES) return null
          out.write(buf, 0, read)
        }
        out.toByteArray()
      }

      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

      var sample = 1
      val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
      while (maxSide / sample > maxDimensionPx) {
        sample *= 2
      }
      val opts = BitmapFactory.Options().apply { inSampleSize = sample }
      BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, opts)
    }
  }.getOrNull()

  internal fun naturalCompare(a: String, b: String): Int {
    val tokensA = NATURAL_TOKEN_REGEX.findAll(a.lowercase()).map { it.value }.toList()
    val tokensB = NATURAL_TOKEN_REGEX.findAll(b.lowercase()).map { it.value }.toList()
    val minLen = minOf(tokensA.size, tokensB.size)
    for (i in 0 until minLen) {
      val ta = tokensA[i]
      val tb = tokensB[i]
      val na = ta.toLongOrNull()
      val nb = tb.toLongOrNull()
      val cmp = if (na != null && nb != null) {
        na.compareTo(nb)
      } else {
        ta.compareTo(tb)
      }
      if (cmp != 0) return cmp
    }
    return tokensA.size.compareTo(tokensB.size)
  }
}
