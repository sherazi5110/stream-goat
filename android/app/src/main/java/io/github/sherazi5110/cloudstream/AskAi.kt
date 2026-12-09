package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Discover's "Ask": say or type what you feel like watching ("a funny space movie like Guardians", "short Korean
 * thriller series") and get matching films and shows. A free AI with no account or key (Pollinations) suggests
 * titles; each is looked up on Cinemeta so it opens its own page (Play searches every extension). When the AI
 * doesn't answer, the words are searched on Cinemeta instead.
 */
object AskAi {
    data class Answer(val titles: List<Discover.Title>, val byAi: Boolean)

    suspend fun ask(request: String): Answer = withContext(Dispatchers.IO) {
        val wanted = runCatching { suggest(request) }.getOrNull().orEmpty()
        val found = coroutineScope { wanted.map { w -> async { runCatching { resolve(w) }.getOrNull() } }.awaitAll() }
            .filterNotNull().distinctBy { it.url }
        if (found.isNotEmpty()) return@withContext Answer(found, true)
        // No AI answer: the words themselves, as a title search (films and shows).
        val plain = coroutineScope { listOf(false, true).map { s -> async { runCatching { cinemetaSearch(request, s) }.getOrDefault(emptyList()) } }.awaitAll() }
            .flatten().distinctBy { it.url }
        Answer(plain, false)
    }

    internal data class Wanted(val title: String, val year: Int?, val series: Boolean?)

    private val prompt = """You recommend films and TV shows. The user says what they want to watch. Reply with ONLY a JSON array
of up to 12 real titles that match, best first, no other text: [{"title":"…","year":2014,"type":"movie"|"series"}].
Use the original English title when there is one."""

    /** The AI's suggestions: an OpenAI-style chat request to Pollinations' free endpoint (no key needed). */
    private suspend fun suggest(request: String): List<Wanted> {
        val body = JSONObject()
            .put("model", "openai")
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", prompt))
                .put(JSONObject().put("role", "user").put("content", request.take(500))))
            .put("referrer", "streamgoat")
        val text = runCatching {
            app.post("https://text.pollinations.ai/openai", requestBody = body.toString().toRequestBody("application/json".toMediaType()), headers = mapOf("Content-Type" to "application/json"), timeout = 40).text
        }.getOrNull()?.let { answer ->
            runCatching { JSONObject(answer).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content") }.getOrNull()
        } ?: runCatching {
            // The simple form of the same service, if the chat one is down.
            app.get("https://text.pollinations.ai/" + URLEncoder.encode("$prompt\nUser: ${request.take(300)}", "UTF-8").replace("+", "%20"), timeout = 40).text
        }.getOrNull() ?: return emptyList()
        return parse(text)
    }

    /** The JSON array in the AI's answer (it sometimes wraps it in text or ```json fences). */
    internal fun parse(text: String): List<Wanted> {
        val start = text.indexOf('['); val end = text.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        val a = runCatching { JSONArray(text.substring(start, end + 1)) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
            val t = o.optString("title").ifBlank { o.optString("name") }.trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val type = o.optString("type").lowercase()
            Wanted(t, o.optString("year").take(4).toIntOrNull(), when { "ser" in type || "tv" in type || "show" in type -> true; "movie" in type || "film" in type -> false; else -> null })
        }.take(12)
    }

    /** The suggestion on Cinemeta (same name, year within one), as a title that opens its own page. */
    private suspend fun resolve(w: Wanted): Discover.Title? {
        val kinds = when (w.series) { true -> listOf(true); false -> listOf(false); null -> listOf(false, true) }
        for (s in kinds) {
            val hits = cinemetaSearch(w.title, s)
            val want = norm(w.title)
            hits.firstOrNull { norm(it.name) == want && (w.year == null || it.year == null || kotlin.math.abs(it.year - w.year) <= 1) }
                ?.let { return it }
            hits.firstOrNull { norm(it.name) == want }?.let { return it }
        }
        return null
    }

    private suspend fun cinemetaSearch(query: String, series: Boolean): List<Discover.Title> {
        val type = if (series) "series" else "movie"
        val q = URLEncoder.encode(query.take(100), "UTF-8").replace("+", "%20")
        val text = app.get("https://v3-cinemeta.strem.io/catalog/$type/top/search=$q.json", timeout = 20).text
        val metas = JSONObject(text).optJSONArray("metas") ?: return emptyList()
        return (0 until metas.length()).mapNotNull { metas.optJSONObject(it) }.mapNotNull { o ->
            val id = o.optString("imdb_id").ifBlank { o.optString("id") }.takeIf { it.startsWith("tt") } ?: return@mapNotNull null
            Discover.Title(o.optString("name").ifBlank { return@mapNotNull null }, "discover:$id",
                if (series) TvType.TvSeries else TvType.Movie,
                o.optString("poster").ifBlank { "https://images.metahub.space/poster/medium/$id/img" },
                o.optString("imdbRating").toDoubleOrNull()?.let { Score.from(it, 10) },
                o.optString("releaseInfo").take(4).toIntOrNull(), o.optString("description").ifBlank { null })
        }
    }

    private fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("^the |[^a-z0-9]"), "")
}
