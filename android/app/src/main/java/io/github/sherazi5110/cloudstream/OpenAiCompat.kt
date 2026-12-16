package io.github.sherazi5110.cloudstream

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Services with OpenAI's API, several with a free tier: picked in Settings by name (their address filled in), and their
 * model chosen from the list the service gives when none is typed or the one typed doesn't exist there.
 */
object OpenAiCompat {
    /** Name, address up to /v1, where to get a key (blank: none needed), and whether it has a free tier. */
    data class Service(val name: String, val base: String, val keys: String, val free: Boolean)

    val services = listOf(
        Service("Groq", "https://api.groq.com/openai/v1", "console.groq.com/keys", true),
        Service("OpenRouter", "https://openrouter.ai/api/v1", "openrouter.ai/keys", true),
        Service("Mistral", "https://api.mistral.ai/v1", "console.mistral.ai/api-keys", true),
        Service("Cerebras", "https://api.cerebras.ai/v1", "cloud.cerebras.ai", true),
        Service("OpenAI", "https://api.openai.com/v1", "platform.openai.com/api-keys", false),
        Service("DeepSeek", "https://api.deepseek.com/v1", "platform.deepseek.com/api_keys", false),
        Service("Ollama / LM Studio", "http://localhost:11434/v1", "", true),
    )

    fun serviceOf(base: String) = services.firstOrNull { it.base.substringBefore("/v1") == base.trim().trimEnd('/').substringBefore("/v1") }

    /** The models the service lists (GET /models), or none when it doesn't say. */
    fun models(client: OkHttpClient, base: String, key: String): List<String> {
        val req = Request.Builder().url("${base.trimEnd('/')}/models").apply { if (key.isNotBlank()) header("Authorization", "Bearer ${key.trim()}") }.build()
        return runCatching {
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use emptyList()
                val o = JSONObject(r.body.string())
                val arr = o.optJSONArray("data") ?: o.optJSONArray("models") ?: return@use emptyList()
                (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { m -> m.optString("id").ifBlank { m.optString("name") } }?.takeIf { it.isNotBlank() } }
            }
        }.getOrDefault(emptyList())
    }

    private val notChat = Regex("whisper|tts|embed|moderation|image|dall-e|guard|audio|rerank|transcribe|realtime|vision|ocr|search|computer|codestral|coder|distil", RegexOption.IGNORE_CASE)
    // Good at translation and on free tiers, in order of preference.
    private val liked = listOf("gpt-4o-mini", "gpt-4.1-mini", "llama-3.3-70b", "llama-4", "mistral-small", "mistral-medium", "gemma", "qwen", "llama-3.1-70b", "deepseek-chat", "llama")

    /** A chat model for translating: on OpenRouter a free one (":free") first, then the families above, else the first. */
    fun pickChat(ids: List<String>, base: String): String? {
        val chat = ids.filter { !notChat.containsMatchIn(it) }.ifEmpty { return null }
        val pool = if ("openrouter" in base) chat.filter { it.endsWith(":free") }.ifEmpty { chat } else chat
        return liked.firstNotNullOfOrNull { want -> pool.filter { want in it.lowercase() }.minByOrNull { it.length } } ?: pool.first()
    }

    /** A speech-to-text model (Whisper, or a transcribe model), or null. */
    fun pickSpeech(ids: List<String>): String? =
        ids.filter { "whisper" in it.lowercase() }.sortedWith(compareBy({ "turbo" in it }, { it.length })).firstOrNull()
            ?: ids.firstOrNull { "transcribe" in it.lowercase() }
}
