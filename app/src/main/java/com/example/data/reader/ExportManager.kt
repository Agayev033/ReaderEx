package com.example.data.reader

import android.util.Base64
import com.example.data.db.AnnotationEntity
import com.example.data.db.BookEntity
import com.example.data.db.VocabEntity
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Exports annotations (MD/TXT/JSON) and builds authenticated AES-256-GCM encrypted backups
 * using PBKDF2WithHmacSHA256 — standard platform crypto only.
 */
object ExportManager {
  private const val ITERATIONS = 120_000
  private const val KEY_BITS = 256
  private const val SALT_LEN = 16
  private const val IV_LEN = 12
  private const val TAG_BITS = 128

  fun annotationsToMarkdown(annotations: List<AnnotationEntity>, bookTitles: Map<String, String>): String {
    val sb = StringBuilder("# Reading Annotations\n\n")
    val grouped = annotations.groupBy { it.bookId }
    for ((bookId, list) in grouped) {
      sb.append("## ${bookTitles[bookId] ?: "Book"}\n\n")
      list.forEach { a ->
        sb.append("- **${a.chapterTitle}** [${a.style} / ${a.color}]\n")
        sb.append("  > ${a.quote}\n")
        if (a.note.isNotBlank()) sb.append("  *Note:* ${a.note}\n")
        sb.append('\n')
      }
    }
    return sb.toString()
  }

  fun annotationsToText(annotations: List<AnnotationEntity>, bookTitles: Map<String, String>): String {
    val sb = StringBuilder("READING ANNOTATIONS\n===================\n\n")
    annotations.forEach { a ->
      sb.append("[${bookTitles[a.bookId] ?: "Book"} — ${a.chapterTitle}]\n")
      sb.append("\"${a.quote}\"\n")
      if (a.note.isNotBlank()) sb.append("Note: ${a.note}\n")
      sb.append("\n---\n\n")
    }
    return sb.toString()
  }

  fun buildBackupJson(
    books: List<BookEntity>,
    annotations: List<AnnotationEntity>,
    vocab: List<VocabEntity>,
  ): String {
    val root = JSONObject()
    root.put("schemaVersion", 1)
    root.put("exportedAtMs", System.currentTimeMillis())

    val booksArr = JSONArray()
    books.forEach { b ->
      booksArr.put(JSONObject().apply {
        put("id", b.id)
        put("title", b.title)
        put("author", b.author)
        put("format", b.format)
        put("sha256", b.sha256)
        put("currentChapter", b.currentChapter)
        put("currentPage", b.currentPage)
        put("readingSeconds", b.readingSeconds)
      })
    }
    root.put("books", booksArr)

    val annArr = JSONArray()
    annotations.forEach { a ->
      annArr.put(JSONObject().apply {
        put("id", a.id)
        put("bookId", a.bookId)
        put("chapterIndex", a.chapterIndex)
        put("chapterTitle", a.chapterTitle)
        put("quote", a.quote)
        put("note", a.note)
        put("color", a.color)
        put("style", a.style)
      })
    }
    root.put("annotations", annArr)

    val vocabArr = JSONArray()
    vocab.forEach { v ->
      vocabArr.put(JSONObject().apply {
        put("id", v.id)
        put("word", v.word)
        put("translation", v.translation)
        put("context", v.context)
        put("sourceLang", v.sourceLang)
        put("targetLang", v.targetLang)
        put("intervalDays", v.intervalDays)
        put("easeFactor", v.easeFactor.toDouble())
        put("repetitions", v.repetitions)
        put("nextReviewMs", v.nextReviewMs)
      })
    }
    root.put("vocabulary", vocabArr)
    return root.toString(2)
  }

  fun encryptBackup(plaintextJson: String, passphrase: String): String {
    require(passphrase.length >= 6) { "Passphrase must be at least 6 characters" }
    val random = SecureRandom()
    val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
    val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
    val key = deriveKey(passphrase, salt)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
    val ciphertext = cipher.doFinal(plaintextJson.toByteArray(Charsets.UTF_8))

    return JSONObject().apply {
      put("format", "open_reader_encrypted_backup_v1")
      put("kdf", "PBKDF2WithHmacSHA256")
      put("iterations", ITERATIONS)
      put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
      put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
      put("ciphertext", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
    }.toString(2)
  }

  fun decryptBackup(envelopeJson: String, passphrase: String): String {
    val obj = JSONObject(envelopeJson)
    require(obj.optString("format") == "open_reader_encrypted_backup_v1") {
      "Unsupported backup file format"
    }
    val salt = Base64.decode(obj.getString("salt"), Base64.NO_WRAP)
    val iv = Base64.decode(obj.getString("iv"), Base64.NO_WRAP)
    val ciphertext = Base64.decode(obj.getString("ciphertext"), Base64.NO_WRAP)
    require(salt.size >= SALT_LEN) { "Unsupported backup salt length." }
    require(iv.size == IV_LEN) { "Unsupported backup IV length." }
    val iterations = obj.optInt("iterations", ITERATIONS)
    require(iterations in 10_000..1_000_000) { "Unsupported backup key derivation parameters" }
    val key = deriveKey(passphrase, salt, iterations)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
    return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
  }

  data class BackupPreview(
    val schemaVersion: Int,
    val exportedAtMs: Long,
    val totalBooks: Int,
    val matchingBooks: Int,
    val totalAnnotations: Int,
    val matchingAnnotations: Int,
    val totalVocab: Int,
  )

  fun inspectBackup(decryptedJson: String, localBookIds: Set<String>): BackupPreview {
    val obj = JSONObject(decryptedJson)
    val booksArr = obj.optJSONArray("books") ?: JSONArray()
    val annArr = obj.optJSONArray("annotations") ?: JSONArray()
    val vocabArr = obj.optJSONArray("vocabulary") ?: JSONArray()

    var matchingBooks = 0
    for (i in 0 until booksArr.length()) {
      val id = booksArr.optJSONObject(i)?.optString("id").orEmpty()
      if (id.isNotBlank() && id in localBookIds) matchingBooks++
    }
    var matchingAnns = 0
    for (i in 0 until annArr.length()) {
      val bookId = annArr.optJSONObject(i)?.optString("bookId").orEmpty()
      if (bookId.isNotBlank() && bookId in localBookIds) matchingAnns++
    }
    return BackupPreview(
      schemaVersion = obj.optInt("schemaVersion", 1),
      exportedAtMs = obj.optLong("exportedAtMs", 0L),
      totalBooks = booksArr.length(),
      matchingBooks = matchingBooks,
      totalAnnotations = annArr.length(),
      matchingAnnotations = matchingAnns,
      totalVocab = vocabArr.length(),
    )
  }

  private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int = ITERATIONS): SecretKeySpec {
    val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, KEY_BITS)
    val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
  }
}
