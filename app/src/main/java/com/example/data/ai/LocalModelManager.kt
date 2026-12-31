package com.example.data.ai

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.example.data.reader.OpdsUrlPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetAddress
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

data class InstalledGgufModel(
  val id: String,
  val displayName: String,
  val fileName: String,
  val filePath: String,
  val sizeBytes: Long,
  val sha256: String,
  val ggufVersion: Int,
  val tensorCount: Long,
  val metadataKvCount: Long,
  val estimatedRamMb: Long,
  val fitsComfortably: Boolean,
  val sourceType: String,
  val sourceUrl: String = "",
  val installedAtMs: Long = System.currentTimeMillis(),
)

data class ModelInstallProgress(
  val isActive: Boolean = false,
  val label: String = "",
  val bytesProcessed: Long = 0L,
  val totalBytes: Long = -1L,
  val isNetworkDownload: Boolean = false,
  val error: String? = null,
)

/**
 * Manages app-private `.gguf` model installation, HTTPS downloading (with SSRF checks and resume),
 * SHA-256 verification, 24-byte GGUF header validation, storage checks, and deletion.
 *
 * Note: This installs and manages real model files locally for Ollama / llama-server / Hyoukan
 * workflows and future native `llama.cpp` + Vulkan integration. It does NOT run embedded inference.
 */
object LocalModelManager {
  private const val PREFS_NAME = "readerex_models"
  private const val KEY_MODELS_JSON = "installed_models_json"
  private const val KEY_ACTIVE_MODEL_ID = "active_model_id"
  private const val MODELS_SUBDIR = "models"
  private const val MAX_MODEL_BYTES = 16L * 1024L * 1024L * 1024L // 16 GB safety cap
  private const val BUFFER_BYTES = 64 * 1024

