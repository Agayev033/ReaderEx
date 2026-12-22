package com.example.data.reader

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Bundled on-device offline OCR for scanned PDF pages and CBZ comic/manga pages.
 * Uses Google ML Kit Text Recognition (Latin model) with zero network traffic and zero API keys.
 */
object OfflineOcrManager {
  suspend fun recognizeBitmap(bitmap: Bitmap): Result<String> = runCatching {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    val image = InputImage.fromBitmap(bitmap, 0)
    try {
      suspendCancellableCoroutine { cont ->
        recognizer.process(image)
          .addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(normalizeOcrText(result.text))
          }
          .addOnFailureListener { err ->
            if (cont.isActive) cont.resumeWith(Result.failure(err))
          }
      }
    } finally {
      runCatching { recognizer.close() }
    }
  }

  /**
   * Cleans common OCR line-break artifacts without altering wording.
   */
  fun normalizeOcrText(raw: String): String {
    if (raw.isBlank()) return ""
    val normalizedNewlines = raw.replace("\r\n", "\n").replace('\r', '\n')
    val dehyphenated = normalizedNewlines.replace(Regex("([\\p{L}])-\n([\\p{L}])"), "$1$2")
    return dehyphenated
      .lines()
      .map { it.trimEnd() }
      .joinToString("\n")
      .replace(Regex("\n{3,}"), "\n\n")
      .trim()
  }

  fun wordCount(text: String): Int =
    text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
}
