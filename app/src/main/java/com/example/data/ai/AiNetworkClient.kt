package com.example.data.ai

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
class AiNetworkClient {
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
      if (!resp.isSuccessful) error("HTTP ${resp.code}: ${body.take(180)}")
      val json = JSONObject(body)
      val text = json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
      return AiCallResult(text.trim(), payload.length.toLong(), System.currentTimeMillis() - startMs)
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
      if (!resp.isSuccessful) error("HTTP ${resp.code}: ${body.take(180)}")
      val content = JSONObject(body).getJSONArray("content").getJSONObject(0).getString("text")
      return AiCallResult(content.trim(), payload.length.toLong(), System.currentTimeMillis() - startMs)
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
    val m = model.ifBlank { "gemini-2.5-flash" }
    val url = "$base/models/$m:generateContent"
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
      if (!resp.isSuccessful) error("HTTP ${resp.code}: ${body.take(180)}")
      val text = JSONObject(body)
        .getJSONArray("candidates")
        .getJSONObject(0)
        .getJSONObject("content")
        .getJSONArray("parts")
        .getJSONObject(0)
        .getString("text")
      return AiCallResult(text.trim(), payload.length.toLong(), System.currentTimeMillis() - startMs)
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
      JSONObject(body).getString("id")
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
      val text = if (json.has("parts")) {
        val arr = json.getJSONArray("parts")
        (0 until arr.length()).mapNotNull { i ->
          arr.getJSONObject(i).takeIf { it.optString("type") == "text" }?.optString("text")
        }.joinToString("\n").ifBlank { body }
      } else body
      return AiCallResult(text.trim(), payload.length.toLong(), System.currentTimeMillis() - startMs)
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
      val translated = JSONObject(body).getJSONArray("translations").getJSONObject(0).getString("text")
      return AiCallResult(translated, payload.length.toLong(), System.currentTimeMillis() - startMs)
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
      .url("$base?key=$key")
      .post(payload.toRequestBody(jsonMedia))
      .build()
    client.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) error("Google Translate HTTP ${resp.code}: ${body.take(160)}")
      val translated = JSONObject(body)
        .getJSONObject("data").getJSONArray("translations").getJSONObject(0).getString("translatedText")
      return AiCallResult(translated, payload.length.toLong(), System.currentTimeMillis() - startMs)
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
    val payload = JSONArray().put(JSONObject().put("Text", text)).toString()
    val req = Request.Builder()
      .url("$base/translate?api-version=3.0&from=$sourceLang&to=$targetLang")
      .header("Ocp-Apim-Subscription-Key", key)
      .post(payload.toRequestBody(jsonMedia))
      .build()
    client.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) error("Azure HTTP ${resp.code}: ${body.take(160)}")
      val translated = JSONArray(body).getJSONObject(0).getJSONArray("translations").getJSONObject(0).getString("text")
      return AiCallResult(translated, payload.length.toLong(), System.currentTimeMillis() - startMs)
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
      val translated = JSONObject(body).getJSONArray("translations").getJSONObject(0).getString("text")
      return AiCallResult(translated, payload.length.toLong(), System.currentTimeMillis() - startMs)
    }
  }
}
