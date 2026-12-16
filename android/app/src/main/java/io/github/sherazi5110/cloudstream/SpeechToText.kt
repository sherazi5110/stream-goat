package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.app
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Speech to text with the viewer's own API key, for live podcast subtitles: an OpenAI-compatible transcription service
 * (OpenAI's Whisper, Groq's Whisper…) or Google Gemini. Claude doesn't take audio, so it isn't offered here (it can
 * still translate the lines). Kept with the AI translation settings, on this device only (out of backups).
 */
object SpeechToText {
    enum class Provider(val label: String) { OFF("Off"), OPENAI("OpenAI-compatible (Whisper)"), GEMINI("Google Gemini") }
    data class Segment(val start: Double, val end: Double, val text: String)

    private val prefs get() = App.context.getSharedPreferences("ai_translate", 0)

    var provider: Provider
        get() = runCatching { Provider.valueOf(prefs.getString("stt_provider", "")!!) }.getOrNull() ?: when (AiTranslator.provider) {
            // Set up for translation with a service that also transcribes: the same one, unless changed.
            AiTranslator.Provider.OPENAI -> Provider.OPENAI
            AiTranslator.Provider.GEMINI -> Provider.GEMINI
            else -> Provider.OFF
        }
        set(v) = prefs.edit().putString("stt_provider", v.name).apply()
    var apiKey: String
        get() = prefs.getString("stt_key", "").orEmpty().ifBlank { if (sameAsTranslation) AiTranslator.apiKey else "" }
        set(v) = prefs.edit().putString("stt_key", v.trim()).apply()
    var model: String
        get() = prefs.getString("stt_model", "").orEmpty()
        set(v) = prefs.edit().putString("stt_model", v.trim()).apply()
    var baseUrl: String
        get() = prefs.getString("stt_base", "").orEmpty().ifBlank { if (sameAsTranslation) AiTranslator.baseUrl else "" }
        set(v) = prefs.edit().putString("stt_base", v.trim().trimEnd('/')).apply()

    private val sameAsTranslation get() = (provider == Provider.OPENAI && AiTranslator.provider == AiTranslator.Provider.OPENAI) ||
        (provider == Provider.GEMINI && AiTranslator.provider == AiTranslator.Provider.GEMINI)

    fun defaultModel(p: Provider) = if (p == Provider.OPENAI) "whisper-1" else ""
    private val effectiveModel get() = model.ifBlank { defaultModel(provider) }

    val ready: Boolean get() = provider != Provider.OFF && (apiKey.isNotBlank() || baseUrl.isNotBlank() && "api.openai.com" !in baseUrl)

    private val client by lazy { app.baseClient.newBuilder().readTimeout(180, TimeUnit.SECONDS).callTimeout(240, TimeUnit.SECONDS).build() }

    /** The speech in [audio] (an MP3 piece), with times in seconds from its start. */
    fun transcribe(audio: ByteArray, mime: String = "audio/mpeg"): List<Segment> = when (provider) {
        Provider.OPENAI -> whisper(audio, mime)
        Provider.GEMINI -> gemini(audio, mime)
        Provider.OFF -> throw IOException("Speech to text is off")
    }

    private fun send(req: Request): JSONObject = client.newCall(req).execute().use { r ->
        val text = r.body.string()
        if (!r.isSuccessful) {
            val msg = runCatching { JSONObject(text).optJSONObject("error")?.optString("message") }.getOrNull()
            throw IOException(when (r.code) {
                401, 403 -> "The speech-to-text service refused the API key (HTTP ${r.code})"
                429 -> "The speech-to-text service is limiting requests or the account is out of credit (HTTP 429)"
                else -> "Speech to text failed (HTTP ${r.code})" + (msg?.takeIf { it.isNotBlank() }?.let { ": ${it.take(160)}" } ?: "")
            })
        }
        JSONObject(text)
    }

    /** The model typed; else OpenAI's whisper-1, or the Whisper model another service (Groq…) lists. */
    @Volatile private var listed: Pair<String, String>? = null
    private fun speechModel(): String {
        if (model.isNotBlank()) return model
        val base = baseUrl.ifBlank { "https://api.openai.com/v1" }
        if ("api.openai.com" in base) return "whisper-1"
        listed?.takeIf { it.first == base }?.let { return it.second }
        val pick = OpenAiCompat.pickSpeech(OpenAiCompat.models(client, base, apiKey)) ?: "whisper-1"
        listed = base to pick
        return pick
    }

    /** OpenAI's /audio/transcriptions (Whisper): segments with their times. */
    private fun whisper(audio: ByteArray, mime: String): List<Segment> {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "clip.mp3", audio.toRequestBody(mime.toMediaType()))
            .addFormDataPart("model", speechModel())
            .addFormDataPart("response_format", "verbose_json")
            .addFormDataPart("timestamp_granularities[]", "segment")
            .build()
        val req = Request.Builder().url("${baseUrl.ifBlank { "https://api.openai.com/v1" }}/audio/transcriptions").post(body)
            .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey") }.build()
        val res = send(req)
        val segs = res.optJSONArray("segments")
        if (segs != null && segs.length() > 0) return (0 until segs.length()).mapNotNull { i ->
            val o = segs.optJSONObject(i) ?: return@mapNotNull null
            Segment(o.optDouble("start"), o.optDouble("end"), o.optString("text").trim()).takeIf { it.text.isNotBlank() }
        }
        // Models that give only the text: spread its sentences over the piece.
        return spread(res.optString("text"), res.optDouble("duration", 0.0).takeIf { it > 0 } ?: 60.0)
    }

    /** Gemini listens to the piece and writes the lines with their times. */
    private fun gemini(audio: ByteArray, mime: String): List<Segment> {
        val prompt = "Transcribe the speech in this audio clip exactly, in its own language. Split it into subtitle lines " +
            "of at most two short sentences. Answer as JSON: [{\"start\": seconds, \"end\": seconds, \"text\": \"...\"}], with " +
            "times in seconds from the start of the clip. Leave out music and silence."
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray()
                .put(JSONObject().put("inline_data", JSONObject().put("mime_type", mime).put("data", android.util.Base64.encodeToString(audio, android.util.Base64.NO_WRAP))))
                .put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val parts = GeminiApi.generate(client, apiKey, effectiveModel, body).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw IOException("Gemini sent no transcript")
        val text = (0 until parts.length()).joinToString("") { parts.optJSONObject(it)?.optString("text").orEmpty() }
        return parseSegments(text)
    }

    internal fun parseSegments(text: String): List<Segment> {
        val t = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val a = runCatching { JSONArray(t) }.getOrNull() ?: runCatching { JSONObject(t).optJSONArray("segments") }.getOrNull()
            ?: throw IOException("The transcript wasn't in the expected form")
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            Segment(o.optDouble("start", 0.0), o.optDouble("end", o.optDouble("start", 0.0) + 3), o.optString("text").trim()).takeIf { it.text.isNotBlank() }
        }
    }

    /** Plain text over [seconds]: each sentence gets time in proportion to its length. */
    internal fun spread(text: String, seconds: Double): List<Segment> {
        val sentences = text.split(Regex("(?<=[.!?…])\\s+")).map { it.trim() }.filter { it.isNotBlank() }
        val total = sentences.sumOf { it.length }.coerceAtLeast(1)
        var at = 0.0
        return sentences.map { s -> val d = seconds * s.length / total; Segment(at, at + d, s).also { at += d } }
    }
}
