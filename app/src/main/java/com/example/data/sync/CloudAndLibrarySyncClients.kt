package com.example.data.sync

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.data.reader.OpdsUrlPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

// ---------------------------------------------------------------------------
// 1. KOReader Progress Sync Client (sync.koreader.rocks or self-hosted kosync)
// ---------------------------------------------------------------------------

data class KoReaderConfig(
  val serverUrl: String = "https://sync.koreader.rocks",
  val username: String = "",
  val hasPassword: Boolean = false,
  val lastStatus: String = "Not connected",
)

data class KoReaderProgress(
  val documentHash: String,
  val progress: String,
  val percentage: Float,
  val device: String,
  val timestamp: Long,
)

object KoReaderSyncClient {
  const val CREDENTIAL_ID = "koreader_sync_pass"
  private const val PREFS = "readerex_koreader"
  private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(20, TimeUnit.SECONDS)
      .followRedirects(false)
      .dns(PublicOrLoopbackDns)
      .build()
  }

  fun loadConfig(context: Context, hasPassword: Boolean): KoReaderConfig {
    val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    return KoReaderConfig(
      serverUrl = p.getString("url", "https://sync.koreader.rocks").orEmpty(),
      username = p.getString("user", "").orEmpty(),
      hasPassword = hasPassword,
      lastStatus = p.getString("status", "Not connected").orEmpty(),
    )
  }

  fun saveConfig(context: Context, serverUrl: String, username: String) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putString("url", serverUrl.trim().trimEnd('/'))
      .putString("user", username.trim())
      .apply()
  }

  fun saveStatus(context: Context, status: String) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putString("status", status)
      .apply()
  }

  fun md5Hex(input: String): String {
    val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
  }

  suspend fun testOrRegister(
    config: KoReaderConfig,
    password: String,
    registerIfMissing: Boolean = false,
  ): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val base = validateEndpoint(config.serverUrl).getOrThrow()
      require(config.username.isNotBlank() && password.isNotBlank()) {
        "KOReader username and password are required."
      }
      val passMd5 = md5Hex(password)
      val authReq = Request.Builder()
        .url("$base/users/auth")
        .header("x-auth-user", config.username)
        .header("x-auth-key", passMd5)
        .header("Accept", "application/vnd.koreader.v1+json")
        .get()
        .build()

      client.newCall(authReq).execute().use { resp ->
        if (resp.isSuccessful) {
          return@runCatching "Authenticated with KOReader sync server."
        }
        if (resp.code == 401 && registerIfMissing) {
          val regBody = JSONObject().apply {
            put("username", config.username)
            put("password", passMd5)
          }.toString().toRequestBody(JSON_MEDIA)
          val regReq = Request.Builder()
            .url("$base/users/create")
            .header("Accept", "application/vnd.koreader.v1+json")
            .post(regBody)
            .build()
          client.newCall(regReq).execute().use { regResp ->
            require(regResp.isSuccessful) { "KOReader register failed: HTTP ${regResp.code}" }
            return@runCatching "Registered & authorized on KOReader server."
          }
        }
        error("KOReader auth failed: HTTP ${resp.code}")
      }
    }
  }

  suspend fun pushProgress(
    config: KoReaderConfig,
    password: String,
    docHash: String,
    progressLoc: String,
    percentage: Float,
    deviceName: String = "ReaderEX-Android",
  ): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
      val base = validateEndpoint(config.serverUrl).getOrThrow()
      val payload = JSONObject().apply {
        put("document", docHash)
        put("progress", progressLoc)
        put("percentage", percentage.toDouble().coerceIn(0.0, 1.0))
        put("device", deviceName)
        put("device_id", md5Hex("readerex-${config.username}").take(16))
      }.toString()
      val req = Request.Builder()
        .url("$base/syncs/progress")
        .header("x-auth-user", config.username)
        .header("x-auth-key", md5Hex(password))
        .header("Accept", "application/vnd.koreader.v1+json")
        .put(payload.toRequestBody(JSON_MEDIA))
        .build()
      client.newCall(req).execute().use { resp ->
        require(resp.isSuccessful) { "KOReader push failed: HTTP ${resp.code}" }
      }
    }
  }

  suspend fun pullProgress(
    config: KoReaderConfig,
    password: String,
    docHash: String,
  ): Result<KoReaderProgress> = withContext(Dispatchers.IO) {
    runCatching {
      val base = validateEndpoint(config.serverUrl).getOrThrow()
      val safeHash = URLEncoder.encode(docHash, "UTF-8")
      val req = Request.Builder()
        .url("$base/syncs/progress/$safeHash")
        .header("x-auth-user", config.username)
        .header("x-auth-key", md5Hex(password))
        .header("Accept", "application/vnd.koreader.v1+json")
        .get()
        .build()
      client.newCall(req).execute().use { resp ->
        require(resp.isSuccessful) { "KOReader pull failed: HTTP ${resp.code}" }
        val json = JSONObject(resp.body?.string().orEmpty())
        KoReaderProgress(
          documentHash = json.optString("document", docHash),
          progress = json.optString("progress", ""),
          percentage = json.optDouble("percentage", 0.0).toFloat().coerceIn(0f, 1f),
          device = json.optString("device", ""),
          timestamp = json.optLong("timestamp", 0L),
        )
      }
    }
  }
}

