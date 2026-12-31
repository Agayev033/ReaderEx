package com.example.data.audio

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.example.data.reader.OpdsUrlPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * HTTP clients for local neural speech endpoints (Kokoro-FastAPI / Piper / Parakeet / Whisper)
 * and explicit cloud TTS providers (OpenAI / Azure Neural), plus 16 kHz PCM WAV microphone capture.
 *
 * Security: loopback HTTP is permitted only for 127.0.0.1 / localhost / ::1; all other endpoints
 * must be public HTTPS with DNS resolution checked against private/loopback addresses.
 */
object LocalSpeechAndTtsClients {
  const val AZURE_TTS_CREDENTIAL_ID = "azure_tts"

  private const val PREFS = "readerex_speech_endpoint_config"
  private const val KEY_CONFIG = "speech_config_json"
  private const val MAX_AUDIO_BYTES = 40L * 1024L * 1024L
  private const val SAMPLE_RATE_HZ = 16_000

  private val jsonMedia = "application/json; charset=utf-8".toMediaType()
  private val wavMedia = "audio/wav".toMediaType()

  private val directClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(90, TimeUnit.SECONDS)
    .writeTimeout(90, TimeUnit.SECONDS)
    .build()

  private val verifiedClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(90, TimeUnit.SECONDS)
    .writeTimeout(90, TimeUnit.SECONDS)
    .dns(object : Dns {
      override fun lookup(hostname: String): List<InetAddress> {
        val resolved = InetAddress.getAllByName(hostname).toList()
        OpdsUrlPolicy.verifyAddressesPublic(hostname, resolved)
        return resolved
      }
    })
    .build()

