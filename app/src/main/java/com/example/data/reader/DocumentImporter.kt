package com.example.data.reader

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.data.db.BookEntity
import com.example.data.db.ChapterEntity
import com.example.data.security.ArchiveSanitizer
import java.io.File
import java.security.MessageDigest
import java.util.UUID

sealed class ImportResult {
  data class Success(val book: BookEntity, val chapters: List<ChapterEntity>) : ImportResult()
  data class Duplicate(val existingTitle: String) : ImportResult()
  data class Failure(val reason: String) : ImportResult()
}

class DocumentImporter(private val context: Context) {
  private val booksDir: File
    get() = File(context.filesDir, "books").apply { mkdirs() }

  private val accentPalette = listOf("#1E4D45", "#B85D3B", "#3A5A78", "#6B4E71", "#7D6234", "#2E6A58")

  fun importFromUri(uri: Uri, existingShaLookup: (String) -> BookEntity?): ImportResult {
    return runCatching {
      val displayName = resolveDisplayName(uri) ?: "Imported Book"
      val mimeType = context.contentResolver.getType(uri).orEmpty().lowercase()
      val ext = displayName.substringAfterLast('.', "").lowercase()
      val format = detectFormat(ext, mimeType)

      val tempFile = File.createTempFile("import_", ".$ext", context.cacheDir)
      try {
        context.contentResolver.openInputStream(uri)?.use { input ->
          tempFile.outputStream().use { output -> input.copyTo(output) }
        } ?: return ImportResult.Failure("Unable to open selected file stream.")

        importLocalFile(
          sourceFile = tempFile,
          displayName = displayName,
          format = format,
          existingShaLookup = existingShaLookup,
        )
      } finally {
        tempFile.delete()
      }
    }.getOrElse { err ->
      ImportResult.Failure(err.message ?: "Failed to import file.")
    }
  }

  fun importBundledPublicDomainSample(existingShaLookup: (String) -> BookEntity?): ImportResult {
    return runCatching {
      val temp = File.createTempFile("sample_", ".txt", context.cacheDir)
      try {
        context.assets.open("sample_meditations.txt").use { input ->
          temp.outputStream().use { out -> input.copyTo(out) }
        }
        importLocalFile(
          sourceFile = temp,
          displayName = "Meditations (Sample).txt",
          format = "TXT",
          existingShaLookup = existingShaLookup,
          overrideAuthor = "Marcus Aurelius (Public Domain)",
          overrideShelf = "Classics",
        )
      } finally {
        temp.delete()
      }
    }.getOrElse { ImportResult.Failure(it.message ?: "Could not load sample excerpt.") }
  }

  fun importDownloadedFile(
    sourceFile: File,
    displayName: String,
    formatHint: String,
    overrideAuthor: String? = null,
    overrideShelf: String = "OPDS Catalog",
    existingShaLookup: (String) -> BookEntity?,
  ): ImportResult {
    val format = when (formatHint.uppercase()) {
      "EPUB", "PDF", "FB2", "CBZ", "MOBI", "AZW3", "DJVU", "DOCX", "ODT", "RTF", "TXT", "MD", "HTML" -> formatHint.uppercase()
      else -> detectFormat(displayName.substringAfterLast('.', "").lowercase(), "")
    }
    return importLocalFile(
      sourceFile = sourceFile,
      displayName = displayName,
      format = format,
      existingShaLookup = existingShaLookup,
      overrideAuthor = overrideAuthor,
      overrideShelf = overrideShelf,
    )
  }

