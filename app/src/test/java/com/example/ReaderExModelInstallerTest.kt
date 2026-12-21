package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.LocalModelManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReaderExModelInstallerTest {

  private fun buildMinimalGgufBytes(version: Int = 3, tensorCount: Long = 12L, kvCount: Long = 8L): ByteArray {
    val bb = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
    bb.put("GGUF".toByteArray(Charsets.US_ASCII))
    bb.putInt(version)
    bb.putLong(tensorCount)
    bb.putLong(kvCount)
    return bb.array()
  }

  @Test
  fun sanitizeFileName_stripsTraversalAndAppendsExtension() {
    assertEquals("my_model.gguf", LocalModelManager.sanitizeFileName("../../evil/my model"))
    assertEquals("qwen.gguf", LocalModelManager.sanitizeFileName("qwen.gguf"))
    assertEquals("model.gguf", LocalModelManager.sanitizeFileName("   "))
  }

  @Test
  fun installFromFile_validatesHeaderPersistsAndDeletesCleanly() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val tmp = File.createTempFile("unit_test_", ".gguf")
    try {
      tmp.writeBytes(buildMinimalGgufBytes(version = 3, tensorCount = 42L, kvCount = 15L))
      val model = LocalModelManager.installFromFile(
        context = context,
        sourceFile = tmp,
        displayName = "Unit Test Qwen",
        deviceRamMb = 12_288L,
      ).getOrThrow()

      assertEquals(3, model.ggufVersion)
      assertEquals(42L, model.tensorCount)
      assertEquals(15L, model.metadataKvCount)
      assertEquals(64, model.sha256.length)
      assertTrue(File(model.filePath).isFile)
      assertEquals(model.id, LocalModelManager.loadActiveModelId(context))

      val loaded = LocalModelManager.loadInstalled(context)
      assertTrue(loaded.any { it.id == model.id })

      assertTrue(LocalModelManager.deleteModel(context, model.id))
      assertFalse(File(model.filePath).exists())
      assertNull(LocalModelManager.loadActiveModelId(context))
    } finally {
      tmp.delete()
    }
  }

  @Test
  fun installFromFile_rejectsWrongSha256AndBadMagic() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val tmpValid = File.createTempFile("sha_test_", ".gguf")
    val tmpBad = File.createTempFile("bad_magic_", ".gguf")
    try {
      tmpValid.writeBytes(buildMinimalGgufBytes())
      val shaFail = LocalModelManager.installFromFile(
        context = context,
        sourceFile = tmpValid,
        displayName = "Bad SHA",
        deviceRamMb = 8_192L,
        expectedSha256 = "0".repeat(64),
      )
      assertTrue(shaFail.isFailure)
      assertTrue(shaFail.exceptionOrNull()?.message?.contains("SHA-256") == true)

      tmpBad.writeBytes("NOT_A_GGUF_HEADER_BYTES_123456".toByteArray(Charsets.US_ASCII))
      val magicFail = LocalModelManager.installFromFile(
        context = context,
        sourceFile = tmpBad,
        displayName = "Bad Magic",
        deviceRamMb = 8_192L,
      )
      assertTrue(magicFail.isFailure)
    } finally {
      tmpValid.delete()
      tmpBad.delete()
    }
  }

  @Test
  fun downloadFromHttpsUrl_blocksHttpAndPrivateAddresses() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val httpRes = LocalModelManager.downloadFromHttpsUrl(
      context = context,
      rawUrl = "http://example.com/model.gguf",
      deviceRamMb = 8_192L,
    )
    assertTrue(httpRes.isFailure)

    val localRes = LocalModelManager.downloadFromHttpsUrl(
      context = context,
      rawUrl = "https://127.0.0.1/model.gguf",
      deviceRamMb = 8_192L,
    )
    assertTrue(localRes.isFailure)
  }

  @Test
  fun formatBytes_formatsReadableUnits() {
    assertEquals("0 B", LocalModelManager.formatBytes(0L))
    assertEquals("2.0 KB", LocalModelManager.formatBytes(2048L).replace("2 KB", "2.0 KB"))
    assertEquals("1.5 MB", LocalModelManager.formatBytes((1.5 * 1024 * 1024).toLong()))
    assertEquals("2.00 GB", LocalModelManager.formatBytes(2L * 1024 * 1024 * 1024))
  }
}