  fun loadConfig(context: Context): SpeechEndpointConfig {
    val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CONFIG, null)
      ?: return SpeechEndpointConfig()
    return runCatching {
      val obj = JSONObject(raw)
      SpeechEndpointConfig(
        ttsEngine = runCatching {
          TtsEngineMode.valueOf(obj.optString("ttsEngine"))
        }.getOrDefault(TtsEngineMode.DEVICE_OFFLINE),
        localTtsUrl = obj.optString("localTtsUrl", SpeechEndpointConfig().localTtsUrl),
        localTtsVoice = obj.optString("localTtsVoice", SpeechEndpointConfig().localTtsVoice),
        openaiTtsVoice = obj.optString("openaiTtsVoice", SpeechEndpointConfig().openaiTtsVoice),
        azureRegion = obj.optString("azureRegion", SpeechEndpointConfig().azureRegion),
        azureVoice = obj.optString("azureVoice", SpeechEndpointConfig().azureVoice),
        localAsrUrl = obj.optString("localAsrUrl", SpeechEndpointConfig().localAsrUrl),
        localAsrModel = obj.optString("localAsrModel", SpeechEndpointConfig().localAsrModel),
      )
    }.getOrDefault(SpeechEndpointConfig())
  }

  fun saveConfig(context: Context, cfg: SpeechEndpointConfig) {
    val obj = JSONObject().apply {
      put("ttsEngine", cfg.ttsEngine.name)
      put("localTtsUrl", cfg.localTtsUrl)
      put("localTtsVoice", cfg.localTtsVoice)
      put("openaiTtsVoice", cfg.openaiTtsVoice)
      put("azureRegion", cfg.azureRegion)
      put("azureVoice", cfg.azureVoice)
      put("localAsrUrl", cfg.localAsrUrl)
      put("localAsrModel", cfg.localAsrModel)
    }
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putString(KEY_CONFIG, obj.toString())
      .apply()
  }

  /**
   * Validates a user-configured speech endpoint (loopback HTTP or public HTTPS) and
   * returns a normalized base URL without a trailing slash.
   */
  fun validateEndpointUrl(rawUrl: String): String {
    val uri = OpdsUrlPolicy.validateOpdsUrl(rawUrl, allowLoopbackHttp = true).getOrThrow()
    return uri.toString().trimEnd('/')
  }

  /** True only for explicit loopback hosts, which are exempted from public-HTTPS policy. */
  fun isLoopbackUrl(rawUrl: String): Boolean {
    val host = runCatching { OpdsUrlPolicy.validateOpdsUrl(rawUrl, allowLoopbackHttp = true).getOrThrow().host }
      .getOrNull()
      ?.lowercase()
      .orEmpty()
    return host == "127.0.0.1" || host == "localhost" || host == "::1"
  }

  private fun resolveEndpoint(rawUrl: String): Pair<String, OkHttpClient> {
    val uri = OpdsUrlPolicy.validateOpdsUrl(rawUrl, allowLoopbackHttp = true).getOrThrow()
    val host = uri.host.lowercase()
    val loopback = host == "127.0.0.1" || host == "localhost" || host == "::1"
    return uri.toString() to if (loopback) directClient else verifiedClient
  }

  suspend fun synthesizeSpeechToFile(
    mode: TtsEngineMode,
    cfg: SpeechEndpointConfig,
    apiKey: String?,
    text: String,
    outFile: File,
  ): Result<Long> = withContext(Dispatchers.IO) {
    runCatching {
      require(text.isNotBlank()) { "Nothing to synthesize." }
      val request = when (mode) {
        TtsEngineMode.DEVICE_OFFLINE -> error("Device offline narration does not use an HTTP endpoint.")
        TtsEngineMode.LOCAL_NEURAL_HTTP -> {
          val (url, client) = resolveEndpoint(cfg.localTtsUrl)
          val body = JSONObject().apply {
            put("input", text)
            put("model", cfg.localTtsVoice.ifBlank { "kokoro" })
            put("voice", cfg.localTtsVoice.ifBlank { "af_heart" })
            put("response_format", "mp3")
          }.toString().toRequestBody(jsonMedia)
          Request.Builder().url(url).post(body).header("Accept", "audio/mpeg").build() to client
        }
        TtsEngineMode.OPENAI_CLOUD -> {
          require(!apiKey.isNullOrBlank()) { "OpenAI API key is required in Settings." }
          val body = JSONObject().apply {
            put("model", "tts-1")
            put("voice", cfg.openaiTtsVoice.ifBlank { "nova" })
            put("input", text)
            put("response_format", "mp3")
          }.toString().toRequestBody(jsonMedia)
          Request.Builder()
            .url("https://api.openai.com/v1/audio/speech")
            .header("Authorization", "Bearer $apiKey")
            .post(body)
            .build() to verifiedClient
        }
        TtsEngineMode.AZURE_NEURAL -> {
          require(!apiKey.isNullOrBlank()) { "Azure Speech key is required in Settings." }
          val region = cfg.azureRegion.trim().lowercase()
          require(region.matches(Regex("[a-z0-9-]+"))) { "Invalid Azure region." }
          val voice = cfg.azureVoice.trim().ifBlank { "en-US-JennyNeural" }
          require(voice.matches(Regex("[a-zA-Z0-9_-]+"))) { "Invalid Azure neural voice name." }
          val escaped = text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
          val ssml = "<speak version='1.0' xml:lang='en-US' xmlns='http://www.w3.org/2001/10/Synthesis'>" +
            "<voice name='$voice'>$escaped</voice></speak>"
          val url = "https://$region.tts.speech.microsoft.com/cognitiveservices/v1"
          Request.Builder()
            .url(url)
            .header("Ocp-Apim-Subscription-Key", apiKey)
            .header("Content-Type", "application/ssml+xml")
            .header("X-Microsoft-OutputFormat", "audio-24khz-48kbitrate-mono-mp3")
            .post(ssml.toRequestBody("application/ssml+xml".toMediaType()))
            .build() to verifiedClient
        }
      }
      val (req, client) = request
      client.newCall(req).execute().use { resp ->
        require(resp.isSuccessful) { "Speech synthesis failed (HTTP ${resp.code})." }
        val body = resp.body ?: error("Empty speech synthesis response.")
        val totalLen = body.contentLength()
        require(totalLen <= MAX_AUDIO_BYTES) { "Synthesized audio exceeds 40 MB limit." }
        var written = 0L
        FileOutputStream(outFile, false).use { out ->
          body.byteStream().use { inp ->
            val buf = ByteArray(32 * 1024)
            while (true) {
              val n = inp.read(buf)
              if (n == -1) break
              written += n
              require(written <= MAX_AUDIO_BYTES) { "Synthesized audio exceeds 40 MB limit." }
              out.write(buf, 0, n)
            }
          }
        }
        require(written > 0L) { "Speech synthesis returned empty audio." }
        written
      }
    }
  }

  /** Records mono 16 kHz signed 16-bit PCM into a valid WAV file until [shouldStop] is true. */
  suspend fun recordWavClip(
    outFile: File,
    shouldStop: () -> Boolean,
    maxDurationMs: Long = 15_000L,
  ): Result<Long> = withContext(Dispatchers.IO) {
    runCatching {
      val minBuffer = AudioRecord.getMinBufferSize(
        SAMPLE_RATE_HZ,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      )
      require(minBuffer > 0) { "Audio input is not available on this device." }
      val bufferSize = maxOf(minBuffer, SAMPLE_RATE_HZ / 5 * 2)
      val recorder = AudioRecord(
        MediaRecorder.AudioSource.MIC,
        SAMPLE_RATE_HZ,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
        bufferSize,
      )
      val startedAt = System.currentTimeMillis()
      val buf = ByteArray(bufferSize)
      var pcmBytes = 0L
      try {
        require(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone could not be initialized." }
        recorder.startRecording()
        DataOutputStream(FileOutputStream(outFile, false)).use { out ->
          writeWavHeader(out, 0L)
          while (!shouldStop() && System.currentTimeMillis() - startedAt < maxDurationMs) {
            val read = recorder.read(buf, 0, buf.size)
            if (read > 0) {
              out.write(buf, 0, read)
              pcmBytes += read
            } else if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_BAD_VALUE) {
              error("Microphone read failed.")
            } else {
              Thread.sleep(10L)
            }
          }
          val fileLen = 44L + pcmBytes
          out.flush()
        }
        if (pcmBytes > 0L) patchWavHeader(outFile, pcmBytes)
        else outFile.delete()
        require(pcmBytes <= MAX_AUDIO_BYTES - 44L) { "Recording exceeded 40 MB limit." }
        pcmBytes
      } finally {
        runCatching { recorder.stop() }
        recorder.release()
      }
    }
  }

  private fun writeWavHeader(out: DataOutputStream, pcmBytes: Long) {
    val dataSize = (pcmBytes.coerceAtMost(Int.MAX_VALUE.toLong())).toInt()
    out.writeBytes("RIFF")
    out.writeIntLE(36 + dataSize)
    out.writeBytes("WAVE")
    out.writeBytes("fmt ")
    out.writeIntLE(16)
    out.writeShortLE(1) // PCM
    out.writeShortLE(1) // mono
    out.writeIntLE(SAMPLE_RATE_HZ)
    out.writeIntLE(SAMPLE_RATE_HZ * 2) // byte rate
    out.writeShortLE(2) // block align
    out.writeShortLE(16) // bits per sample
    out.writeBytes("data")
    out.writeIntLE(dataSize)
  }

  private fun patchWavHeader(file: File, pcmBytes: Long) {
    val dataSize = pcmBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val riffSize = 36 + dataSize
    java.io.RandomAccessFile(file, "rw").use { raf ->
      raf.seek(4L)
      raf.write(riffSize and 0xFF)
      raf.write((riffSize shr 8) and 0xFF)
      raf.write((riffSize shr 16) and 0xFF)
      raf.write((riffSize shr 24) and 0xFF)
      raf.seek(40L)
      raf.write(dataSize and 0xFF)
      raf.write((dataSize shr 8) and 0xFF)
      raf.write((dataSize shr 16) and 0xFF)
      raf.write((dataSize shr 24) and 0xFF)
    }
  }

  private fun DataOutputStream.writeIntLE(value: Int) {
    writeByte(value and 0xFF)
    writeByte((value shr 8) and 0xFF)
    writeByte((value shr 16) and 0xFF)
    writeByte((value shr 24) and 0xFF)
  }

  private fun DataOutputStream.writeShortLE(value: Int) {
    writeByte(value and 0xFF)
    writeByte((value shr 8) and 0xFF)
  }

  /** Transcribes a WAV clip via a local Parakeet/Whisper HTTP server or OpenAI-compatible ASR API. */
  suspend fun transcribeAudioFile(
    rawUrl: String,
    model: String,
    wavFile: File,
    apiKey: String?,
  ): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      require(wavFile.isFile && wavFile.length() > 44L) { "Empty audio recording." }
      val (url, client) = resolveEndpoint(rawUrl)
      require(isLoopbackUrl(url) || !apiKey.isNullOrBlank()) {
        "Cloud ASR API key is required in Settings."
      }
      val body = MultipartBody.Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart("file", wavFile.name, wavFile.asRequestBody(wavMedia))
        .addFormDataPart("model", model.trim().ifBlank { "whisper-1" })
        .build()
      val req = Request.Builder().url(url).post(body).apply {
        if (!apiKey.isNullOrBlank()) header("Authorization", "Bearer $apiKey")
      }.build()
      client.newCall(req).execute().use { resp ->
        val raw = resp.body?.string().orEmpty()
        require(resp.isSuccessful) { "ASR transcription failed (HTTP ${resp.code}): ${raw.take(160)}" }
        val obj = runCatching { JSONObject(raw) }.getOrNull()
        val text = obj?.optString("text").orEmpty()
          .ifBlank { obj?.optString("transcript").orEmpty() }
          .ifBlank {
            obj?.optJSONArray("results")?.optJSONObject(0)?.optString("text").orEmpty()
          }
        require(text.isNotBlank()) { "ASR returned no transcript." }
        text.trim()
      }
    }
  }
}
