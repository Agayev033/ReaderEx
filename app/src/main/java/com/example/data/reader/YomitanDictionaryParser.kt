package com.example.data.reader

import com.example.data.db.DictionaryEntryEntity
import com.example.data.security.ArchiveSanitizer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

/**
 * Pure Kotlin importer for Yomitan / Yomichan offline `.zip` dictionaries (`index.json` + `term_bank_*.json`).
 * Enforces [ArchiveSanitizer] entry-count and decompression size limits against zip bombs.
 */
object YomitanDictionaryParser {
  private const val MAX_ENTRIES = 100_000

  fun parseZip(zipFile: File, fallbackTitle: String = "Yomitan Dictionary"): List<DictionaryEntryEntity> {
    val entries = mutableListOf<DictionaryEntryEntity>()
    var totalBytes = 0L

    ZipFile(zipFile).use { zip ->
      val zipCount = zip.size()
      require(zipCount <= ArchiveSanitizer.MAX_ENTRY_COUNT) {
        "Dictionary ZIP has too many files ($zipCount)"
      }

      fun readEntryUtf8(entryName: String): String? {
        val entry = zip.getEntry(entryName) ?: return null
        val bytes = zip.getInputStream(entry).use { input ->
          val buf = ByteArray(8192)
          val out = java.io.ByteArrayOutputStream()
          var read: Int
          while (input.read(buf).also { read = it } != -1) {
            if (out.size().toLong() + read > ArchiveSanitizer.MAX_SINGLE_ENTRY_BYTES) {
              throw IllegalArgumentException("Dictionary entry exceeds size limit: $entryName")
            }
            totalBytes += read
            if (totalBytes > ArchiveSanitizer.MAX_TOTAL_UNCOMPRESSED_BYTES) {
              throw IllegalArgumentException("Dictionary archive exceeds safe uncompressed limit")
            }
            out.write(buf, 0, read)
          }
          out.toByteArray()
        }
        return String(bytes, Charsets.UTF_8)
      }

      val title = runCatching {
        readEntryUtf8("index.json")?.let { JSONObject(it).optString("title").trim() }
      }.getOrNull().orEmpty().ifBlank { fallbackTitle }.take(120)

      val bankNames = zip.entries().asSequence()
        .filter { !it.isDirectory }
        .map { it.name }
        .filter { name ->
          val clean = name.replace('\\', '/')
          val base = clean.substringAfterLast('/')
          !clean.startsWith("/") &&
            clean.split('/').none { it == ".." } &&
            base.startsWith("term_bank_") &&
            base.endsWith(".json")
        }
        .sortedWith(CbzParser::naturalCompare)
        .toList()

      require(bankNames.isNotEmpty()) {
        "No term_bank_*.json files found in Yomitan ZIP archive."
      }

      for (bank in bankNames) {
        if (entries.size >= MAX_ENTRIES) break
        val text = readEntryUtf8(bank) ?: continue
        parseTermBankJson(text, title, entries, MAX_ENTRIES - entries.size)
      }
    }
    return entries
  }

  internal fun parseTermBankJson(
    jsonText: String,
    sourceName: String,
    out: MutableList<DictionaryEntryEntity>,
    remainingBudget: Int = MAX_ENTRIES,
  ) {
    val arr = JSONArray(jsonText)
    var added = 0
    for (i in 0 until arr.length()) {
      if (added >= remainingBudget) break
      val row = arr.optJSONArray(i) ?: continue
      if (row.length() < 6) continue
      val term = row.optString(0).trim().take(160)
      val reading = row.optString(1).trim().take(160)
      val glossaryArr = row.optJSONArray(5) ?: continue
      val def = extractGlossaryText(glossaryArr).take(1200)
      if (term.isNotEmpty() && def.isNotEmpty()) {
        out.add(
          DictionaryEntryEntity(
            headword = term,
            phonetic = if (reading != term) reading else "",
            definition = def,
            language = "ja",
            sourceName = sourceName,
          )
        )
        added++
      }
    }
  }

  private fun extractGlossaryText(glossary: JSONArray): String {
    val parts = mutableListOf<String>()
    for (i in 0 until glossary.length()) {
      val item = glossary.opt(i) ?: continue
      val flattened = flattenNode(item).replace(Regex("\\s+"), " ").trim()
      if (flattened.isNotEmpty()) parts.add(flattened)
    }
    return parts.joinToString("; ")
  }

  private fun flattenNode(node: Any?): String = when (node) {
    is String -> node
    is JSONArray -> buildString {
      for (i in 0 until node.length()) {
        val part = flattenNode(node.opt(i))
        if (part.isNotBlank()) {
          if (isNotEmpty()) append(' ')
          append(part)
        }
      }
    }
    is JSONObject -> when {
      node.has("content") -> flattenNode(node.opt("content"))
      node.has("text") -> node.optString("text")
      else -> ""
    }
    else -> ""
  }
}
