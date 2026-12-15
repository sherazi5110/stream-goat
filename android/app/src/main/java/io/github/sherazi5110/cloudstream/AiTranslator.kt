package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.app
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Subtitle translation with an AI model on the viewer's own API key: Claude (Anthropic), any OpenAI-compatible service
 * (OpenAI, OpenRouter, Groq, DeepSeek, a local LM Studio or Ollama…) or Google Gemini. It reads a whole batch of
 * lines at once, so names, tone and context carry across lines, which machine translation translates one by one.
 *
 * The key, model and service stay on this device: they're kept in their own settings file, which backups and cloud
 * sync leave out, and they're sent only to the service picked.
 */
object AiTranslator {
    enum class Provider(val label: String) { OFF("Off"), CLAUDE("Claude (Anthropic)"), OPENAI("OpenAI-compatible"), GEMINI("Google Gemini") }

    private val prefs get() = App.context.getSharedPreferences("ai_translate", 0)

    var provider: Provider
        get() = runCatching { Provider.valueOf(prefs.getString("provider", "OFF")!!) }.getOrDefault(Provider.OFF)
        set(v) = prefs.edit().putString("provider", v.name).apply()
    var apiKey: String
        get() = prefs.getString("key", "").orEmpty()
        set(v) = prefs.edit().putString("key", v.trim()).apply()
    var model: String
        get() = prefs.getString("model", "").orEmpty()
        set(v) = prefs.edit().putString("model", v.trim()).apply()
    /** OpenAI-compatible services: their address up to /v1. */
    var baseUrl: String
        get() = prefs.getString("base", "").orEmpty()
        set(v) = prefs.edit().putString("base", v.trim().trimEnd('/')).apply()

    fun defaultModel(p: Provider) = when (p) { Provider.CLAUDE -> "claude-opus-5-5"; else -> "" }
    fun defaultBase(p: Provider) = if (p == Provider.OPENAI) "https://api.openai.com/v1" else ""

    /** Set up enough to use: a service, a key (local servers may not need one) and a model. */
    val ready: Boolean get() = provider != Provider.OFF && effectiveModel.isNotBlank() &&
        (apiKey.isNotBlank() || (provider == Provider.OPENAI && baseUrl.isNotBlank() && !baseUrl.contains("api.openai.com")))
    private val effectiveModel get() = model.ifBlank { defaultModel(provider) }

    private val client by lazy {
        app.baseClient.newBuilder().readTimeout(180, TimeUnit.SECONDS).callTimeout(240, TimeUnit.SECONDS).build()
    }

    private fun instructions(language: String) =
        "You translate film and TV subtitles into $language. You get a JSON array of subtitle lines in order. " +
        "Translate each line into natural, spoken $language as a professional subtitler would: keep names, keep the " +
        "speaker's tone and register, use the earlier and later lines for context, and keep each line about as short as " +
        "the original. A line may contain ␤ for a line break: keep it where it belongs. Keep music notes and sound " +
        "tags like [laughs] (translate the words inside). Return exactly one translated line for each line given, in the " +
        "same order, as a JSON object {\"lines\": [...]} and nothing else."

    /** Translates [lines] into [language] (its English name); the same number of lines comes back, or an error. */
    fun translate(lines: List<String>, language: String): List<String> {
        val input = JSONArray(lines).toString()
        val text = when (provider) {
            Provider.CLAUDE -> claude(input, language)
            Provider.OPENAI -> openAi(input, language)
            Provider.GEMINI -> gemini(input, language)
            Provider.OFF -> throw IOException("AI translation is off")
        }
        val out = parseLines(text)
        if (out.size != lines.size) throw IOException("The AI returned ${out.size} lines for ${lines.size}")
        return out
    }