  internal fun importLocalFile(
    sourceFile: File,
    displayName: String,
    format: String,
    existingShaLookup: (String) -> BookEntity?,
    overrideAuthor: String? = null,
    overrideShelf: String = "General",
  ): ImportResult {
    val sha256 = computeSha256(sourceFile)
    val dup = existingShaLookup(sha256)
    if (dup != null) return ImportResult.Duplicate(dup.title)

    val bookId = UUID.randomUUID().toString()
    val safeFileName = "${bookId}.${format.lowercase()}"
    val destFile = ArchiveSanitizer.safeDestination(booksDir, safeFileName)
    sourceFile.copyTo(destFile, overwrite = true)

    val fallbackTitle = displayName.substringBeforeLast('.').replace('_', ' ').trim().ifBlank { "Untitled" }
    var title = fallbackTitle
    var author = overrideAuthor.orEmpty()
    var totalPages = 1
    val parsedChapters: List<ParsedChapter>

    try {
      when (format) {
        "EPUB" -> {
          val parsed = EpubParser.parse(destFile, fallbackTitle)
          title = parsed.title
          author = overrideAuthor ?: parsed.author
          parsedChapters = parsed.chapters
          totalPages = parsedChapters.size
        }
        "PDF" -> {
          totalPages = runCatching {
            ParcelFileDescriptor.open(destFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
              PdfRenderer(pfd).use { it.pageCount.coerceAtLeast(1) }
            }
          }.getOrElse {
            destFile.delete()
            return ImportResult.Failure("Invalid or password-protected PDF file.")
          }
          parsedChapters = listOf(
            ParsedChapter(
              spineIndex = 0,
              title = "PDF Document ($totalPages pages)",
              sanitizedHtml = "",
              plainText = "PDF document: $title ($totalPages pages). Use PDF view for page-by-page reading or tap OCR in the toolbar.",
              wordCount = 0,
            )
          )
        }
        "FB2" -> {
          val parsed = Fb2Parser.parse(destFile, fallbackTitle)
          title = parsed.title
          author = overrideAuthor ?: parsed.author
          parsedChapters = parsed.chapters
          totalPages = parsedChapters.size
        }
        "CBZ" -> {
          val pages = runCatching { CbzParser.listPageEntries(destFile) }.getOrElse {
            destFile.delete()
            return ImportResult.Failure("Invalid CBZ comic archive: ${it.message}")
          }
          if (pages.isEmpty()) {
            destFile.delete()
            return ImportResult.Failure("CBZ archive contains no supported images (JPG/PNG/WebP/GIF).")
          }
          totalPages = pages.size
          parsedChapters = listOf(
            ParsedChapter(
              spineIndex = 0,
              title = "Comic ($totalPages pages)",
              sanitizedHtml = "",
              plainText = "CBZ comic archive: $title ($totalPages pages).",
              wordCount = 0,
            )
          )
        }
        "MOBI", "AZW3" -> {
          val parsed = runCatching { MobiParser.parse(destFile, fallbackTitle) }.getOrElse {
            destFile.delete()
            return ImportResult.Failure(it.message ?: "Invalid or unsupported MOBI/AZW3 file.")
          }
          title = parsed.title
          author = overrideAuthor ?: parsed.author
          parsedChapters = parsed.chapters
          totalPages = parsedChapters.size
        }
        "DJVU" -> {
          val parsed = runCatching { DjvuParser.parse(destFile, fallbackTitle) }.getOrElse {
            destFile.delete()
            return ImportResult.Failure(it.message ?: "Invalid or image-only DjVu file.")
          }
          title = parsed.title
          author = overrideAuthor ?: parsed.author
          parsedChapters = parsed.chapters
          totalPages = parsedChapters.size
        }
        "DOCX" -> {
          val parsed = runCatching { DocxParser.parse(destFile, fallbackTitle) }.getOrElse {
            destFile.delete()
            return ImportResult.Failure(it.message ?: "Invalid DOCX document.")
          }
          title = parsed.title
          author = overrideAuthor ?: parsed.author
          parsedChapters = parsed.chapters
          totalPages = parsedChapters.size
        }
        "ODT" -> {
          val parsed = runCatching { OdtParser.parse(destFile, fallbackTitle) }.getOrElse {
            destFile.delete()
            return ImportResult.Failure(it.message ?: "Invalid ODT document.")
          }
          title = parsed.title
          author = overrideAuthor ?: parsed.author
          parsedChapters = parsed.chapters
          totalPages = parsedChapters.size
        }
        "RTF" -> {
          val parsed = runCatching { RtfParser.parse(destFile, fallbackTitle) }.getOrElse {
            destFile.delete()
            return ImportResult.Failure(it.message ?: "Invalid RTF document.")
          }
          title = parsed.title
          author = overrideAuthor ?: parsed.author
          parsedChapters = parsed.chapters
          totalPages = parsedChapters.size
        }
        "HTML", "XHTML" -> {
          require(destFile.length() <= ArchiveSanitizer.MAX_SINGLE_ENTRY_BYTES) {
            "HTML file exceeds 20 MB size limit."
          }
          val raw = destFile.readText(Charsets.UTF_8)
          val sanitized = ArchiveSanitizer.sanitizeHtml(raw)
          val plain = ArchiveSanitizer.htmlToPlainText(raw)
          val wc = countWords(plain)
          parsedChapters = listOf(ParsedChapter(0, title, sanitized, plain, wc))
        }
        else -> {
          require(destFile.length() <= ArchiveSanitizer.MAX_SINGLE_ENTRY_BYTES) {
            "Text file exceeds 20 MB size limit."
          }
          val raw = destFile.readText(Charsets.UTF_8)
          val chapters = splitMarkdownOrText(raw, fallbackTitle)
          if (format == "TXT" && chapters.isNotEmpty()) {
            val firstLine = raw.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
            if (firstLine != null && firstLine.startsWith("# ")) {
              title = firstLine.removePrefix("# ").trim()
            }
          }
          parsedChapters = chapters
        }
      }
    } catch (t: Throwable) {
      destFile.delete()
      throw t
    }

    val totalWords = parsedChapters.sumOf { it.wordCount }
    val accent = accentPalette[(title.hashCode() and 0x7FFFFFFF) % accentPalette.size]
    val book = BookEntity(
      id = bookId,
      title = title,
      author = author,
      format = format,
      sha256 = sha256,
      filePath = destFile.absolutePath,
      fileSizeBytes = destFile.length(),
      shelf = overrideShelf,
      totalChapters = parsedChapters.size.coerceAtLeast(1),
      totalPages = totalPages.coerceAtLeast(1),
      totalWords = totalWords,
      accentColorHex = accent,
    )
    val entities = parsedChapters.map { ch ->
      ChapterEntity(
        bookId = bookId,
        spineIndex = ch.spineIndex,
        title = ch.title,
        plainText = ch.plainText,
        sanitizedHtml = ch.sanitizedHtml,
        wordCount = ch.wordCount,
      )
    }
    return ImportResult.Success(book, entities)
  }

