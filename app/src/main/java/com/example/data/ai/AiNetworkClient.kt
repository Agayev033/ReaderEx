package com.example.data.ai

import android.content.Context
import com.example.data.db.AiProviderEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class AiCallResult(
  val text: String,
  val bytesSent: Long,
  val latencyMs: Long,
)

/**
 * Multi-provider HTTP client for AI chat, OpenCode (dual-mode Cloud Inference + Local `opencode serve`),
 * and translation services. Zero hidden requests; credentials read from Keystore on demand only.
 */
class AiNetworkClient(
  private val appContext: Context? = null,
) {
  private val jsonMedia = "application/json; charset=utf-8".toMediaType()
  private val client = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .build()

  suspend fun generateChat(
    provider: AiProviderEntity,
    secretKey: String?,
    systemPrompt: String,
    userPrompt: String,
  ): Result<AiCallResult> = withContext(Dispatchers.IO) {
    val start = System.currentTimeMillis()
    runCatching {
      val base = provider.endpointUrl.trimEnd('/')
      when (provider.adapterType) {
        "NATIVE_LLAMA" -> callNativeLlama(provider.endpointUrl, systemPrompt, userPrompt, start)
        "CLAUDE" -> callAnthropic(base, provider.modelName, secretKey, systemPrompt, userPrompt, start)
        "GEMINI" -> callGemini(base, provider.modelName, secretKey, systemPrompt, userPrompt, start)
        "OPENCODE_LOCAL" -> callOpenCodeLocalServe(base, secretKey, systemPrompt, userPrompt, start)
        "OLLAMA" -> callOllamaOrOpenAi(base, provider.modelName, secretKey, systemPrompt, userPrompt, start, requireKey = false)
        "OPENCODE_CLOUD", "OPENAI_COMPAT" -> callOllamaOrOpenAi(base, provider.modelName, secretKey, systemPrompt, userPrompt, start, requireKey = !provider.isLocal)
        else -> error("Unsupported AI adapter: ${provider.adapterType}")
      }
    }
  }

  suspend fun translateText(
    provider: AiProviderEntity,
    secretKey: String?,
    text: String,
    sourceLang: String,
    targetLang: String,
    glossaryHint: String = "",
  ): Result<AiCallResult> = withContext(Dispatchers.IO) {
    val start = System.currentTimeMillis()
    runCatching {
      val base = provider.endpointUrl.trimEnd('/')
      when (provider.adapterType) {
        "DEEPL" -> callDeepL(base, secretKey, text, sourceLang, targetLang, start)
        "GOOGLE_TRANSLATE" -> callGoogleTranslate(base, secretKey, text, sourceLang, targetLang, start)
        "AZURE_TRANSLATE" -> callAzureTranslate(base, secretKey, text, sourceLang, targetLang, start)
        "YANDEX" -> callYandexTranslate(base, secretKey, text, sourceLang, targetLang, start)
        else -> {
          // Allow using any configured AI chat provider for translation too.
          val glossaryClause = glossaryHint.trim().take(1200).takeIf { it.isNotEmpty() }?.let {
            "\nFollow this terminology glossary strictly for consistency:\n$it"
          }.orEmpty()
          val sys = "You are a precise literary translator. Return only the translated text from $sourceLang to $targetLang.$glossaryClause"
          generateChat(provider, secretKey, sys, text).getOrThrow()
        }
      }
    }
  }

  suspend fun testConnection(provider: AiProviderEntity, secretKey: String?): Result<String> =
    withContext(Dispatchers.IO) {
      val start = System.currentTimeMillis()
      runCatching {
        if (provider.kind == "TRANSLATION") {
          val res = translateText(provider, secretKey, "Hello", "en", "tr").getOrThrow()
          "OK (${res.latencyMs} ms): ${res.text.take(40)}"
        } else {
          val res = generateChat(provider, secretKey, "Reply concisely.", "Say OK").getOrThrow()
          "OK (${System.currentTimeMillis() - start} ms): ${res.text.take(40)}"
        }
      }
    }

  private suspend fun callNativeLlama(
    modelPath: String,
    systemPrompt: String,
    userPrompt: String,
    startMs: Long,
  ): AiCallResult {
    if (!NativeLlamaBridge.isAvailable()) {
      error(NativeLlamaBridge.runtimeStatusLabel())
    }
    val resolvedPath = if (modelPath.startsWith("active://") && appContext != null) {
      val activeId = LocalModelManager.loadActiveModelId(appContext)
      val installed = LocalModelManager.loadInstalled(appContext)
      val match = installed.firstOrNull { it.id == activeId } ?: installed.firstOrNull()
      match?.filePath ?: error("No installed GGUF model selected.")
    } else modelPath
    val res = NativeLlamaBridge.generateChat(
      modelFile = File(resolvedPath),
      systemPrompt = systemPrompt,
      userPrompt = userPrompt,
    ).getOrThrow()
    return res.copy(latencyMs = System.currentTimeMillis() - startMs)
  }

  private fun utf8Length(text: String): Long = text.toByteArray(Charsets.UTF_8).size.toLong()

  private fun extractApiError(rawBody: String): String? = runCatching {
    val obj = JSONObject(rawBody)
    obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
      ?: obj.optString("message").takeIf { it.isNotBlank() }
  }.getOrNull()

  private fun callOllamaOrOpenAi(
    base: String,
    model: String,
    key: String?,
    systemPrompt: String,
    userPrompt: String,
    startMs: Long,
    requireKey: Boolean,
  ): AiCallResult {
    if (requireKey && key.isNullOrBlank()) error("API key is required. Configure it in Settings.")
    val url = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    val bodyObj = JSONObject().apply {
      put("model", model.ifBlank { "default" })
      put("messages", JSONArray().apply {
        put(JSONObject().put("role", "system").put("content", systemPrompt))
        put(JSONObject().put("role", "user").put("content", userPrompt))
      })
      put("temperature", 0.3)
    }
    val payload = bodyObj.toString()
    val reqBuilder = Request.Builder().url(url).post(payload.toRequestBody(jsonMedia))
    if (!key.isNullOrBlank()) reqBuilder.header("Authorization", "Bearer $key")

    client.newCall(reqBuilder.build()).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) error("HTTP ${resp.code}: ${extractApiError(body) ?: body.take(180)}")
      val json = JSONObject(body)
      val choice = json.optJSONArray("choices")?.optJSONObject(0)
        ?: error(extractApiError(body) ?: "Provider returned no completion choices.")
      val text = choice.optJSONObject("message")?.optString("content").orEmpty()
      if (text.isBlank()) error("Provider returned an empty response.")
      return AiCallResult(text.trim(), utf8Length(payload), System.currentTimeMillis() - startMs)
    }
  }

  private fun callAnthropic(
    base: String,
    model: String,
    key: String?,
    systemPrompt: String,
    userPrompt: String,
    startMs: Long,
  ): AiCallResult {
    if (key.isNullOrBlank()) error("Anthropic API key is required.")
    val url = if (base.endsWith("/messages")) base else "$base/messages"
    val payload = JSONObject().apply {
      put("model", model.ifBlank { "claude-sonnet-4-20250514" })
      put("max_tokens", 1024)
      put("system", systemPrompt)
      put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", userPrompt)))
    }.toString()
    val req = Request.Builder()
      .url(url)
      .header("x-api-key", key)
      .header("anthropic-version", "2023-06-01")
      .post(payload.toRequestBody(jsonMedia))
      .build()
    client.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) error("HTTP ${resp.code}: ${extractApiError(body) ?: body.take(180)}")
      val json = JSONObject(body)
      val contentArr = json.optJSONArray("content")
      val text = if (contentArr != null) {
        (0 until contentArr.length())
          .mapNotNull { contentArr.optJSONObject(it)?.optString("text")?.takeIf { t -> t.isNotBlank() } }
          .joinToString("\n")
      } else ""
      if (text.isBlank()) error(extractApiError(body) ?: "Claude returned an empty response.")
      return AiCallResult(text.trim(), utf8Length(payload), System.currentTimeMillis() - startMs)
    }
  }

  private fun callGemini(
    base: String,
    model: String,
    key: String?,
    systemPrompt: String,
    userPrompt: String,
    startMs: Long,
  ): AiCallResult {
    if (key.isNullOrBlank()) error("Gemini API key is required.")
    val m = model.trim().ifBlank { "gemini-2.5-flash" }
    require(!m.contains('/') && !m.contains('?') && !m.contains('#')) { "Invalid Gemini model identifier." }
    val encodedModel = java.net.URLEncoder.encode(m, "UTF-8").replace("+", "%20")
    val url = "$base/models/$encodedModel:generateContent"
    val payload = JSONObject().apply {
      put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
      put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))))
    }.toString()
    val req = Request.Builder()
      .url(url)
      .header("x-goog-api-key", key)
      .post(payload.toRequestBody(jsonMedia))
      .build()
    client.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) error("HTTP ${resp.code}: ${extractApiError(body) ?: body.take(180)}")
      val json = JSONObject(body)
      val blockReason = json.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
      val candidate = json.optJSONArray("candidates")?.optJSONObject(0)
        ?: error(if (blockReason.isNotBlank()) "Gemini blocked prompt ($blockReason)." else "Gemini returned no candidates.")
      val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
      val text = if (parts != null) {
        (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.optString("text") }.joinToString("")
      } else ""
      if (text.isBlank()) {
        val finishReason = candidate.optString("finishReason")
        error(if (finishReason.isNotBlank()) "Gemini produced no text ($finishReason)." else "Gemini returned an empty response.")
      }
      return AiCallResult(text.trim(), utf8Length(payload), System.currentTimeMillis() - startMs)
    }
  }

  /**
   * OpenCode local headless server (`opencode serve`) using HTTP Basic Auth (`opencode:<OPENCODE_SERVER_PASSWORD>`).
   * Strictly calls session message endpoints — NEVER `/session/{id}/shell`.
   */
  private fun callOpenCodeLocalServe(
    base: String,
    password: String?,
    systemPrompt: String,
    userPrompt: String,
    startMs: Long,
  ): AiCallResult {
    val authHeader = if (!password.isNullOrBlank()) Credentials.basic("opencode", password) else null
    val sessionReq = Request.Builder()
      .url("$base/session")
      .apply { if (authHeader != null) header("Authorization", authHeader) }
      .post("{}".toRequestBody(jsonMedia))
      .build()
    val sessionId = client.newCall(sessionReq).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) error("OpenCode session HTTP ${resp.code}: ${body.take(160)}")
      val id = JSONObject(body).optString("id")
      require(id.matches(Regex("^[A-Za-z0-9._-]{1,128}$"))) { "Invalid OpenCode session ID." }
      id
    }
    val payload = JSONObject().apply {
      put("parts", JSONArray().put(JSONObject().put("type", "text").put("text", "$systemPrompt\n\n$userPrompt")))
    }.toString()
    val msgReq = Request.Builder()
      .url("$base/session/$sessionId/message")
      .apply { if (authHeader != null) header("Authorization", authHeader) }
      .post(payload.toRequestBody(jsonMedia))
      .build()
    client.newCall(msgReq).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) error("OpenCode message HTTP ${resp.code}: ${body.take(160)}")
      val json = JSONObject(body)
      val arr = json.optJSONArray("parts")
      val text = if (arr != null) {
        (0 until arr.length()).mapNotNull { i ->
          arr.optJSONObject(i)?.takeIf { it.optString("type") == "text" }?.optString("text")
        }.joinToString("\n").ifBlank { body }
      } else body
      return AiCallResult(text.trim(), utf8Length(payload), System.currentTimeMillis() - startMs)
    }
  }

  private fun callDeepL(
    base: String,
    key: String?,
    text: String,
    sourceLang: String,
    targetLang: String,
    startMs: Long,
  ): AiCallResult {
    if (key.isNullOrBlank()) error("DeepL API key is required.")
    val payload = JSONObject().apply {
      put("text", JSONArray().put(text))
      put("source_lang", sourceLang.uppercase())
      put("target_lang", targetLang.uppercase())
    }.toString()
    val req = Request.Builder()
      .url("$base/v2/translate")
      .header("Authorization", "DeepL-Auth-Key $key")
      .post(payload.toRequestBody(jsonMedia))
      .build()
    client.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) error("DeepL HTTP ${resp.code}: ${body.take(160)}")
      val translated = JSONObject(body).optJSONArray("translations")?.optJSONObject(0)?.optString("text")
        ?: error("DeepL returned no translation.")
      return AiCallResult(translated, utf8Length(payload), System.currentTimeMillis() - startMs)
    }
  }

  private fun callGoogleTranslate(
    base: String,
    key: String?,
    text: String,
    sourceLang: String,
    targetLang: String,
    startMs: Long,
  ): AiCallResult {
    if (key.isNullOrBlank()) error("Google Translate API key is required.")
    val payload = JSONObject().apply {
      put("q", text)
      put("source", sourceLang)
      put("target", targetLang)
      put("format", "text")
    }.toString()
    val req = Request.Builder()
      .url(base)
      .header("x-goog-api-key", key)
      .post(payload.toRequestBody(jsonMedia))
      .build()
    client.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) error("Google Translate HTTP ${resp.code}: ${extractApiError(body) ?: body.take(160)}")
      val translated = JSONObject(body)
        .optJSONObject("data")?.optJSONArray("translations")?.optJSONObject(0)?.optString("translatedText")
        ?: error("Google Translate returned no translation.")
      return AiCallResult(translated, utf8Length(payload), System.currentTimeMillis() - startMs)
    }
  }

  private fun callAzureTranslate(
    base: String,
    key: String?,
    text: String,
    sourceLang: String,
    targetLang: String,
    startMs: Long,
  ): AiCallResult {
    if (key.isNullOrBlank()) error("Azure Translator API key is required.")
    val encFrom = java.net.URLEncoder.encode(sourceLang.trim(), "UTF-8")
    val encTo = java.net.URLEncoder.encode(targetLang.trim(), "UTF-8")
    val payload = JSONArray().put(JSONObject().put("Text", text)).toString()
    val req = Request.Builder()
      .url("$base/translate?api-version=3.0&from=$encFrom&to=$encTo")
      .header("Ocp-Apim-Subscription-Key", key)
      .post(payload.toRequestBody(jsonMedia))
      .build()
    client.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) error("Azure HTTP ${resp.code}: ${body.take(160)}")
      val translated = JSONArray(body).optJSONObject(0)?.optJSONArray("translations")?.optJSONObject(0)?.optString("text")
        ?: error("Azure Translator returned no translation.")
      return AiCallResult(translated, utf8Length(payload), System.currentTimeMillis() - startMs)
    }
  }

  private fun callYandexTranslate(
    base: String,
    key: String?,
    text: String,
    sourceLang: String,
    targetLang: String,
    startMs: Long,
  ): AiCallResult {
    if (key.isNullOrBlank()) error("Yandex Translate API key is required.")
    val payload = JSONObject().apply {
      put("sourceLanguageCode", sourceLang)
      put("targetLanguageCode", targetLang)
      put("texts", JSONArray().put(text))
    }.toString()
    val req = Request.Builder()
      .url("$base/translate/v2/translate")
      .header("Authorization", "Api-Key $key")
      .post(payload.toRequestBody(jsonMedia))
      .build()
    client.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) error("Yandex HTTP ${resp.code}: ${body.take(160)}")
      val translated = JSONObject(body).optJSONArray("translations")?.optJSONObject(0)?.optString("text")
        ?: error("Yandex Translate returned no translation.")
      return AiCallResult(translated, utf8Length(payload), System.currentTimeMillis() - startMs)
    }
  }
}