// ---------------------------------------------------------------------------
// 2. S3-Compatible Encrypted Backup Sync (AWS Signature V4 in Pure Kotlin)
// ---------------------------------------------------------------------------

data class S3SyncConfig(
  val endpointUrl: String = "",
  val bucket: String = "",
  val region: String = "auto",
  val objectKey: String = "readerex/readerex_backup.enc.json",
  val accessKeyId: String = "",
  val hasSecretKey: Boolean = false,
  val lastStatus: String = "Not configured",
)

object S3SyncClient {
  const val CREDENTIAL_ID = "s3_secret_access_key"
  private const val PREFS = "readerex_s3"
  private const val MAX_OBJECT_BYTES = 25L * 1024L * 1024L

  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .writeTimeout(30, TimeUnit.SECONDS)
      .followRedirects(false)
      .dns(PublicOrLoopbackDns)
      .build()
  }

  fun loadConfig(context: Context, hasSecretKey: Boolean): S3SyncConfig {
    val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    return S3SyncConfig(
      endpointUrl = p.getString("endpoint", "").orEmpty(),
      bucket = p.getString("bucket", "").orEmpty(),
      region = p.getString("region", "auto").orEmpty().ifBlank { "auto" },
      objectKey = p.getString("object_key", "readerex/readerex_backup.enc.json").orEmpty(),
      accessKeyId = p.getString("access_key", "").orEmpty(),
      hasSecretKey = hasSecretKey,
      lastStatus = p.getString("status", "Not configured").orEmpty(),
    )
  }

  fun saveConfig(
    context: Context,
    endpointUrl: String,
    bucket: String,
    region: String,
    objectKey: String,
    accessKeyId: String,
  ) {
    val cleanKey = objectKey.trim().trimStart('/').ifBlank { "readerex/readerex_backup.enc.json" }
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putString("endpoint", endpointUrl.trim().trimEnd('/'))
      .putString("bucket", bucket.trim())
      .putString("region", region.trim().ifBlank { "auto" })
      .putString("object_key", cleanKey)
      .putString("access_key", accessKeyId.trim())
      .apply()
  }

  fun saveStatus(context: Context, status: String) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putString("status", status)
      .apply()
  }

  suspend fun uploadEncryptedBackup(
    config: S3SyncConfig,
    secretKey: String,
    encryptedEnvelopeJson: String,
  ): Result<Long> = withContext(Dispatchers.IO) {
    runCatching {
      val target = buildObjectUri(config)
      val payload = encryptedEnvelopeJson.toByteArray(Charsets.UTF_8)
      val req = buildSignedRequest(
        method = "PUT",
        targetUri = target,
        region = config.region,
        accessKeyId = config.accessKeyId,
        secretAccessKey = secretKey,
        payload = payload,
      )
      client.newCall(req).execute().use { resp ->
        require(resp.isSuccessful) { "S3 upload returned HTTP ${resp.code}." }
      }
      payload.size.toLong()
    }
  }

  suspend fun downloadEncryptedBackup(
    config: S3SyncConfig,
    secretKey: String,
  ): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val target = buildObjectUri(config)
      val req = buildSignedRequest(
        method = "GET",
        targetUri = target,
        region = config.region,
        accessKeyId = config.accessKeyId,
        secretAccessKey = secretKey,
        payload = ByteArray(0),
      )
      client.newCall(req).execute().use { resp ->
        require(resp.isSuccessful) { "S3 download returned HTTP ${resp.code}." }
        val body = resp.body ?: error("Empty S3 response.")
        val bytes = readBoundedBytes(body, MAX_OBJECT_BYTES)
        String(bytes, Charsets.UTF_8)
      }
    }
  }

  internal fun buildObjectUri(config: S3SyncConfig): URI {
    val base = validateEndpoint(config.endpointUrl).getOrThrow()
    require(config.bucket.isNotBlank() && !config.bucket.contains('/')) {
      "Valid S3 bucket name is required."
    }
    require(config.accessKeyId.isNotBlank()) { "S3 Access Key ID is required." }
    val uri = URI(base)
    val basePath = uri.path.orEmpty().trimEnd('/')
    val cleanKey = config.objectKey.trim().trimStart('/').split('/')
      .filter { it.isNotBlank() && it != "." && it != ".." }
      .joinToString("/")
    require(cleanKey.isNotBlank()) { "Invalid S3 object key." }
    return URI(uri.scheme, null, uri.host, uri.port, "$basePath/${config.bucket}/$cleanKey", null, null)
  }

  internal fun buildSignedRequest(
    method: String,
    targetUri: URI,
    region: String,
    accessKeyId: String,
    secretAccessKey: String,
    payload: ByteArray,
    timestamp: Date = Date(),
  ): Request {
    val amzFmt = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
      timeZone = TimeZone.getTimeZone("UTC")
    }
    val dateFmt = SimpleDateFormat("yyyyMMdd", Locale.US).apply {
      timeZone = TimeZone.getTimeZone("UTC")
    }
    val amzDate = amzFmt.format(timestamp)
    val dateStamp = dateFmt.format(timestamp)
    val hostHeader = if (targetUri.port > 0) "${targetUri.host}:${targetUri.port}" else targetUri.host
    val payloadHash = sha256Hex(payload)
    val canonicalUri = targetUri.rawPath.ifBlank { "/" }
    val canonicalHeaders = "host:$hostHeader\nx-amz-content-sha256:$payloadHash\nx-amz-date:$amzDate\n"
    val signedHeaders = "host;x-amz-content-sha256;x-amz-date"
    val canonicalRequest = "$method\n$canonicalUri\n\n$canonicalHeaders\n$signedHeaders\n$payloadHash"
    val scope = "$dateStamp/$region/s3/aws4_request"
    val stringToSign = "AWS4-HMAC-SHA256\n$amzDate\n$scope\n${sha256Hex(canonicalRequest.toByteArray(Charsets.UTF_8))}"

    val kDate = hmacSha256("AWS4$secretAccessKey".toByteArray(Charsets.UTF_8), dateStamp)
    val kRegion = hmacSha256(kDate, region)
    val kService = hmacSha256(kRegion, "s3")
    val kSigning = hmacSha256(kService, "aws4_request")
    val signature = hmacSha256(kSigning, stringToSign).joinToString("") { "%02x".format(it) }
    val authHeader = "AWS4-HMAC-SHA256 Credential=$accessKeyId/$scope, SignedHeaders=$signedHeaders, Signature=$signature"

    val builder = Request.Builder()
      .url(targetUri.toString())
      .header("Host", hostHeader)
      .header("x-amz-content-sha256", payloadHash)
      .header("x-amz-date", amzDate)
      .header("Authorization", authHeader)

    return if (method == "PUT") {
      builder.put(payload.toRequestBody("application/json; charset=utf-8".toMediaType())).build()
    } else {
      builder.get().build()
    }
  }

  private fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  private fun hmacSha256(key: ByteArray, data: String): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(key, "HmacSHA256"))
    return mac.doFinal(data.toByteArray(Charsets.UTF_8))
  }
}

