package com.example.data.audio

import android.content.Context
import com.example.data.ai.LocalModelManager
import com.example.data.reader.OpdsUrlPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.InetAddress
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class VoiceModelKind(val label: String) {
  LOCAL_TTS("Local Neural TTS"),
  LOCAL_ASR("Local ASR (Parakeet / Whisper)"),
}

data class CuratedVoiceModel(
  val id: String,
  val name: String,
  val kind: VoiceModelKind,
  val runtimeHint: String,
  val sizeLabel: String,
  val languages: String,
  val description: String,
  val downloadUrl: String,
)

data class InstalledVoicePack(
  val id: String,
  val name: String,
  val kind: VoiceModelKind,
  val fileName: String,
  val filePath: String,
  val sizeBytes: Long,
  val sha256: String,
  val installedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Curated catalog of real open-source Local Neural TTS (Kokoro, Piper, MeloTTS)
 * and Local ASR (NVIDIA Parakeet TDT/CTC, Whisper.cpp) model packs + app-private installer.
 */
object LocalVoiceCatalog {
  private const val PREFS = "readerex_voice_packs"
  private const val KEY_LIST = "installed_voice_packs_json"
  private const val MAX_PACK_BYTES = 4L * 1024L * 1024L * 1024L

  val CURATED_VOICE_MODELS = listOf(
    CuratedVoiceModel(
      id = "parakeet_tdt_06b_v2",
      name = "NVIDIA Parakeet TDT 0.6B v2 (INT8 ONNX)",
      kind = VoiceModelKind.LOCAL_ASR,
      runtimeHint = "Sherpa-ONNX / Parakeet Server (127.0.0.1:8000)",
      sizeLabel = "~660 MB (encoder + decoder + joiner)",
      languages = "English (SOTA Punctuated ASR)",
      description = "Fastest high-accuracy offline speech-to-text for hands-free book notes & AI dictation.",
      downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8.tar.bz2",
    ),
    CuratedVoiceModel(
      id = "parakeet_tdt_ctc_110m",
      name = "NVIDIA Parakeet TDT-CTC 110M (Mobile INT8)",
      kind = VoiceModelKind.LOCAL_ASR,
      runtimeHint = "Sherpa-ONNX / On-device ARM64",
      sizeLabel = "~130 MB",
      languages = "English (Ultra-low RAM)",
      description = "Compact mobile Parakeet ONNX model ideal for phones with 4–6 GB RAM.",
      downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8.tar.bz2",
    ),
    CuratedVoiceModel(
      id = "whisper_small_q5",
      name = "Whisper Small (Q5_1 Multilingual)",
      kind = VoiceModelKind.LOCAL_ASR,
      runtimeHint = "whisper.cpp / Sherpa-ONNX",
      sizeLabel = "~190 MB",
      languages = "99 languages (AZ, TR, RU, DE, EN, JA, ZH)",
      description = "Multilingual speech recognition for voice notes and read-along pronunciation checks.",
      downloadUrl = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin",
    ),
    CuratedVoiceModel(
      id = "kokoro_82m_multi",
      name = "Kokoro-82M Neural TTS (Multi-Lang ONNX)",
      kind = VoiceModelKind.LOCAL_TTS,
      runtimeHint = "Kokoro-FastAPI (127.0.0.1:8880) / Sherpa-ONNX",
      sizeLabel = "~330 MB",
      languages = "EN, JA, ZH, ES, FR (Studio Voices)",
      description = "Natural expressive neural voices matching cloud quality 100% locally.",
      downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-multi-lang-v1_0.tar.bz2",
    ),
    CuratedVoiceModel(
      id = "piper_en_lessac",
      name = "Piper VITS — English Lessac Medium (.onnx)",
      kind = VoiceModelKind.LOCAL_TTS,
      runtimeHint = "Piper / Sherpa-ONNX / OpenedAI-Speech",
      sizeLabel = "~63 MB",
      languages = "English (US)",
      description = "Fast, tiny offline VITS narrator that runs smoothly even on older devices.",
      downloadUrl = "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/medium/en_US-lessac-medium.onnx",
    ),
    CuratedVoiceModel(
      id = "piper_tr_dfki",
      name = "Piper VITS — Turkish DFKI Medium (.onnx)",
      kind = VoiceModelKind.LOCAL_TTS,
      runtimeHint = "Piper / Sherpa-ONNX",
      sizeLabel = "~63 MB",
      languages = "Turkish / Turkic",
      description = "Clean offline Turkic voice pack for local narration without internet.",
      downloadUrl = "https://huggingface.co/rhasspy/piper-voices/resolve/main/tr/tr_TR/dfki/medium/tr_TR-dfki-medium.onnx",
    ),
  )

  private val client: OkHttpClient by lazy {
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

  fun voiceDir(context: Context): File =
    File(context.filesDir, "voice_packs").apply { if (!exists()) mkdirs() }

  fun loadInstalled(context: Context): List<InstalledVoicePack> {
    val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LIST, null)
      ?: return emptyList()
    return runCatching {
      val arr = JSONArray(raw)
      buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val path = obj.optString("filePath")
          if (path.isNotBlank() && File(path).isFile) {
            add(
              InstalledVoicePack(
                id = obj.optString("id"),
                name = obj.optString("name"),
                kind = runCatching { VoiceModelKind.valueOf(obj.optString("kind")) }.getOrDefault(VoiceModelKind.LOCAL_TTS),
                fileName = obj.optString("fileName"),
                filePath = path,
                sizeBytes = obj.optLong("sizeBytes"),
                sha256 = obj.optString("sha256"),
                installedAtMs = obj.optLong("installedAtMs"),
              )
            )
          }
        }
      }
    }.getOrDefault(emptyList())
  }

  private fun saveInstalled(context: Context, list: List<InstalledVoicePack>) {
    val arr = JSONArray()
    list.forEach { p ->
      arr.put(JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("kind", p.kind.name)
        put("fileName", p.fileName)
        put("filePath", p.filePath)
        put("sizeBytes", p.sizeBytes)
        put("sha256", p.sha256)
        put("installedAtMs", p.installedAtMs)
      })
    }
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putString(KEY_LIST, arr.toString())
      .apply()
  }

  suspend fun downloadVoicePack(
    context: Context,
    model: CuratedVoiceModel,
    onProgress: (Long, Long) -> Unit = { _, _ -> },
  ): Result<InstalledVoicePack> = withContext(Dispatchers.IO) {
    runCatching {
      val uri = OpdsUrlPolicy.validatePublicHttpsUrl(model.downloadUrl).getOrThrow()
      val dir = voiceDir(context)
      val rawName = uri.path?.substringAfterLast('/')?.ifBlank { "${model.id}.bin" } ?: "${model.id}.bin"
      val safeName = rawName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(100)
      val targetFile = File(dir, safeName)
      require(targetFile.canonicalPath.startsWith(dir.canonicalPath + File.separator)) {
        "Invalid voice pack destination path."
      }
      val partFile = File(dir, ".$safeName.part")
      val req = Request.Builder().url(model.downloadUrl).header("User-Agent", "ReaderEX-Voice/1.0").get().build()
      val shaDigest = MessageDigest.getInstance("SHA-256")
      var totalWritten = 0L

      try {
        client.newCall(req).execute().use { resp ->
          require(resp.isSuccessful) { "Voice pack download returned HTTP ${resp.code}." }
          val body = resp.body ?: error("Empty download body.")
          val totalLen = body.contentLength()
          require(totalLen <= MAX_PACK_BYTES) { "Voice pack exceeds 4 GB limit." }
          val free = LocalModelManager.availableStorageBytes(context)
          if (totalLen > 0 && free > 0 && totalLen > free - 64L * 1024L * 1024L) {
            error("Not enough device storage for ${model.name}.")
          }
          body.byteStream().use { inp ->
            FileOutputStream(partFile, false).use { out ->
              val buf = ByteArray(64 * 1024)
              while (true) {
                val n = inp.read(buf)
                if (n == -1) break
                totalWritten += n
                require(totalWritten <= MAX_PACK_BYTES) { "Voice pack exceeds 4 GB limit." }
                out.write(buf, 0, n)
                shaDigest.update(buf, 0, n)
                onProgress(totalWritten, totalLen)
              }
            }
          }
        }
        if (targetFile.exists()) targetFile.delete()
        check(partFile.renameTo(targetFile)) { "Failed to finalize downloaded voice pack." }
        val pack = InstalledVoicePack(
          id = UUID.randomUUID().toString(),
          name = model.name,
          kind = model.kind,
          fileName = targetFile.name,
          filePath = targetFile.absolutePath,
          sizeBytes = targetFile.length(),
          sha256 = shaDigest.digest().joinToString("") { "%02x".format(it) },
        )
        saveInstalled(context, listOf(pack) + loadInstalled(context).filterNot { it.filePath == pack.filePath })
        pack
      } catch (t: Throwable) {
        partFile.delete()
        throw t
      }
    }
  }

  fun deleteVoicePack(context: Context, packId: String) {
    val current = loadInstalled(context)
    current.firstOrNull { it.id == packId }?.let { File(it.filePath).delete() }
    saveInstalled(context, current.filterNot { it.id == packId })
  }
}