    /** The lines from the model's answer: {"lines": [...]} or a bare array, also inside a ```json fence. */
    internal fun parseLines(text: String): List<String> {
        val t = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val arr = runCatching { JSONObject(t).getJSONArray("lines") }.getOrNull()
            ?: runCatching { JSONArray(t) }.getOrNull()
            ?: runCatching { JSONObject(t.substring(t.indexOf('{'), t.lastIndexOf('}') + 1)).getJSONArray("lines") }.getOrNull()
            ?: throw IOException("The AI didn't answer with the translated lines")
        return (0 until arr.length()).map { arr.optString(it) }
    }

    private fun post(url: String, body: JSONObject, headers: Map<String, String>): JSONObject {
        val req = Request.Builder().url(url).post(body.toString().toRequestBody("application/json".toMediaType()))
            .apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        client.newCall(req).execute().use { r ->
            val text = r.body.string()
            if (!r.isSuccessful) {
                // The service's own message (never the key), shortened.
                val msg = runCatching { JSONObject(text).optJSONObject("error")?.optString("message") }.getOrNull()
                throw IOException(when (r.code) {
                    401, 403 -> "The AI service refused the API key (HTTP ${r.code})"
                    429 -> "The AI service is limiting requests or the account is out of credit (HTTP 429)"
                    else -> "AI translation failed (HTTP ${r.code})" + (msg?.takeIf { it.isNotBlank() }?.let { ": ${it.take(160)}" } ?: "")
                })
            }
            return JSONObject(text)
        }
    }

    /** Claude: the Messages API, with structured output so the answer is always {"lines": [...]}. */
    private fun claude(input: String, language: String): String {
        val schema = JSONObject().put("type", "object").put("additionalProperties", false).put("required", JSONArray().put("lines"))
            .put("properties", JSONObject().put("lines", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))))
        val body = JSONObject()
            .put("model", effectiveModel)
            .put("max_tokens", 16000)
            .put("system", instructions(language))
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", input)))
            // Translation needs little thinking: low effort answers sooner and costs less.
            .put("output_config", JSONObject().put("effort", "low").put("format", JSONObject().put("type", "json_schema").put("schema", schema)))
            // A request a safety check declines is answered by another model instead of failing.
            .put("fallbacks", "default")
        val res = post("https://api.anthropic.com/v1/messages", body, mapOf(
            "x-api-key" to apiKey, "anthropic-version" to "2026-10-21", "anthropic-beta" to "server-side-fallback-2026-07-01"))
        if (res.optString("stop_reason") == "refusal") throw IOException("Claude declined to translate these lines")
        if (res.optString("stop_reason") == "max_tokens") throw IOException("The translation was cut off")
        val content = res.optJSONArray("content") ?: throw IOException("Unexpected answer from Claude")
        return (0 until content.length()).mapNotNull { content.optJSONObject(it)?.takeIf { b -> b.optString("type") == "text" }?.optString("text") }
            .joinToString("")
    }

    /** OpenAI and services that copy its chat API (OpenRouter, Groq, DeepSeek, LM Studio, Ollama…). */
    private fun openAi(input: String, language: String): String {
        val body = JSONObject().put("model", effectiveModel)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", instructions(language)))
                .put(JSONObject().put("role", "user").put("content", input)))
            .put("response_format", JSONObject().put("type", "json_object"))
        val headers = if (apiKey.isNotBlank()) mapOf("Authorization" to "Bearer $apiKey") else emptyMap()
        val res = post("${baseUrl.ifBlank { defaultBase(Provider.OPENAI) }}/chat/completions", body, headers)
        return res.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
            ?: throw IOException("Unexpected answer from the AI service")
    }

    /** Google Gemini's generateContent, asking for JSON. */
    private fun gemini(input: String, language: String): String {
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", instructions(language)))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", input)))))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val res = post("https://generativelanguage.googleapis.com/v1beta/models/$effectiveModel:generateContent", body, mapOf("x-goog-api-key" to apiKey))
        val parts = res.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw IOException("Gemini sent no translation" + (res.optJSONObject("promptFeedback")?.optString("blockReason")?.let { " ($it)" } ?: ""))
        return (0 until parts.length()).joinToString("") { parts.optJSONObject(it)?.optString("text").orEmpty() }
    }
}
