package com.example.data.sync

import android.content.Context
import com.example.data.reader.OpdsUrlPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.util.concurrent.TimeUnit

data class WebDavConfig(
  val serverUrl: String = "",
  val username: String = "",
  val remoteFileName: String = "readerex_backup.enc.json",
  val lastSyncStatus: String = "Not synced yet",
  val hasPassword: Boolean = false,
)

data class WebDavResult<T>(
  val value: T,
  val bytesTransferred: Long,
)

/**
 * Real WebDAV client for encrypted AES-256-GCM backup sync (e.g. Nextcloud, ownCloud, Synology, local NAS).
 *
 * Security invariants:
 * - Only uploads AES-256-GCM encrypted backup envelopes; never uploads raw books or plaintext keys.
 * - Requires HTTPS for remote servers; allows HTTP only on loopback (`127.0.0.1`/`localhost`).
 * - Passwords are stored exclusively in Android Keystore via `SecureCredentialStore`.
 */
object WebDavSyncClient {
  const val CREDENTIAL_ID = "webdav_sync"
  private const val PREFS_NAME = "readerex_webdav"
  private const val KEY_URL = "server_url"
  private const val KEY_USERNAME = "username"
  private const val KEY_FILE_NAME = "remote_file_name"
  private const val KEY_LAST_STATUS = "last_sync_status"
  private const val MAX_BACKUP_BYTES = 25L * 1024L * 1024L // 25 MB safety cap
  private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .writeTimeout(30, TimeUnit.SECONDS)
      .followRedirects(false)
      .dns(object : okhttp3.Dns {
        override fun lookup(hostname: String): List<java.net.InetAddress> {
          val bare = hostname.removePrefix("[").removeSuffix("]").lowercase()
          val resolved = okhttp3.Dns.SYSTEM.lookup(hostname)
          if (bare != "localhost" && bare != "127.0.0.1" && bare != "::1") {
            OpdsUrlPolicy.verifyAddressesPublic(hostname, resolved)
          }
          return resolved
        }
      })
      .build()
  }

  fun loadConfig(context: Context, hasPassword: Boolean): WebDavConfig {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return WebDavConfig(
      serverUrl = prefs.getString(KEY_URL, "").orEmpty(),
      username = prefs.getString(KEY_USERNAME, "").orEmpty(),
      remoteFileName = sanitizeFileName(prefs.getString(KEY_FILE_NAME, "readerex_backup.enc.json").orEmpty()),
      lastSyncStatus = prefs.getString(KEY_LAST_STATUS, "Not synced yet").orEmpty(),
      hasPassword = hasPassword,
    )
  }

  fun saveConfig(context: Context, serverUrl: String, username: String, remoteFileName: String) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
      .putString(KEY_URL, serverUrl.trim())
      .putString(KEY_USERNAME, username.trim())
      .putString(KEY_FILE_NAME, sanitizeFileName(remoteFileName))
      .apply()
  }

  fun saveStatus(context: Context, status: String) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
      .putString(KEY_LAST_STATUS, status)
      .apply()
  }

  fun sanitizeFileName(raw: String): String {
    val cleaned = raw
      .replace('\\', '/')
      .substringAfterLast('/')
      .replace(Regex("[^a-zA-Z0-9._-]"), "_")
      .trim('.', '_', ' ')
      .take(80)
    return if (cleaned.isBlank()) "readerex_backup.enc.json" else cleaned
  }

  private fun normalizedBareHost(uri: URI): String =
    uri.host?.lowercase()?.trim()?.removePrefix("[")?.removeSuffix("]").orEmpty()

  fun validateServerUrl(rawUrl: String): Result<URI> = runCatching {
    val trimmed = rawUrl.trim()
    val uri = URI(trimmed)
    val scheme = uri.scheme?.lowercase().orEmpty()
    val host = normalizedBareHost(uri)
    require(host.isNotBlank()) { "Enter a valid WebDAV server URL." }
    require(uri.userInfo == null) { "Do not embed credentials inside the URL." }
    if (scheme == "http" && (host == "127.0.0.1" || host == "localhost" || host == "::1")) {
      return@runCatching uri
    }
    OpdsUrlPolicy.validatePublicHttpsUrl(trimmed).getOrThrow()
  }

  fun isLocalEndpoint(rawUrl: String): Boolean {
    val host = runCatching { normalizedBareHost(URI(rawUrl.trim())) }.getOrDefault("")
    return host == "127.0.0.1" || host == "localhost" || host == "::1"
  }

  fun buildRemoteFileUrl(serverUrl: String, remoteFileName: String): Result<String> = runCatching {
    val baseUri = validateServerUrl(serverUrl).getOrThrow()
    val safeName = sanitizeFileName(remoteFileName)
    val basePath = baseUri.path.orEmpty().trimEnd('/')
    val newPath = "$basePath/$safeName"
    URI(
      baseUri.scheme,
      null,
      baseUri.host,
      baseUri.port,
      newPath,
      baseUri.query,
      null,
    ).toString()
  }

  suspend fun testConnection(config: WebDavConfig, password: String?): Result<WebDavResult<String>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val baseUrl = validateServerUrl(config.serverUrl).getOrThrow().toString()
        val req = requestBuilder(baseUrl, config.username, password)
          .method("OPTIONS", null)
          .build()
        client.newCall(req).execute().use { resp ->
          when (resp.code) {
            in 200..299, 207 -> {
              val davHeader = resp.header("DAV")
              val msg = if (!davHeader.isNullOrBlank()) "Connected (WebDAV $davHeader)" else "Connected (HTTP ${resp.code})"
              WebDavResult(msg, 64L)
            }
            401, 403 -> error("Authentication failed (HTTP ${resp.code}). Check username/password.")
            else -> error("Server responded HTTP ${resp.code}.")
          }
        }
      }
    }

  suspend fun uploadEncryptedBackup(
    config: WebDavConfig,
    password: String?,
    encryptedEnvelope: String,
  ): Result<WebDavResult<Unit>> = withContext(Dispatchers.IO) {
    runCatching {
      val targetUrl = buildRemoteFileUrl(config.serverUrl, config.remoteFileName).getOrThrow()
      val bytes = encryptedEnvelope.toByteArray(Charsets.UTF_8)
      require(bytes.size <= MAX_BACKUP_BYTES) { "Encrypted backup exceeds 25 MB upload limit." }
      val req = requestBuilder(targetUrl, config.username, password)
        .put(bytes.toRequestBody(JSON_MEDIA))
        .build()
      client.newCall(req).execute().use { resp ->
        when (resp.code) {
          in 200..299 -> WebDavResult(Unit, bytes.size.toLong())
          401, 403 -> error("Authentication failed (HTTP ${resp.code}).")
          404, 409 -> error("Remote folder does not exist (HTTP ${resp.code}). Verify WebDAV path.")
          else -> error("Upload failed (HTTP ${resp.code}).")
        }
      }
    }
  }

  suspend fun downloadEncryptedBackup(
    config: WebDavConfig,
    password: String?,
  ): Result<WebDavResult<String>> = withContext(Dispatchers.IO) {
    runCatching {
      val targetUrl = buildRemoteFileUrl(config.serverUrl, config.remoteFileName).getOrThrow()
      val req = requestBuilder(targetUrl, config.username, password)
        .get()
        .build()
      client.newCall(req).execute().use { resp ->
        when (resp.code) {
          in 200..299 -> {
            val body = resp.body ?: error("Empty backup response.")
            val len = body.contentLength()
            if (len > MAX_BACKUP_BYTES) error("Remote backup exceeds 25 MB safety limit.")
            val bytes = body.byteStream().use { input ->
              val out = java.io.ByteArrayOutputStream()
              val buf = ByteArray(8192)
              var total = 0L
              while (true) {
                val read = input.read(buf)
                if (read == -1) break
                total += read
                require(total <= MAX_BACKUP_BYTES) { "Remote backup exceeds 25 MB safety limit." }
                out.write(buf, 0, read)
              }
              out.toByteArray()
            }
            WebDavResult(String(bytes, Charsets.UTF_8), bytes.size.toLong())
          }
          401, 403 -> error("Authentication failed (HTTP ${resp.code}).")
          404 -> error("No remote backup found (${config.remoteFileName}). Upload one first.")
          else -> error("Download failed (HTTP ${resp.code}).")
        }
      }
    }
  }

  private fun requestBuilder(url: String, username: String, password: String?): Request.Builder {
    val builder = Request.Builder().url(url)
    if (username.isNotBlank() && !password.isNullOrBlank()) {
      builder.header("Authorization", Credentials.basic(username.trim(), password))
    }
    return builder
  }
}