  private fun splitMarkdownOrText(raw: String, fallbackTitle: String): List<ParsedChapter> {
    val lines = raw.lines()
    val sections = mutableListOf<Pair<String, StringBuilder>>()
    var currentTitle = fallbackTitle
    var currentBody = StringBuilder()

    for (line in lines) {
      if (line.startsWith("## ")) {
        if (currentBody.isNotBlank()) {
          sections.add(currentTitle to currentBody)
          currentBody = StringBuilder()
        }
        currentTitle = line.removePrefix("## ").trim().ifBlank { "Section ${sections.size + 1}" }
      } else if (line.startsWith("# ") && sections.isEmpty() && currentBody.isBlank()) {
        currentTitle = line.removePrefix("# ").trim()
      } else {
        currentBody.appendLine(line)
      }
    }
    if (currentBody.isNotBlank()) sections.add(currentTitle to currentBody)

    if (sections.isEmpty()) {
      val clean = raw.trim()
      return listOf(
        ParsedChapter(0, fallbackTitle, textToHtml(clean), clean, countWords(clean))
      )
    }
    return sections.mapIndexed { idx, (t, body) ->
      val text = body.toString().trim()
      ParsedChapter(idx, t, textToHtml(text), text, countWords(text))
    }
  }

  private fun textToHtml(text: String): String {
    val paragraphs = text.split(Regex("\\n\\s*\\n"))
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .joinToString("\n") { p ->
        "<p>${ArchiveSanitizer.escapeHtml(p).replace("\n", "<br/>")}</p>"
      }
    return paragraphs
  }

  private fun detectFormat(ext: String, mime: String): String = when {
    ext == "epub" || mime.contains("epub") -> "EPUB"
    ext == "pdf" || mime.contains("pdf") -> "PDF"
    ext == "fb2" || mime.contains("fictionbook") -> "FB2"
    ext == "cbz" || mime.contains("comicbook+zip") || mime.contains("cbz") -> "CBZ"
    ext == "mobi" || ext == "prc" || mime.contains("mobipocket") -> "MOBI"
    ext == "azw3" || ext == "azw" || mime.contains("amazon.ebook") -> "AZW3"
    ext == "djvu" || ext == "djv" || mime.contains("djvu") -> "DJVU"
    ext == "docx" || mime.contains("wordprocessingml") -> "DOCX"
    ext == "odt" || mime.contains("opendocument.text") -> "ODT"
    ext == "rtf" || mime.contains("rtf") -> "RTF"
    ext == "html" || ext == "htm" || ext == "xhtml" || mime.contains("html") -> "HTML"
    ext == "md" || ext == "markdown" -> "MD"
    else -> "TXT"
  }

  private fun resolveDisplayName(uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
      ?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
      }

  private fun computeSha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
      val buf = ByteArray(8192)
      var read: Int
      while (input.read(buf).also { read = it } != -1) {
        digest.update(buf, 0, read)
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }

  private fun countWords(text: String): Int =
    text.split(Regex("\\s+")).count { it.isNotBlank() }
}
