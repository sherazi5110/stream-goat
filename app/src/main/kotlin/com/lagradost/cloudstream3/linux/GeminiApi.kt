package com.lagradost.cloudstream3.linux

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

/**
 * Google Gemini's generateContent, for AI subtitles and live subtitles. Takes both kinds of key: Google AI Studio's
 * ("AIza…", the Gemini API) and Google Cloud's Vertex AI keys ("AQ.…", which the Gemini API refuses). A model name that
 * doesn't exist ("gemini-3.8-flash") is replaced by a Flash model the key can use, said once, instead of failing.
 */
object GeminiApi {
    internal fun isVertexKey(key: String) = key.trim().startsWith("AQ.")

    /** "Gemini 2.5 Flash", "models/gemini-2.5-flash" → "gemini-2.5-flash". */
    internal fun normalize(model: String) = model.trim().removePrefix("models/").lowercase().replace(Regex("\\s+"), "-")

    internal fun url(model: String, key: String) = if (isVertexKey(key))
        "https://aiplatform.googleapis.com/v1/publishers/google/models/${normalize(model)}:generateContent"
        else "https://generativelanguage.googleapis.com/v1beta/models/${normalize(model)}:generateContent"

    /** The model used in place of one that doesn't exist (asked → used), so it's looked up and said once. */
    @Volatile private var replaced: Pair<String, String>? = null

    fun generate(client: OkHttpClient, key: String, model: String, body: JSONObject): JSONObject {
        val asked = normalize(model)
        replaced?.takeIf { it.first == asked }?.let { return post(client, key, it.second, body) }
        try { if (asked.isBlank()) throw ModelNotFound(); return post(client, key, asked, body) } catch (e: ModelNotFound) {
            val other = pick(models(client, key)) ?: throw IOException(
                if (asked.isBlank()) "Type a Gemini model name in Settings (a Google Cloud key can't list them)"
                else "Gemini has no model called \"$asked\". Type a model your key can use in Settings, such as a Gemini Flash model.")
            replaced = asked to other
            if (asked.isNotBlank()) runCatching { Notices.show("Gemini has no model \"$asked\": using $other") }
            return post(client, key, other, body)
        }
    }

    private class ModelNotFound : IOException()

    private fun post(client: OkHttpClient, key: String, model: String, body: JSONObject): JSONObject {
        val req = Request.Builder().url(url(model, key)).header("x-goog-api-key", key.trim())
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        client.newCall(req).execute().use { r ->
            val text = r.body.string()
            if (r.isSuccessful) return JSONObject(text)
            // The service's own message (never the key), shortened.
            val msg = runCatching { JSONObject(text).optJSONObject("error")?.optString("message") }.getOrNull().orEmpty()
            if (r.code == 404 || r.code == 400 && Regex("not found|is not supported|unknown model", RegexOption.IGNORE_CASE).containsMatchIn(msg)) throw ModelNotFound()
            throw IOException(when (r.code) {
                401, 403 -> "Google refused the API key (HTTP ${r.code})" + (if (isVertexKey(key)) ": a Google Cloud key needs the Vertex AI API turned on in its project" else "") +
                    (msg.takeIf { it.isNotBlank() }?.let { ". ${it.take(160)}" } ?: "")
                429 -> "Gemini is limiting requests or the key is out of quota (HTTP 429)"
                else -> "Gemini failed (HTTP ${r.code})" + (msg.takeIf { it.isNotBlank() }?.let { ": ${it.take(160)}" } ?: "")
            })
        }
    }

    /** The models an AI Studio key can use for generateContent (Vertex keys can't list them: none). */
    private fun models(client: OkHttpClient, key: String): List<String> {
        if (isVertexKey(key)) return emptyList()
        val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200").header("x-goog-api-key", key.trim()).build()
        return runCatching {
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use emptyList()
                val arr = JSONObject(r.body.string()).optJSONArray("models") ?: return@use emptyList()
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter { m ->
                    val ways = m.optJSONArray("supportedGenerationMethods")
                    ways != null && (0 until ways.length()).any { ways.optString(it) == "generateContent" }
                }.map { normalize(it.optString("name")) }
            }
        }.getOrDefault(emptyList())
    }

    /** The newest plain Flash model (not Lite, image, speech or live), else the newest Gemini model. */
    internal fun pick(models: List<String>): String? {
        val gemini = models.filter { it.startsWith("gemini-") && !Regex("image|tts|live|embedding|audio|thinking-exp", RegexOption.IGNORE_CASE).containsMatchIn(it) }
        fun version(m: String) = Regex("""gemini-(\d+(?:\.\d+)?)""").find(m)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        val stable = gemini.filter { !Regex("preview|exp", RegexOption.IGNORE_CASE).containsMatchIn(it) }.ifEmpty { gemini }
        val flash = stable.filter { "flash" in it && "lite" !in it }
        return (flash.ifEmpty { stable }).sortedWith(compareByDescending<String> { version(it) }.thenBy { it.length }).firstOrNull()
    }
}