// ---------------------------------------------------------------------------
// 3. Google Drive & OneDrive OAuth2 + PKCE Cloud Backup Client
// ---------------------------------------------------------------------------

enum class OAuthCloudProvider(val label: String, val scope: String) {
  GOOGLE_DRIVE("Google Drive", "https://www.googleapis.com/auth/drive.appdata"),
  ONEDRIVE("Microsoft OneDrive", "Files.ReadWrite.AppFolder offline_access"),
}

data class CloudOAuthConfig(
  val driveClientId: String = "",
  val oneDriveClientId: String = "",
  val driveConnected: Boolean = false,
  val oneDriveConnected: Boolean = false,
  val lastStatus: String = "Configure your OAuth Client ID to connect",
)

object CloudOAuthSyncClient {
  const val REDIRECT_URI = "com.aistudio.openreader.vqmkzr:/oauth2redirect"
  const val DRIVE_TOKEN_KEY = "oauth_google_drive_token"
  const val ONEDRIVE_TOKEN_KEY = "oauth_onedrive_token"
  private const val PREFS = "readerex_cloud_oauth"
  private const val BACKUP_FILENAME = "readerex_backup.enc.json"

  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .followRedirects(false)
      .dns(PublicOrLoopbackDns)
      .build()
  }

  fun loadConfig(context: Context, hasDriveToken: Boolean, hasOneDriveToken: Boolean): CloudOAuthConfig {
    val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    return CloudOAuthConfig(
      driveClientId = p.getString("drive_client_id", "").orEmpty(),
      oneDriveClientId = p.getString("onedrive_client_id", "").orEmpty(),
      driveConnected = hasDriveToken,
      oneDriveConnected = hasOneDriveToken,
      lastStatus = p.getString("status", "Enter your OAuth Client ID to link Drive or OneDrive").orEmpty(),
    )
  }

  fun saveClientIds(context: Context, driveClientId: String, oneDriveClientId: String) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putString("drive_client_id", driveClientId.trim())
      .putString("onedrive_client_id", oneDriveClientId.trim())
      .apply()
  }

  fun saveStatus(context: Context, status: String) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putString("status", status)
      .apply()
  }

  fun beginPkceAuth(context: Context, provider: OAuthCloudProvider, clientId: String): Result<Uri> = runCatching {
    require(clientId.isNotBlank()) { "Enter your ${provider.label} OAuth Client ID first." }
    val verifierBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
    val codeVerifier = Base64.encodeToString(verifierBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    val challengeBytes = MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII))
    val codeChallenge = Base64.encodeToString(challengeBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    val stateToken = Base64.encodeToString(
      ByteArray(16).also { SecureRandom().nextBytes(it) },
      Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
    )

    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putString("pending_provider", provider.name)
      .putString("pending_verifier", codeVerifier)
      .putString("pending_state", stateToken)
      .putString("pending_client_id", clientId.trim())
      .apply()

    val authEndpoint = when (provider) {
      OAuthCloudProvider.GOOGLE_DRIVE -> "https://accounts.google.com/o/oauth2/v2/auth"
      OAuthCloudProvider.ONEDRIVE -> "https://login.microsoftonline.com/common/oauth2/v2.0/authorize"
    }
    Uri.parse(authEndpoint).buildUpon()
      .appendQueryParameter("client_id", clientId.trim())
      .appendQueryParameter("redirect_uri", REDIRECT_URI)
      .appendQueryParameter("response_type", "code")
      .appendQueryParameter("scope", provider.scope)
      .appendQueryParameter("code_challenge", codeChallenge)
      .appendQueryParameter("code_challenge_method", "S256")
      .appendQueryParameter("state", stateToken)
      .build()
  }

  suspend fun completePkceCallback(context: Context, callbackUri: Uri): Result<OAuthCloudProvider> =
    withContext(Dispatchers.IO) {
      runCatching {
        val err = callbackUri.getQueryParameter("error")
        require(err.isNullOrBlank()) { "OAuth declined: $err" }
        val code = callbackUri.getQueryParameter("code") ?: error("Missing authorization code.")
        val returnedState = callbackUri.getQueryParameter("state").orEmpty()

        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val expectedState = p.getString("pending_state", "").orEmpty()
        val verifier = p.getString("pending_verifier", "").orEmpty()
        val clientId = p.getString("pending_client_id", "").orEmpty()
        val providerName = p.getString("pending_provider", "").orEmpty()
        require(expectedState.isNotBlank() && returnedState == expectedState) {
          "OAuth state mismatch; try signing in again."
        }
        val provider = OAuthCloudProvider.valueOf(providerName)
        p.edit().remove("pending_state").remove("pending_verifier").apply()

        val tokenEndpoint = when (provider) {
          OAuthCloudProvider.GOOGLE_DRIVE -> "https://oauth2.googleapis.com/token"
          OAuthCloudProvider.ONEDRIVE -> "https://login.microsoftonline.com/common/oauth2/v2.0/token"
        }
        val body = FormBody.Builder()
          .add("client_id", clientId)
          .add("code", code)
          .add("redirect_uri", REDIRECT_URI)
          .add("grant_type", "authorization_code")
          .add("code_verifier", verifier)
          .build()

        val req = Request.Builder().url(tokenEndpoint).post(body).build()
        val accessToken = client.newCall(req).execute().use { resp ->
          val raw = resp.body?.string().orEmpty()
          require(resp.isSuccessful) { "Token exchange failed: HTTP ${resp.code}" }
          JSONObject(raw).getString("access_token")
        }
        com.example.data.security.SecureCredentialStore(context).putSecret(
          if (provider == OAuthCloudProvider.GOOGLE_DRIVE) DRIVE_TOKEN_KEY else ONEDRIVE_TOKEN_KEY,
          accessToken,
        )
        provider
      }
    }

  suspend fun uploadEncryptedBackup(
    provider: OAuthCloudProvider,
    accessToken: String,
    encryptedEnvelopeJson: String,
  ): Result<Long> = withContext(Dispatchers.IO) {
    runCatching {
      require(accessToken.isNotBlank()) { "Sign in to ${provider.label} first." }
      val payload = encryptedEnvelopeJson.toByteArray(Charsets.UTF_8)
      when (provider) {
        OAuthCloudProvider.ONEDRIVE -> {
          val url = "https://graph.microsoft.com/v1.0/me/drive/special/approot:/$BACKUP_FILENAME:/content"
          val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .put(payload.toRequestBody("application/json".toMediaType()))
            .build()
          client.newCall(req).execute().use { resp ->
            require(resp.isSuccessful) { "OneDrive upload failed: HTTP ${resp.code}" }
          }
        }
        OAuthCloudProvider.GOOGLE_DRIVE -> {
          val existingId = findDriveAppDataFileId(accessToken)
          if (existingId != null) {
            val req = Request.Builder()
              .url("https://www.googleapis.com/upload/drive/v3/files/$existingId?uploadType=media")
              .header("Authorization", "Bearer $accessToken")
              .patch(payload.toRequestBody("application/json".toMediaType()))
              .build()
            client.newCall(req).execute().use { resp ->
              require(resp.isSuccessful) { "Google Drive update failed: HTTP ${resp.code}" }
            }
          } else {
            val boundary = "readerex_bnd_${System.currentTimeMillis()}"
            val meta = JSONObject().apply {
              put("name", BACKUP_FILENAME)
              put("parents", org.json.JSONArray().put("appDataFolder"))
            }.toString()
            val multipart = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$boundary\r\nContent-Type: application/json\r\n\r\n$encryptedEnvelopeJson\r\n--$boundary--"
            val req = Request.Builder()
              .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart")
              .header("Authorization", "Bearer $accessToken")
              .post(multipart.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
              .build()
            client.newCall(req).execute().use { resp ->
              require(resp.isSuccessful) { "Google Drive upload failed: HTTP ${resp.code}" }
            }
          }
        }
      }
      payload.size.toLong()
    }
  }

  suspend fun downloadEncryptedBackup(
    provider: OAuthCloudProvider,
    accessToken: String,
  ): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      require(accessToken.isNotBlank()) { "Sign in to ${provider.label} first." }
      val url = when (provider) {
        OAuthCloudProvider.ONEDRIVE ->
          "https://graph.microsoft.com/v1.0/me/drive/special/approot:/$BACKUP_FILENAME:/content"
        OAuthCloudProvider.GOOGLE_DRIVE -> {
          val fileId = findDriveAppDataFileId(accessToken)
            ?: error("No ReaderEX backup found in Google Drive AppData.")
          "https://www.googleapis.com/drive/v3/files/$fileId?alt=media"
        }
      }
      val req = Request.Builder()
        .url(url)
        .header("Authorization", "Bearer $accessToken")
        .get()
        .build()
      client.newCall(req).execute().use { resp ->
        require(resp.isSuccessful) { "${provider.label} download failed: HTTP ${resp.code}" }
        val body = resp.body ?: error("Empty cloud response.")
        String(readBoundedBytes(body, 25L * 1024L * 1024L), Charsets.UTF_8)
      }
    }
  }

  private fun findDriveAppDataFileId(accessToken: String): String? {
    val req = Request.Builder()
      .url("https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=name%3D'$BACKUP_FILENAME'&fields=files(id,name)")
      .header("Authorization", "Bearer $accessToken")
      .get()
      .build()
    return client.newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) return@use null
      val json = JSONObject(resp.body?.string().orEmpty())
      json.optJSONArray("files")?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
    }
  }
}

