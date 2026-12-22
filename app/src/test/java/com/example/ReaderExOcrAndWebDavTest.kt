package com.example

import com.example.data.reader.OfflineOcrManager
import com.example.data.sync.WebDavSyncClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReaderExOcrAndWebDavTest {

  @Test
  fun offlineOcrManager_normalizesLineBreaksAndDehyphenates() {
    val raw = "Reading trans-\nformed my mind.\r\n\r\n\r\nSecond   line   \n  \nEnd."
    val clean = OfflineOcrManager.normalizeOcrText(raw)
    assertTrue(clean.contains("transformed my mind."))
    assertFalse(clean.contains("\n\n\n"))
    assertFalse(clean.contains("\r"))
    assertEquals(7, OfflineOcrManager.wordCount(clean))
  }

  @Test
  fun webDavSyncClient_validatesHttpsAndLoopbackOnly() {
    assertTrue(WebDavSyncClient.validateServerUrl("https://cloud.example.com/dav/ReaderEX").isSuccess)
    assertTrue(WebDavSyncClient.validateServerUrl("http://127.0.0.1:8080/webdav").isSuccess)
    assertTrue(WebDavSyncClient.isLocalEndpoint("http://localhost:8080/dav"))

    // Remote cleartext HTTP, embedded credentials, and private IPs must be blocked.
    assertTrue(WebDavSyncClient.validateServerUrl("http://cloud.example.com/dav").isFailure)
    assertTrue(WebDavSyncClient.validateServerUrl("https://user:pass@cloud.example.com/dav").isFailure)
    assertTrue(WebDavSyncClient.validateServerUrl("https://192.168.1.50/dav").isFailure)
  }

  @Test
  fun webDavSyncClient_sanitizesFilenameAndBuildsRemoteUrl() {
    assertEquals("backup.enc.json", WebDavSyncClient.sanitizeFileName("../../etc/backup.enc.json"))
    assertEquals("readerex_backup.enc.json", WebDavSyncClient.sanitizeFileName("   "))
    val built = WebDavSyncClient.buildRemoteFileUrl("https://cloud.example.com/dav/", "../my backup.enc.json").getOrThrow()
    assertEquals("https://cloud.example.com/dav/my_backup.enc.json", built)
  }
}
