package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.app
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Subtitle translation (and Discover's Ask) with an AI model on the viewer's own API key: Claude (Anthropic), any OpenAI-compatible service
 * (OpenAI, OpenRouter, Groq, DeepSeek, a local LM Studio or Ollama…) or Google Gemini. It reads a whole batch of
 * lines at once, so names, tone and context carry across lines, which machine translation translates one by one.
 *
 * The key, model and service stay on this device: they're kept in their own settings file, which backups and cloud
 * sync leave out, and they're sent only to the service picked.
 */
object AiTranslator {
    enum class Provider(val label: String) { OFF("Off"), CLAUDE("Claude (Anthropic)"), OPENAI("OpenAI-compatible"), GEMINI("Google Gemini") }

    private val prefs get() = Platform.context.getSharedPreferences("ai_translate", 0)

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
    // A model needn't be typed for OpenAI-compatible services and Gemini: one is picked from the service's own list.
    val ready: Boolean get() = provider != Provider.OFF && (effectiveModel.isNotBlank() || provider != Provider.CLAUDE) &&
        (apiKey.isNotBlank() || (provider == Provider.OPENAI && baseUrl.isNotBlank() && !baseUrl.contains("api.openai.com")))
    /** "Claude (Anthropic)", "Groq"…: what's set up, for showing. */
    val serviceName: String get() = if (provider == Provider.OPENAI) OpenAiCompat.serviceOf(baseUrl.ifBlank { defaultBase(provider) })?.name ?: "Your AI service" else provider.label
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
        val out = parseLines(chat(instructions(language), JSONArray(lines).toString(), json = true))
        if (out.size != lines.size) throw IOException("The AI returned ${out.size} lines for ${lines.size}")
        return out
    }

    /** One question ([input], with [system] instructions) to the service picked; [json]: the answer is {"lines": [...]}. */
    fun chat(system: String, input: String, json: Boolean): String = when (provider) {
        Provider.CLAUDE -> claude(system, input, json)
        Provider.OPENAI -> openAi(system, input, json)
        Provider.GEMINI -> gemini(system, input, json)
        Provider.OFF -> throw IOException("The AI is off")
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
                    else -> "The AI service failed (HTTP ${r.code})" + (msg?.takeIf { it.isNotBlank() }?.let { ": ${it.take(160)}" } ?: "")
                })
            }
            return JSONObject(text)
        }
    }

    /** Claude: the Messages API, with structured output so the answer is always {"lines": [...]}. */
    private fun claude(system: String, input: String, json: Boolean): String {
        val schema = JSONObject().put("type", "object").put("additionalProperties", false).put("required", JSONArray().put("lines"))
            .put("properties", JSONObject().put("lines", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))))
        val body = JSONObject()
            .put("model", effectiveModel)
            .put("max_tokens", 16000)
            .put("system", system)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", input)))
            // Translation needs little thinking: low effort answers sooner and costs less.
            .put("output_config", JSONObject().put("effort", "low").apply { if (json) put("format", JSONObject().put("type", "json_schema").put("schema", schema)) })
            // A request a safety check declines is answered by another model instead of failing.
            .put("fallbacks", "default")
        val res = post("https://api.anthropic.com/v1/messages", body, mapOf(
            "x-api-key" to apiKey, "anthropic-version" to "2026-10-21", "anthropic-beta" to "server-side-fallback-2026-07-01"))
        if (res.optString("stop_reason") == "refusal") throw IOException("Claude declined to answer this")
        if (res.optString("stop_reason") == "max_tokens") throw IOException("The answer was cut off")
        val content = res.optJSONArray("content") ?: throw IOException("Unexpected answer from Claude")
        return (0 until content.length()).mapNotNull { content.optJSONObject(it)?.takeIf { b -> b.optString("type") == "text" }?.optString("text") }
            .joinToString("")
    }

    /** OpenAI and services that copy its chat API (OpenRouter, Groq, DeepSeek, LM Studio, Ollama…). */
    private fun openAi(system: String, input: String, wantJson: Boolean): String {
        val base = baseUrl.ifBlank { defaultBase(Provider.OPENAI) }
        val headers = if (apiKey.isNotBlank()) mapOf("Authorization" to "Bearer $apiKey") else emptyMap()
        fun ask(model: String, json: Boolean): JSONObject {
            val body = JSONObject().put("model", model)
                .put("messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", input)))
            if (json) body.put("response_format", JSONObject().put("type", "json_object"))
            return post("$base/chat/completions", body, headers)
        }
        var model = openAiModel(base, force = false)
        var json = wantJson
        var res: JSONObject? = null
        repeat(3) {
            if (res != null) return@repeat
            try { res = ask(model, json) } catch (e: IOException) {
                val m = e.message.orEmpty()
                when {
                    // Some models (on OpenRouter, Ollama…) don't take "answer as JSON": asked without it (the lines are read either way).
                    json && Regex("response_format|json_object|json mode", RegexOption.IGNORE_CASE).containsMatchIn(m) -> json = false
                    // A model the service doesn't have: one from its own list.
                    Regex("HTTP 404|model", RegexOption.IGNORE_CASE).containsMatchIn(m) && Regex("HTTP 4\\d\\d").containsMatchIn(m) -> {
                        val other = openAiModel(base, force = true)
                        if (other == model) throw e
                        model = other
                    }
                    else -> throw e
                }
            }
        }
        return res?.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
            ?: throw IOException("Unexpected answer from the AI service")
    }

    /** The model typed, else (or when [force]d, after the service said it has no such model) one from the service's list. */
    @Volatile private var picked: Pair<String, String>? = null
    private fun openAiModel(base: String, force: Boolean): String {
        if (model.isNotBlank() && !force) return model
        picked?.takeIf { it.first == "$base|$model" }?.let { return it.second }
        val ids = OpenAiCompat.models(client, base, apiKey)
        val pick = OpenAiCompat.pickChat(ids, base) ?: throw IOException(
            if (model.isBlank()) "Type a model name: the service didn't list its models" else "The service has no model \"$model\" and didn't list others")
        if (model.isNotBlank()) runCatching { Notices.show("The AI service has no model \"$model\": using $pick") }
        picked = "$base|$model" to pick
        return pick
    }

    /** Google Gemini's generateContent, asking for JSON. */
    private fun gemini(system: String, input: String, json: Boolean): String {
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", input)))))
            .apply { if (json) put("generationConfig", JSONObject().put("responseMimeType", "application/json")) }
        val res = GeminiApi.generate(client, apiKey, effectiveModel, body)
        val parts = res.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw IOException("Gemini sent no answer" + (res.optJSONObject("promptFeedback")?.optString("blockReason")?.let { " ($it)" } ?: ""))
        return (0 until parts.length()).joinToString("") { parts.optJSONObject(it)?.optString("text").orEmpty() }
    }
}
