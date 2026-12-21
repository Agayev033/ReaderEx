package com.example

import com.example.data.ai.LocalRagEngine
import com.example.data.ai.SpoilerMode
import com.example.data.db.ChapterEntity
import com.example.data.reader.ExportManager
import com.example.data.security.ArchiveSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenReaderCoreUnitTest {
  @Test
  fun archiveSanitizerRejectsZipSlipAndScripts() {
    val root = File(System.getProperty("java.io.tmpdir"), "open_reader_test_sandbox")
    val safe = ArchiveSanitizer.safeDestination(root, "OEBPS/ch1.xhtml")
    assertTrue(safe.path.startsWith(root.canonicalFile.path))

    val threw = runCatching { ArchiveSanitizer.safeDestination(root, "../etc/passwd") }.isFailure
    assertTrue("Expected traversal path rejection", threw)

    val cleaned = ArchiveSanitizer.sanitizeHtml(
      "<html><head><script>alert(1)</script></head><body><p onclick=\"evil()\">Hello</p><script>bad()</script><a href=\"javascript:void(0)\">x</a></body></html>"
    )
    assertFalse(cleaned.contains("<script", ignoreCase = true))
    assertFalse(cleaned.contains("onclick", ignoreCase = true))
    assertFalse(cleaned.contains("javascript:", ignoreCase = true))
    assertTrue(cleaned.contains("Hello"))
  }

  @Test
  fun ragEngineEnforcesSpoilerBoundaryStrictly() {
    val chapters = listOf(
      ChapterEntity(1, "b1", 0, "Ch 1", "The lighthouse keeper waited quietly by the cold harbor.", "", 8),
      ChapterEntity(2, "b1", 3, "Ch 4", "Secret twist: the lighthouse keeper was the brother.", "", 8),
    )
    val ch1Only = LocalRagEngine.retrieve(chapters, "lighthouse keeper", SpoilerMode.CURRENT_CHAPTER, currentChapterIndex = 0)
    assertEquals(1, ch1Only.size)
    assertEquals(0, ch1Only.first().chapterIndex)

    val fullBook = LocalRagEngine.retrieve(chapters, "secret twist brother", SpoilerMode.ENTIRE_BOOK, currentChapterIndex = 0)
    assertEquals(3, fullBook.first().chapterIndex)
  }

  @Test
  fun exportManagerEncryptsAndDecryptsBackupRoundTrip() {
    val payload = "{\"schemaVersion\":1,\"books\":[]}"
    val encrypted = ExportManager.encryptBackup(payload, "correct-horse-9")
    assertTrue(encrypted.contains("open_reader_encrypted_backup_v1"))
    assertFalse(encrypted.contains("\"books\":[]"))
    val decrypted = ExportManager.decryptBackup(encrypted, "correct-horse-9")
    assertEquals(payload, decrypted)
  }

  @Test
  fun ggufParserReadsV3HeaderAndComputesHeadroom() {
    val buf = java.nio.ByteBuffer.allocate(24).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    buf.put("GGUF".toByteArray(Charsets.US_ASCII))
    buf.putInt(3)
    buf.putLong(291L)
    buf.putLong(28L)

    val ok = com.example.data.ai.GgufMetadataParser.inspectHeader(
      java.io.ByteArrayInputStream(buf.array()),
      fileSizeBytes = 2_400L * 1024L * 1024L,
      contextLength = 4096,
      deviceRamMb = 12_288L,
    ).getOrThrow()
    assertEquals(3, ok.version)
    assertEquals(291L, ok.tensorCount)
    assertEquals(28L, ok.metadataKvCount)
    assertTrue(ok.fitsComfortably)

    val bad = com.example.data.ai.GgufMetadataParser.inspectHeader(
      java.io.ByteArrayInputStream(ByteArray(24)),
      fileSizeBytes = 1000L,
    )
    assertTrue(bad.isFailure)
  }

  @Test
  fun exportManagerFormatsMarkdownAnnotations() {
    val ann = com.example.data.db.AnnotationEntity(
      id = "a1",
      bookId = "b1",
      chapterIndex = 0,
      chapterTitle = "Book I",
      quote = "Be tolerant with others.",
      note = "Core Stoic reminder",
      color = "amber",
      style = "highlight",
    )
    val md = ExportManager.annotationsToMarkdown(listOf(ann), mapOf("b1" to "Meditations"))
    assertTrue(md.contains("## Meditations"))
    assertTrue(md.contains("> Be tolerant with others."))
    assertTrue(md.contains("Core Stoic reminder"))
  }
}