  private val publicHttpsClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(60, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .dns(object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
          val resolved = InetAddress.getAllByName(hostname).toList()
          OpdsUrlPolicy.verifyAddressesPublic(hostname, resolved)
          return resolved
        }
      })
      .addNetworkInterceptor { chain ->
        val req = chain.request()
        OpdsUrlPolicy.validatePublicHttpsUrl(req.url.toString()).getOrThrow()
        chain.proceed(req)
      }
      .build()
  }

  fun modelsDir(context: Context): File {
    val dir = File(context.filesDir, MODELS_SUBDIR)
    if (!dir.exists()) dir.mkdirs()
    return dir
  }

  fun sanitizeFileName(raw: String): String {
    val base = raw
      .replace('\\', '/')
      .substringAfterLast('/')
      .replace(Regex("[^a-zA-Z0-9._-]"), "_")
      .trim('.', '_', ' ')
      .take(100)
    val withFallback = if (base.isBlank()) "model.gguf" else base
    return if (withFallback.lowercase().endsWith(".gguf")) withFallback else "$withFallback.gguf"
  }

  fun availableStorageBytes(context: Context): Long = runCatching {
    val dir = modelsDir(context)
    StatFs(dir.absolutePath).availableBytes
  }.getOrDefault(0L)

  fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
      bytes >= gb -> "%.2f GB".format(bytes / gb)
      bytes >= mb -> "%.1f MB".format(bytes / mb)
      bytes >= kb -> "%.0f KB".format(bytes / kb)
      else -> "$bytes B"
    }
  }

  fun loadInstalled(context: Context): List<InstalledGgufModel> {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val raw = prefs.getString(KEY_MODELS_JSON, null) ?: return emptyList()
    val parsed = parseRegistryJson(raw)
    val existing = parsed.filter { File(it.filePath).isFile }
    if (existing.size != parsed.size) {
      saveInstalled(context, existing)
    }
    return existing.sortedByDescending { it.installedAtMs }
  }

  fun saveInstalled(context: Context, models: List<InstalledGgufModel>) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putString(KEY_MODELS_JSON, serializeRegistryJson(models)).apply()
  }

  fun loadActiveModelId(context: Context): String? =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getString(KEY_ACTIVE_MODEL_ID, null)
      ?.takeIf { it.isNotBlank() }

  fun setActiveModelId(context: Context, modelId: String?) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_ACTIVE_MODEL_ID, modelId)
      .apply()
  }

  suspend fun installFromUri(
    context: Context,
    uri: Uri,
    deviceRamMb: Long,
    onProgress: (bytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
  ): Result<InstalledGgufModel> = withContext(Dispatchers.IO) {
    runCatching {
      var rawName = "model.gguf"
      var declaredSize = -1L
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
        ?.use { c ->
          if (c.moveToFirst()) {
            rawName = c.getString(0) ?: rawName
            if (!c.isNull(1)) declaredSize = c.getLong(1)
          }
        }

      if (declaredSize > MAX_MODEL_BYTES) {
        error("File exceeds 16 GB safety limit.")
      }
      if (declaredSize > 0L) {
        val freeBytes = availableStorageBytes(context)
        if (freeBytes > 0L && declaredSize + (64L * 1024L * 1024L) > freeBytes) {
          error("Not enough storage space (need ~${formatBytes(declaredSize)}, have ${formatBytes(freeBytes)}).")
        }
      }

      val safeName = sanitizeFileName(rawName)
      val dir = modelsDir(context)
      val uniqueId = UUID.randomUUID().toString()
      val partFile = File(dir, ".import_$uniqueId.part")
      val digest = MessageDigest.getInstance("SHA-256")
      var copied = 0L

      try {
        context.contentResolver.openInputStream(uri)?.use { input ->
          FileOutputStream(partFile).use { out ->
            val buf = ByteArray(BUFFER_BYTES)
            var read: Int
            while (input.read(buf).also { read = it } != -1) {
              currentCoroutineContext().ensureActive()
              copied += read
              if (copied > MAX_MODEL_BYTES) {
                error("File exceeds 16 GB safety limit.")
              }
              digest.update(buf, 0, read)
              out.write(buf, 0, read)
              onProgress(copied, declaredSize)
            }
          }
        } ?: error("Could not open selected file.")

        val inspection = FileInputStream(partFile).use { inp ->
          GgufMetadataParser.inspectHeader(inp, copied, contextLength = 4096, deviceRamMb = deviceRamMb).getOrThrow()
        }
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        val finalFile = uniqueTargetFile(dir, safeName)
        if (!partFile.renameTo(finalFile)) {
          partFile.copyTo(finalFile, overwrite = true)
          partFile.delete()
        }

        val model = InstalledGgufModel(
          id = uniqueId,
          displayName = safeName.removeSuffix(".gguf"),
          fileName = finalFile.name,
          filePath = finalFile.absolutePath,
          sizeBytes = copied,
          sha256 = sha256,
          ggufVersion = inspection.version,
          tensorCount = inspection.tensorCount,
          metadataKvCount = inspection.metadataKvCount,
          estimatedRamMb = inspection.estimatedRamMb,
          fitsComfortably = inspection.fitsComfortably,
          sourceType = "LOCAL_IMPORT",
        )
        val updated = listOf(model) + loadInstalled(context)
        saveInstalled(context, updated)
        if (loadActiveModelId(context) == null) setActiveModelId(context, model.id)
        model
      } catch (t: Throwable) {
        partFile.delete()
        throw t
      }
    }
  }

  /**
   * Installs an existing local `.gguf` file into app-private storage (validating header + SHA-256).
   */
  suspend fun installFromFile(
    context: Context,
    sourceFile: File,
    displayName: String,
    deviceRamMb: Long,
    expectedSha256: String? = null,
    sourceType: String = "LOCAL_IMPORT",
    sourceUrl: String = "",
  ): Result<InstalledGgufModel> = withContext(Dispatchers.IO) {
    runCatching {
      require(sourceFile.isFile) { "Source file does not exist." }
      val fileSize = sourceFile.length()
      require(fileSize in 24L..MAX_MODEL_BYTES) { "Invalid model file size." }

      val expectedClean = parseOptionalSha256(expectedSha256)
      val inspection = FileInputStream(sourceFile).use { inp ->
        GgufMetadataParser.inspectHeader(inp, fileSize, contextLength = 4096, deviceRamMb = deviceRamMb).getOrThrow()
      }
      val sha256 = computeSha256(sourceFile)
      if (expectedClean != null && expectedClean != sha256) {
        error("SHA-256 mismatch (expected ${expectedClean.take(12)}…, got ${sha256.take(12)}…).")
      }

      val dir = modelsDir(context)
      val safeName = sanitizeFileName(displayName.ifBlank { sourceFile.name })
      val finalFile = uniqueTargetFile(dir, safeName)
      ensureInsideDir(dir, finalFile)
      sourceFile.copyTo(finalFile, overwrite = true)

      val model = InstalledGgufModel(
        id = UUID.randomUUID().toString(),
        displayName = displayName.trim().ifBlank { safeName.removeSuffix(".gguf") }.take(100),
        fileName = finalFile.name,
        filePath = finalFile.absolutePath,
        sizeBytes = fileSize,
        sha256 = sha256,
        ggufVersion = inspection.version,
        tensorCount = inspection.tensorCount,
        metadataKvCount = inspection.metadataKvCount,
        estimatedRamMb = inspection.estimatedRamMb,
        fitsComfortably = inspection.fitsComfortably,
        sourceType = sourceType,
        sourceUrl = sourceUrl,
      )
      val updated = listOf(model) + loadInstalled(context)
      saveInstalled(context, updated)
      if (loadActiveModelId(context) == null) setActiveModelId(context, model.id)
      model
    }
  }

  /**
   * Downloads a `.gguf` file from a public HTTPS URL with SSRF/redirect guards, Range resume,
   * GGUF header validation, and optional SHA-256 verification.
   */
  suspend fun downloadFromHttpsUrl(
    context: Context,
    rawUrl: String,
    displayName: String = "",
    deviceRamMb: Long,
    expectedSha256: String? = null,
    onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
  ): Result<InstalledGgufModel> = withContext(Dispatchers.IO) {
    runCatching {
      val expectedClean = parseOptionalSha256(expectedSha256)
      val cleanUrl = rawUrl.trim()
      val uri = OpdsUrlPolicy.validatePublicHttpsUrl(cleanUrl).getOrThrow()
      val inferredName = displayName.trim().ifBlank {
        uri.path?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "downloaded_model.gguf"
      }
      val safeName = sanitizeFileName(inferredName)
      val dir = modelsDir(context)
      val urlHash = sha256Short(cleanUrl)
      val partFile = File(dir, ".dl_$urlHash.part")
      ensureInsideDir(dir, partFile)

      var downloaded = 0L
      var allowRange = true
      var attempt = 0
      try {
        while (true) {
          val existingBytes = if (allowRange && partFile.exists() && partFile.length() > 0L) partFile.length() else 0L
          val reqBuilder = Request.Builder().url(cleanUrl)
          if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
          }

          var retryWithoutRange = false
          publicHttpsClient.newCall(reqBuilder.build()).execute().use { response ->
            if (response.code == 416 && existingBytes > 0L && attempt == 0) {
              partFile.delete()
              allowRange = false
              attempt++
              retryWithoutRange = true
              return@use
            }
            if (!response.isSuccessful && response.code != 206) {
              error("Download failed (HTTP ${response.code}). Check the direct .gguf URL.")
            }
            val body = response.body ?: error("Empty response body.")
            val resumed = response.code == 206 && existingBytes > 0L
            val contentLen = body.contentLength()
            val totalExpected = if (contentLen > 0L) {
              if (resumed) existingBytes + contentLen else contentLen
            } else -1L

            if (totalExpected > MAX_MODEL_BYTES) {
              error("Remote file exceeds 16 GB safety limit.")
            }
            val remainingBytes = if (contentLen > 0L) contentLen else 0L
            if (remainingBytes > 0L) {
              val freeBytes = availableStorageBytes(context)
              if (freeBytes > 0L && remainingBytes + (64L * 1024L * 1024L) > freeBytes) {
                error("Not enough storage space (need ~${formatBytes(remainingBytes)}, have ${formatBytes(freeBytes)}).")
              }
            }

            downloaded = if (resumed) existingBytes else 0L
            FileOutputStream(partFile, resumed).use { out ->
              body.byteStream().use { input ->
                val buf = ByteArray(BUFFER_BYTES)
                var read: Int
                while (input.read(buf).also { read = it } != -1) {
                  currentCoroutineContext().ensureActive()
                  downloaded += read
                  if (downloaded > MAX_MODEL_BYTES) {
                    error("Download exceeded 16 GB safety limit.")
                  }
                  out.write(buf, 0, read)
                  onProgress(downloaded, totalExpected)
                }
              }
            }
          }
          if (!retryWithoutRange) break
        }

        val inspection = FileInputStream(partFile).use { inp ->
          GgufMetadataParser.inspectHeader(inp, downloaded, contextLength = 4096, deviceRamMb = deviceRamMb).getOrThrow()
        }
        val sha256 = computeSha256(partFile)
        if (expectedClean != null && expectedClean != sha256) {
          partFile.delete()
          error("SHA-256 verification failed! Expected ${expectedClean.take(12)}…, got ${sha256.take(12)}….")
        }

        val finalFile = uniqueTargetFile(dir, safeName)
        ensureInsideDir(dir, finalFile)
        if (!partFile.renameTo(finalFile)) {
          partFile.copyTo(finalFile, overwrite = true)
          partFile.delete()
        }

        val model = InstalledGgufModel(
          id = UUID.randomUUID().toString(),
          displayName = displayName.trim().ifBlank { safeName.removeSuffix(".gguf") }.take(100),
          fileName = finalFile.name,
          filePath = finalFile.absolutePath,
          sizeBytes = downloaded,
          sha256 = sha256,
          ggufVersion = inspection.version,
          tensorCount = inspection.tensorCount,
          metadataKvCount = inspection.metadataKvCount,
          estimatedRamMb = inspection.estimatedRamMb,
          fitsComfortably = inspection.fitsComfortably,
          sourceType = "HTTPS_DOWNLOAD",
          sourceUrl = cleanUrl,
        )
        val updated = listOf(model) + loadInstalled(context)
        saveInstalled(context, updated)
        if (loadActiveModelId(context) == null) setActiveModelId(context, model.id)
        model
      } catch (cancel: CancellationException) {
        // Keep .part file so user can resume interrupted download later.
        throw cancel
      } catch (t: Throwable) {
        // Only remove invalid completed/bad files; preserve partial network bytes for resume only on IO.
        if (t is IllegalArgumentException || t is IllegalStateException) {
          partFile.delete()
        }
        throw t
      }
    }
  }

  fun deleteModel(context: Context, modelId: String): Boolean {
    val current = loadInstalled(context)
    val target = current.firstOrNull { it.id == modelId } ?: return false
    val dir = modelsDir(context)
    val file = File(target.filePath)
    if (file.exists() && isInsideDir(dir, file)) {
      file.delete()
    }
    saveInstalled(context, current.filterNot { it.id == modelId })
    if (loadActiveModelId(context) == modelId) {
      setActiveModelId(context, current.firstOrNull { it.id != modelId }?.id)
    }
    return true
  }

  internal fun serializeRegistryJson(models: List<InstalledGgufModel>): String {
    val arr = JSONArray()
    models.forEach { m ->
      arr.put(
        JSONObject().apply {
          put("id", m.id)
          put("displayName", m.displayName)
          put("fileName", m.fileName)
          put("filePath", m.filePath)
          put("sizeBytes", m.sizeBytes)
          put("sha256", m.sha256)
          put("ggufVersion", m.ggufVersion)
          put("tensorCount", m.tensorCount)
          put("metadataKvCount", m.metadataKvCount)
          put("estimatedRamMb", m.estimatedRamMb)
          put("fitsComfortably", m.fitsComfortably)
          put("sourceType", m.sourceType)
          put("sourceUrl", m.sourceUrl)
          put("installedAtMs", m.installedAtMs)
        }
      )
    }
    return arr.toString()
  }

  internal fun parseRegistryJson(raw: String): List<InstalledGgufModel> = runCatching {
    val arr = JSONArray(raw)
    buildList {
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id")
        val path = o.optString("filePath")
        if (id.isBlank() || path.isBlank()) continue
        add(
          InstalledGgufModel(
            id = id,
            displayName = o.optString("displayName", "GGUF Model"),
            fileName = o.optString("fileName", "model.gguf"),
            filePath = path,
            sizeBytes = o.optLong("sizeBytes", 0L),
            sha256 = o.optString("sha256"),
            ggufVersion = o.optInt("ggufVersion", 3),
            tensorCount = o.optLong("tensorCount", 0L),
            metadataKvCount = o.optLong("metadataKvCount", 0L),
            estimatedRamMb = o.optLong("estimatedRamMb", 0L),
            fitsComfortably = o.optBoolean("fitsComfortably", false),
            sourceType = o.optString("sourceType", "LOCAL_IMPORT"),
            sourceUrl = o.optString("sourceUrl"),
            installedAtMs = o.optLong("installedAtMs", 0L),
          )
        )
      }
    }
  }.getOrDefault(emptyList())

  private fun parseOptionalSha256(expectedSha256: String?): String? {
    val clean = expectedSha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
    require(clean.matches(Regex("^[0-9a-f]{64}$"))) {
      "Optional SHA-256 must be 64 hexadecimal characters."
    }
    return clean
  }

  private fun uniqueTargetFile(dir: File, safeName: String): File {
    val first = File(dir, safeName)
    if (!first.exists()) return first
    val stem = safeName.removeSuffix(".gguf")
    for (idx in 1 until 1000) {
      val candidate = File(dir, "${stem}_$idx.gguf")
      if (!candidate.exists()) return candidate
    }
    error("Too many existing models named $safeName; remove old copies first.")
  }

  private fun computeSha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    FileInputStream(file).use { input ->
      val buf = ByteArray(BUFFER_BYTES)
      var read: Int
      while (input.read(buf).also { read = it } != -1) {
        digest.update(buf, 0, read)
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }

  private fun sha256Short(text: String): String =
    MessageDigest.getInstance("SHA-256")
      .digest(text.toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }
      .take(16)

  private fun isInsideDir(parent: File, child: File): Boolean {
    val parentCanon = parent.canonicalPath + File.separator
    val childCanon = child.canonicalPath
    return childCanon.startsWith(parentCanon)
  }

  private fun ensureInsideDir(parent: File, child: File) {
    require(isInsideDir(parent, child)) { "Unsafe destination path rejected." }
  }
}
