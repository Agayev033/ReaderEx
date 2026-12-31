package com.example.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Optional JNI bridge to embedded `llama.cpp` (`libllama.so` + `libreaderex_llama.so`)
 * compiled by `.github/workflows/llama-cpp-android.yml` and bundled into
 * `app/src/main/jniLibs/arm64-v8a/`.
 *
 * Falls back cleanly with a descriptive status when native binaries are absent;
 * [AiNetworkClient] then routes GGUF generation to user-configured HTTP providers.
 */
object NativeLlamaBridge {
  @Volatile
  private var loaded: Boolean? = null

  fun isAvailable(): Boolean {
    loaded?.let { return it }
    val ok = runCatching {
      runCatching { System.loadLibrary("llama") }
      System.loadLibrary("readerex_llama")
      true
    }.getOrDefault(false)
    loaded = ok
    return ok
  }

  fun runtimeStatusLabel(): String =
    if (isAvailable()) "Embedded llama.cpp JNI runtime active (arm64-v8a GGUF inference)"
    else "llama.cpp .so not bundled (download via llama-cpp-android.yml or use HTTP AI providers)"

  suspend fun generateChat(
    modelFile: File,
    systemPrompt: String,
    userPrompt: String,
    maxTokens: Int = 256,
    contextLength: Int = 2048,
  ): Result<AiCallResult> = withContext(Dispatchers.IO) {
    runCatching {
      if (!isAvailable()) error(runtimeStatusLabel())
      require(modelFile.isFile && modelFile.length() > 0L) {
        "GGUF model file is missing: ${modelFile.name}"
      }
      val text = nativeCompletePrompt(
        modelFile.absolutePath,
        systemPrompt,
        userPrompt,
        maxTokens.coerceIn(32, 1024),
        contextLength.coerceIn(512, 8192),
      )
      requireNotNull(text) { "Native llama.cpp inference failed to load GGUF model." }
      require(text.isNotBlank()) { "Native llama.cpp inference produced no text." }
      val bytesSent = (systemPrompt + userPrompt).toByteArray(Charsets.UTF_8).size.toLong()
      AiCallResult(text = text.trim(), bytesSent = bytesSent, latencyMs = 0L)
    }
  }

  @JvmStatic
  private external fun nativeCompletePrompt(
    modelPath: String,
    systemPrompt: String,
    userPrompt: String,
    maxTokens: Int,
    contextLength: Int,
  ): String?
}
