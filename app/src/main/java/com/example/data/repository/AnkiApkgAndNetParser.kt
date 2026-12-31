package com.example.data.repository

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.example.data.db.VocabEntity
import com.example.data.security.ArchiveSanitizer
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile

enum class AnkiDeckFormat {
  AUTO,
  SMENIGAT_JSON,
  JLPT_CSV,
  HSK30_CSV,
  TURKISH_IDIOMS_TSV,
  VOCAB_TSV_OR_JSON,
  APKG,
}

/**
 * Parses online & local Anki/vocabulary datasets across:
 * - `.apkg` packages (ZIP containing `collection.anki21` / `collection.anki2` SQLite `notes.flds`)
 * - SMenigat 1000-most-common-words JSON (`targetWord`, `englishWord`)
 * - JLPT Open Anki CSV (`expression`, `reading`, `meaning`)
 * - HSK 3.0 CSV (`Simplified`, `Pinyin`, `POS`, `Level`, `CEDICT`)
 * - Standard TSV / RFC-4180 CSV / `VocabDeckSerializer` JSON
 */
object AnkiDeckParser {
  private const val MAX_IMPORT_CARDS = 5_000
  private val ANKI_FIELD_SEP = '\u001F'

  fun parseBytes(
    context: Context,
    bytes: ByteArray,
    format: AnkiDeckFormat = AnkiDeckFormat.AUTO,
    sourceLang: String = "en",
    targetLang: String = "az",
    deckTitle: String = "",
    reverseSides: Boolean = false,
  ): Result<List<VocabEntity>> = runCatching {
    require(bytes.isNotEmpty()) { "Deck file is empty." }
    val resolvedFormat = if (format == AnkiDeckFormat.AUTO) detectFormat(bytes) else format
    val cards = when (resolvedFormat) {
      AnkiDeckFormat.APKG -> parseApkgBytes(context.cacheDir, bytes, sourceLang, targetLang, deckTitle, reverseSides)
      AnkiDeckFormat.SMENIGAT_JSON -> parseSmenigatJson(bytes.toString(Charsets.UTF_8), sourceLang, targetLang, deckTitle, reverseSides)
      AnkiDeckFormat.JLPT_CSV -> parseJlptCsv(bytes.toString(Charsets.UTF_8), sourceLang, targetLang, deckTitle)
      AnkiDeckFormat.HSK30_CSV -> parseHsk30Csv(bytes.toString(Charsets.UTF_8), sourceLang, targetLang, deckTitle)
      AnkiDeckFormat.TURKISH_IDIOMS_TSV -> parseTurkishIdiomsTsv(bytes.toString(Charsets.UTF_8), sourceLang, targetLang, deckTitle)
      AnkiDeckFormat.VOCAB_TSV_OR_JSON, AnkiDeckFormat.AUTO -> {
        val raw = bytes.toString(Charsets.UTF_8)
        VocabDeckSerializer.importFromRaw(raw).getOrElse { parseGenericCsv(raw, sourceLang, targetLang, deckTitle) }
          .let { list ->
            if (list.isEmpty() && raw.contains(',')) parseGenericCsv(raw, sourceLang, targetLang, deckTitle) else list
          }
      }
    }
    cards
      .map { c ->
        if (reverseSides && resolvedFormat != AnkiDeckFormat.SMENIGAT_JSON) {
          c.copy(word = c.translation.take(160), translation = c.word.take(400), sourceLang = targetLang, targetLang = sourceLang)
        } else c
      }
      .filter { it.word.isNotBlank() && it.translation.isNotBlank() }
      .distinctBy { it.word.lowercase() to it.targetLang.lowercase() }
      .take(MAX_IMPORT_CARDS)
  }

