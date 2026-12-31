package com.example.data.audio

import java.io.File

/**
 * Optional native bridge for on-device `sherpa-onnx` offline TTS (Piper/Kokoro) and ASR
 * (Parakeet/Whisper) via `libreaderex_sherpa.so` + `libsherpa-onnx-c-api.so` + `libonnxruntime.so`
 * compiled by `.github/workflows/sherpa-onnx-android.yml`.
 */
object NativeSherpaBridge {
  @Volatile
  private var loaded: Boolean? = null

  fun isAvailable(): Boolean {
    loaded?.let { return it }
    val ok = runCatching {
      runCatching { System.loadLibrary("onnxruntime") }
      runCatching { System.loadLibrary("sherpa-onnx-c-api") }
      runCatching { System.loadLibrary("sherpa-onnx-jni") }
      System.loadLibrary("readerex_sherpa")
      true
    }.getOrDefault(false)
    loaded = ok
    return ok
  }

  fun runtimeStatusLabel(): String =
    if (isAvailable()) "Embedded sherpa-onnx JNI bridge loaded (arm64-v8a TTS + ASR)"
    else "sherpa-onnx .so not bundled (uses Device TTS / HTTP neural endpoints)"

  /**
   * Resolves a directory containing an unpacked sherpa-onnx model (`tokens.txt` + `.onnx`).
   * Returns `null` if [packPath] is missing or still compressed (e.g., `.tar.bz2`).
   */
  fun resolveModelDirectory(packPath: String): File? {
    val f = File(packPath)
    val candidate = when {
      f.isDirectory -> f
      f.isFile && f.extension.equals("onnx", ignoreCase = true) -> f.parentFile
      else -> null
    } ?: return null
    val hasTokens = File(candidate, "tokens.txt").isFile
    val hasOnnx = candidate.listFiles()?.any { it.isFile && it.extension.equals("onnx", ignoreCase = true) } == true
    return if (hasTokens && hasOnnx) candidate else null
  }

  fun findInstalledTtsModelDir(installedPacks: List<InstalledVoicePack>): File? =
    installedPacks
      .filter { it.kind == VoiceModelKind.LOCAL_TTS }
      .firstNotNullOfOrNull { resolveModelDirectory(it.filePath) }

  fun findInstalledAsrModelDir(installedPacks: List<InstalledVoicePack>): File? =
    installedPacks
      .filter { it.kind == VoiceModelKind.LOCAL_ASR }
      .firstNotNullOfOrNull { resolveModelDirectory(it.filePath) }

  /**
   * Synthesizes [text] offline to [outputWav] using an unpacked Piper/Kokoro sherpa-onnx model directory.
   * Returns `false` cleanly when the native library is unavailable or synthesis fails.
   */
  fun synthesizeToWav(
    modelDir: File,
    text: String,
    outputWav: File,
    speakerId: Int = 0,
    speed: Float = 1.0f,
  ): Boolean {
    if (!isAvailable() || !modelDir.isDirectory || text.isBlank()) return false
    return runCatching {
      nativeSynthesizeToWav(
        modelDir = modelDir.absolutePath,
        text = text,
        outWavPath = outputWav.absolutePath,
        speakerId = speakerId,
        speed = speed.coerceIn(0.5f, 2.0f),
      ) && outputWav.isFile && outputWav.length() > 44L
    }.getOrDefault(false)
  }

  /**
   * Transcribes a 16 kHz PCM WAV file offline using an unpacked Parakeet or Whisper sherpa-onnx directory.
   * Returns `null` cleanly when the native library is unavailable or decoding fails.
   */
  fun transcribeWav(
    modelDir: File,
    wavFile: File,
    languageHint: String = "",
  ): String? {
    if (!isAvailable() || !modelDir.isDirectory || !wavFile.isFile) return null
    return runCatching {
      nativeTranscribeWav(
        modelDir = modelDir.absolutePath,
        wavPath = wavFile.absolutePath,
        languageHint = languageHint.trim(),
      )?.trim()
    }.getOrNull()
  }

  fun release() {
    if (loaded == true) {
      runCatching { nativeRelease() }
    }
  }

  @JvmStatic
  private external fun nativeSynthesizeToWav(
    modelDir: String,
    text: String,
    outWavPath: String,
    speakerId: Int,
    speed: Float,
  ): Boolean

  @JvmStatic
  private external fun nativeTranscribeWav(
    modelDir: String,
    wavPath: String,
    languageHint: String,
  ): String?

  @JvmStatic
  private external fun nativeRelease()
}