// ---------------------------------------------------------------------------
// Shared endpoint validation & bounded streaming helpers
// ---------------------------------------------------------------------------

private fun validateEndpoint(rawUrl: String): Result<String> = runCatching {
  val trimmed = rawUrl.trim().trimEnd('/')
  val uri = URI(trimmed)
  val scheme = uri.scheme?.lowercase().orEmpty()
  val host = uri.host?.lowercase()?.trim()?.removePrefix("[")?.removeSuffix("]").orEmpty()
  require(host.isNotBlank() && uri.userInfo == null) { "Invalid server URL." }
  if (scheme == "http" && (host == "127.0.0.1" || host == "localhost" || host == "::1")) {
    trimmed
  } else {
    OpdsUrlPolicy.validatePublicHttpsUrl(trimmed).getOrThrow().toString().trimEnd('/')
  }
}

private object PublicOrLoopbackDns : Dns {
  override fun lookup(hostname: String): List<InetAddress> {
    val bare = hostname.removePrefix("[").removeSuffix("]").lowercase()
    val addresses = Dns.SYSTEM.lookup(hostname)
    if (bare != "localhost" && bare != "127.0.0.1" && bare != "::1") {
      OpdsUrlPolicy.verifyAddressesPublic(hostname, addresses)
    }
    return addresses
  }
}

private fun readBoundedBytes(body: okhttp3.ResponseBody, maxBytes: Long): ByteArray {
  val declared = body.contentLength()
  if (declared > maxBytes) error("Remote file exceeds 25 MB limit.")
  val out = java.io.ByteArrayOutputStream()
  body.byteStream().use { input ->
    val buf = ByteArray(8192)
    var total = 0L
    while (true) {
      val n = input.read(buf)
      if (n == -1) break
      total += n
      if (total > maxBytes) error("Remote download exceeds 25 MB limit.")
      out.write(buf, 0, n)
    }
  }
  return out.toByteArray()
}