  private fun detectFormat(bytes: ByteArray): AnkiDeckFormat {
    if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() && bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()) {
      return AnkiDeckFormat.APKG
    }
    val preview = bytes.copyOfRange(0, bytes.size.coerceAtMost(1024)).toString(Charsets.UTF_8).trimStart()
    if (preview.startsWith("[") && preview.contains("\"targetWord\"") && preview.contains("\"englishWord\"")) {
      return AnkiDeckFormat.SMENIGAT_JSON
    }
    val firstLine = preview.lineSequence().firstOrNull().orEmpty().lowercase()
    if (firstLine.contains("expression") && firstLine.contains("reading") && firstLine.contains("meaning")) {
      return AnkiDeckFormat.JLPT_CSV
    }
    if (firstLine.contains("simplified") && firstLine.contains("pinyin") && firstLine.contains("cedict")) {
      return AnkiDeckFormat.HSK30_CSV
    }
    return AnkiDeckFormat.VOCAB_TSV_OR_JSON
  }

  fun parseApkgBytes(
    cacheDir: File,
    bytes: ByteArray,
    sourceLang: String,
    targetLang: String,
    deckTitle: String,
    reverseSides: Boolean = false,
  ): List<VocabEntity> {
    val zipTmp = File.createTempFile("anki_pkg_", ".apkg", cacheDir)
    val dbTmp = File.createTempFile("anki_col_", ".sqlite", cacheDir)
    try {
      zipTmp.writeBytes(bytes)
      ZipFile(zipTmp).use { zip ->
        require(zip.size() <= ArchiveSanitizer.MAX_ENTRY_COUNT) {
          "APKG archive has too many entries."
        }
        val dbEntry = zip.getEntry("collection.anki21")
          ?: zip.getEntry("collection.anki2")
          ?: run {
            if (zip.getEntry("collection.anki21b") != null) {
              error("This .apkg uses zstd-compressed Anki 2.1b schema; export with 'Support older Anki versions' (.anki21/.anki2) or use TSV/CSV.")
            }
            error("No collection.anki21 or collection.anki2 database found inside .apkg.")
          }

        val buf = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0L
        zip.getInputStream(dbEntry).use { input ->
          var read: Int
          while (input.read(buf).also { read = it } != -1) {
            total += read
            if (total > ArchiveSanitizer.MAX_SINGLE_ENTRY_BYTES) {
              error("APKG collection database exceeds safety limit.")
            }
            out.write(buf, 0, read)
          }
        }
        dbTmp.writeBytes(out.toByteArray())
      }

      val cards = mutableListOf<VocabEntity>()
      val db = SQLiteDatabase.openDatabase(dbTmp.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
      db.use { sqlite ->
        sqlite.rawQuery("SELECT flds FROM notes LIMIT ?", arrayOf(MAX_IMPORT_CARDS.toString())).use { cursor ->
          while (cursor.moveToNext() && cards.size < MAX_IMPORT_CARDS) {
            val rawFlds = cursor.getString(0) ?: continue
            val fields = rawFlds.split(ANKI_FIELD_SEP).map(::cleanAnkiFieldHtml)
            val f0 = fields.getOrNull(0).orEmpty()
            val f1 = fields.getOrNull(1).orEmpty()
            if (f0.isBlank() || f1.isBlank()) continue
            val word = (if (reverseSides) f1 else f0).take(160)
            val translation = (if (reverseSides) f0 else f1).take(400)
            val contextText = fields.getOrNull(2).orEmpty().take(500)
            cards.add(
              VocabEntity(
                id = UUID.randomUUID().toString(),
                word = word,
                translation = translation,
                context = contextText,
                sourceLang = sourceLang.lowercase().ifBlank { "en" }.take(12),
                targetLang = targetLang.lowercase().ifBlank { "tr" }.take(12),
                bookTitle = deckTitle.take(120),
              )
            )
          }
        }
      }
      return cards
    } finally {
      zipTmp.delete()
      dbTmp.delete()
    }
  }

  fun parseSmenigatJson(
    jsonText: String,
    sourceLang: String,
    targetLang: String,
    deckTitle: String,
    reverseSides: Boolean = false,
  ): List<VocabEntity> {
    val arr = JSONArray(jsonText.trim())
    val out = mutableListOf<VocabEntity>()
    val limit = arr.length().coerceAtMost(MAX_IMPORT_CARDS)
    for (i in 0 until limit) {
      val obj = arr.optJSONObject(i) ?: continue
      val target = obj.optString("targetWord").trim()
      val english = obj.optString("englishWord").trim()
      if (target.isEmpty() || english.isEmpty()) continue
      val rank = obj.optInt("rank", i + 1)
      val front = (if (reverseSides) english else target).take(160)
      val back = (if (reverseSides) target else english).take(400)
      out.add(
        VocabEntity(
          id = UUID.randomUUID().toString(),
          word = front,
          translation = back,
          context = "Frequency #$rank",
          sourceLang = sourceLang.lowercase().take(12),
          targetLang = targetLang.lowercase().take(12),
          bookTitle = deckTitle.take(120),
        )
      )
    }
    return out
  }

  fun parseJlptCsv(
    csvText: String,
    sourceLang: String,
    targetLang: String,
    deckTitle: String,
  ): List<VocabEntity> {
    val rows = parseCsvRows(csvText, delimiter = ',', maxRows = MAX_IMPORT_CARDS + 1)
    if (rows.isEmpty()) return emptyList()
    val header = rows.first().map { it.trim().lowercase() }
    val exprIdx = header.indexOfFirst { it == "expression" || it == "word" }.let { if (it >= 0) it else 0 }
    val readIdx = header.indexOfFirst { it == "reading" || it == "kana" }
    val meanIdx = header.indexOfFirst { it == "meaning" || it == "english" }.let { if (it >= 0) it else 2 }
    val tagsIdx = header.indexOfFirst { it == "tags" }
    val startRow = if (header.any { it.contains("expression") || it.contains("meaning") }) 1 else 0

    return rows.drop(startRow).mapNotNull { cols ->
      val expr = cols.getOrNull(exprIdx)?.trim().orEmpty().take(160)
      val meaning = cols.getOrNull(meanIdx)?.trim().orEmpty().take(400)
      if (expr.isBlank() || meaning.isBlank()) return@mapNotNull null
      val reading = if (readIdx >= 0) cols.getOrNull(readIdx)?.trim().orEmpty().take(100) else ""
      val tag = if (tagsIdx >= 0) cols.getOrNull(tagsIdx)?.trim().orEmpty().take(120) else ""
      VocabEntity(
        id = UUID.randomUUID().toString(),
        word = expr,
        translation = meaning,
        phonetic = reading,
        context = tag,
        sourceLang = sourceLang,
        targetLang = targetLang,
        bookTitle = deckTitle.take(120),
      )
    }.take(MAX_IMPORT_CARDS)
  }

  fun parseHsk30Csv(
    csvText: String,
    sourceLang: String,
    targetLang: String,
    deckTitle: String,
  ): List<VocabEntity> {
    val rows = parseCsvRows(csvText, delimiter = ',', maxRows = MAX_IMPORT_CARDS + 1)
    if (rows.isEmpty()) return emptyList()
    val header = rows.first().map { it.trim().lowercase() }
    val simpIdx = header.indexOfFirst { it == "simplified" }.let { if (it >= 0) it else 1 }
    val pinyinIdx = header.indexOfFirst { it == "pinyin" }.let { if (it >= 0) it else 3 }
    val posIdx = header.indexOfFirst { it == "pos" }
    val lvlIdx = header.indexOfFirst { it == "level" }
    val cedictIdx = header.indexOfFirst { it == "cedict" }.let { if (it >= 0) it else header.lastIndex }
    val startRow = if (header.any { it == "simplified" || it == "pinyin" }) 1 else 0

    return rows.drop(startRow).mapNotNull { cols ->
      val hanzi = cols.getOrNull(simpIdx)?.trim().orEmpty().take(160)
      val meaning = cols.getOrNull(cedictIdx)?.trim().orEmpty().ifBlank {
        cols.getOrNull(posIdx)?.trim().orEmpty()
      }.take(400)
      if (hanzi.isBlank() || meaning.isBlank()) return@mapNotNull null
      val pinyin = cols.getOrNull(pinyinIdx)?.trim().orEmpty().take(100)
      val level = if (lvlIdx >= 0) cols.getOrNull(lvlIdx)?.trim().orEmpty() else ""
      val pos = if (posIdx >= 0) cols.getOrNull(posIdx)?.trim().orEmpty() else ""
      val ctx = listOfNotNull(
        level.takeIf { it.isNotBlank() }?.let { "HSK $it" },
        pos.takeIf { it.isNotBlank() },
      ).joinToString(" • ")
      VocabEntity(
        id = UUID.randomUUID().toString(),
        word = hanzi,
        translation = meaning,
        phonetic = pinyin,
        context = ctx.take(500),
        sourceLang = sourceLang,
        targetLang = targetLang,
        bookTitle = deckTitle.take(120),
      )
    }.take(MAX_IMPORT_CARDS)
  }

  fun parseTurkishIdiomsTsv(
    tsvText: String,
    sourceLang: String,
    targetLang: String,
    deckTitle: String,
  ): List<VocabEntity> {
    val out = mutableListOf<VocabEntity>()
    tsvText.lineSequence().forEachIndexed { idx, line ->
      if (out.size >= MAX_IMPORT_CARDS) return@forEachIndexed
      if (line.isBlank()) return@forEachIndexed
      val parts = line.split('\t')
      if (parts.size < 2) return@forEachIndexed
      val idiom = parts[0].trim().take(160)
      val definition = parts[1].trim().take(400)
      if (idx == 0 && (idiom.equals("idiom", true) || idiom.equals("lemma", true) || definition.equals("definition", true))) {
        return@forEachIndexed
      }
      if (idiom.isBlank() || definition.isBlank()) return@forEachIndexed
      val example = parts.getOrNull(2)?.trim().orEmpty().take(500)
      out.add(
        VocabEntity(
          id = UUID.randomUUID().toString(),
          word = idiom,
          translation = definition,
          context = example,
          sourceLang = sourceLang,
          targetLang = targetLang,
          bookTitle = deckTitle.take(120),
        )
      )
    }
    return out
  }

  fun parseGenericCsv(
    csvText: String,
    sourceLang: String,
    targetLang: String,
    deckTitle: String,
  ): List<VocabEntity> {
    val rows = parseCsvRows(csvText, delimiter = ',', maxRows = MAX_IMPORT_CARDS + 1)
    if (rows.isEmpty()) return emptyList()
    val first = rows.first().map { it.trim().lowercase() }
    val hasHeader = first.size >= 2 && (first[0] in setOf("word", "front", "term") || first[1] in setOf("translation", "back", "meaning", "definition"))
    return rows.drop(if (hasHeader) 1 else 0).mapNotNull { cols ->
      if (cols.size < 2) return@mapNotNull null
      val w = cleanAnkiFieldHtml(cols[0]).take(160)
      val t = cleanAnkiFieldHtml(cols[1]).take(400)
      if (w.isBlank() || t.isBlank()) return@mapNotNull null
      val ctx = cols.getOrNull(2)?.let(::cleanAnkiFieldHtml).orEmpty().take(500)
      VocabEntity(
        id = UUID.randomUUID().toString(),
        word = w,
        translation = t,
        context = ctx,
        sourceLang = sourceLang,
        targetLang = targetLang,
        bookTitle = deckTitle.take(120),
      )
    }
  }

  internal fun parseCsvRows(input: String, delimiter: Char = ',', maxRows: Int = 5500): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    val currentRow = mutableListOf<String>()
    val field = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < input.length && rows.size < maxRows) {
      val ch = input[i]
      if (inQuotes) {
        if (ch == '"') {
          if (i + 1 < input.length && input[i + 1] == '"') {
            field.append('"')
            i++
          } else {
            inQuotes = false
          }
        } else {
          field.append(ch)
        }
      } else {
        when (ch) {
          '"' -> inQuotes = true
          delimiter -> {
            currentRow.add(field.toString())
            field.clear()
          }
          '\n' -> {
            currentRow.add(field.toString())
            field.clear()
            if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
            currentRow.clear()
          }
          '\r' -> Unit
          else -> field.append(ch)
        }
      }
      i++
    }
    if (field.isNotEmpty() || currentRow.isNotEmpty()) {
      currentRow.add(field.toString())
      if (currentRow.any { it.isNotBlank() }) rows.add(currentRow.toList())
    }
    return rows
  }

  internal fun cleanAnkiFieldHtml(raw: String): String {
    return raw
      .replace(Regex("\\[sound:[^\\]]+]"), "")
      .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
      .replace(Regex("</?(div|p|li|tr)[^>]*>", RegexOption.IGNORE_CASE), "\n")
      .replace(Regex("<[^>]+>"), "")
      .replace("&nbsp;", " ")
      .replace("&amp;", "&")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .replace(Regex("[ \\t\\x0B\\f\\r]+"), " ")
      .replace(Regex("\\n{2,}"), "\n")
      .trim()
  }
}
