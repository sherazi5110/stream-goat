package com.lagradost.cloudstream3.linux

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
 * thriller series") and get matching films and shows. A free AI with no account or key (Pollinations), or the
 * one set up in Settings → Metadata & integrations, suggests titles; each is looked up on Cinemeta so it opens its own page (Play searches every extension). When the AI
 * doesn't answer, the words are searched on Cinemeta instead.
 */
object AskAi {
    data class Answer(val titles: List<Discover.Title>, val byAi: Boolean)

    suspend fun ask(request: String): Answer = withContext(Dispatchers.IO) {
        // The AI and Wikipedia's search (films and series whose article matches the words: good at "the one where…")
        // at the same time. A plot description puts Wikipedia's matches first.
        val (wanted, wiki) = coroutineScope {
            val ai = async { runCatching { suggest(request) }.getOrNull().orEmpty() }
            val wp = async { runCatching { wikipedia(request) }.getOrNull().orEmpty() }
            ai.await() to wp.await()
        }
        val plot = describesPlot(request)
        val order = if (plot) wiki.take(5) + wanted + wiki.drop(5) else wanted + wiki.take(if (wanted.isEmpty()) 10 else 3)
        val found = coroutineScope { order.map { w -> async { runCatching { resolve(w) }.getOrNull() } }.awaitAll() }
            .filterNotNull().distinctBy { it.url }
        if (found.isNotEmpty()) return@withContext Answer(found, true)
        // No AI answer: the words themselves, as a title search (films and shows).
        val plain = coroutineScope { listOf(false, true).map { s -> async { runCatching { cinemetaSearch(request, s) }.getOrDefault(emptyList()) } }.awaitAll() }
            .flatten().distinctBy { it.url }
        Answer(plain, false)
    }

    /** "a movie in which…", "the one where…", "about a…": a story being described, not a kind of film. */
    internal fun describesPlot(request: String): Boolean =
        Regex("\\b(in which|where|about|story|plot|who|whose|that has|scene|ends with|remember|named|called)\\b", RegexOption.IGNORE_CASE)
            .containsMatchIn(request) && request.trim().split(Regex("\\s+")).size >= 6

    /**
     * Wikipedia's full-text search over articles with a film or TV infobox: "Lamb (2021 film)" → Lamb, 2021, movie.
     * Free, no key; finds a film from a description of its plot far better than a title search.
     */
    private suspend fun wikipedia(request: String): List<Wanted> {
        suspend fun search(template: String): List<String> {
            val q = URLEncoder.encode("${request.take(250)} hastemplate:\"$template\"", "UTF-8")
            val text = app.get("${System.getProperty("cs.wiki.base") ?: "https://en.wikipedia.org"}/w/api.php?action=query&list=search&format=json&srlimit=8&srsearch=$q",
                headers = mapOf("User-Agent" to "StreamGoat/1.0 (film search)"), timeout = 20).text
            val a = JSONObject(text).optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
            return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("title") }
        }
        val films = runCatching { search("Infobox film") }.getOrDefault(emptyList()).map { it to false }
        val shows = runCatching { search("Infobox television") }.getOrDefault(emptyList()).map { it to true }
        return (films.take(6) + shows.take(3)).mapNotNull { (title, series) -> wikiTitle(title, series) }
    }

    /** "Lamb (2021 film)" → Lamb, 2021; "Dark (TV series)" → Dark. */
    internal fun wikiTitle(title: String, series: Boolean): Wanted? {
        val m = Regex("^(.*?)\\s*\\(([^)]*)\\)\\s*$").find(title)
        val name = (m?.groupValues?.get(1) ?: title).trim().takeIf { it.isNotBlank() } ?: return null
        val note = m?.groupValues?.get(2).orEmpty()
        val year = Regex("(19|20)\\d{2}").find(note)?.value?.toIntOrNull()
        val isSeries = when { "film" in note.lowercase() -> false; "series" in note.lowercase() || "tv" in note.lowercase() -> true; else -> series }
        return Wanted(name, year, null, isSeries)
    }

    internal data class Wanted(val title: String, val year: Int?, val original: String?, val series: Boolean?)

    private val prompt = """You are a film and TV expert. The user either describes a specific film or show they are trying to
remember (its plot, characters, a scene) or says what kind of thing they want to watch. Think about films and shows
from every country (Hollywood, India, Korea, Japan, Europe…). If they describe a specific one, put the titles whose plot
really matches first; then add similar ones. Reply with ONLY a JSON array of 15 real, existing titles, best match first,
no other text: [{"title":"English title","original":"original title if different","year":2014,"type":"movie"|"series"}]."""

    private val free get() = System.getProperty("cs.ask.base") ?: "https://text.pollinations.ai"

    /** The AI's suggestions: an OpenAI-style chat request to Pollinations' free endpoint (no key needed). */
    private suspend fun suggest(request: String): List<Wanted> {
        val body = JSONObject()
            .put("model", "openai")
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", prompt))
                .put(JSONObject().put("role", "user").put("content", request.take(500))))
            .put("referrer", "streamgoat")
        // The viewer's own AI (Claude, Gemini, Groq…) when one is set up: better answers than the free one.
        if (AiTranslator.ready) runCatching { parse(AiTranslator.chat(prompt, request.take(500), json = false)) }
            .onFailure { System.err.println("W/ask: own AI: ${it.message}") }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        val text = runCatching {
            app.post("$free/openai", requestBody = body.toString().toRequestBody("application/json".toMediaType()), headers = mapOf("Content-Type" to "application/json"), timeout = 40).text
        }.getOrNull()?.let { answer ->
            runCatching { JSONObject(answer).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content") }.getOrNull()
        } ?: runCatching {
            // The simple form of the same service, if the chat one is down.
            app.get("$free/" + URLEncoder.encode("$prompt\nUser: ${request.take(300)}", "UTF-8").replace("+", "%20"), timeout = 40).text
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
            Wanted(t, o.optString("year").take(4).toIntOrNull(), o.optString("original").trim().takeIf { it.isNotBlank() && it != t }, when { "ser" in type || "tv" in type || "show" in type -> true; "movie" in type || "film" in type -> false; else -> null })
        }.take(15)
    }

    /** The suggestion on Cinemeta (same name, year within one), as a title that opens its own page. */
    /**
     * The suggestion as a real title: on TMDB when there's a key (it knows titles from every country, by English or
     * original name), else Cinemeta. Same name (or one containing the other) and year within one; failing that, the
     * search's first hit from that year.
     */
    private suspend fun resolve(w: Wanted): Discover.Title? {
        if (Metadata.hasTmdb) tmdb(w)?.let { return it }
        val kinds = when (w.series) { true -> listOf(true); false -> listOf(false); null -> listOf(false, true) }
        for (name in listOfNotNull(w.title, w.original)) for (s in kinds) {
            pick(runCatching { cinemetaSearch(name, s) }.getOrDefault(emptyList()), name, w.year)?.let { return it }
        }
        return null
    }

    private fun pick(hits: List<Discover.Title>, name: String, year: Int?): Discover.Title? {
        val want = norm(name)
        fun yearOk(t: Discover.Title) = year == null || t.year == null || kotlin.math.abs(t.year - year) <= 1
        return hits.firstOrNull { norm(it.name) == want && yearOk(it) }
            ?: hits.firstOrNull { (norm(it.name).contains(want) || want.contains(norm(it.name))) && norm(it.name).length > 2 && yearOk(it) }
            ?: hits.firstOrNull { year != null && it.year == year }
    }

    private fun tmdb(w: Wanted): Discover.Title? {
        val path = when (w.series) { true -> "/search/tv"; false -> "/search/movie"; null -> "/search/multi" }
        for (name in listOfNotNull(w.title, w.original)) {
            val params = buildMap {
                put("query", name)
                if (w.year != null) put(if (w.series == true) "first_air_date_year" else "year", w.year.toString())
            }
            val a = Metadata.tmdbGet(path, params)?.optJSONArray("results") ?: continue
            val hits = (0 until a.length()).mapNotNull { a.optJSONObject(it) }
                .filter { it.optString("media_type").let { m -> m.isBlank() || m == "movie" || m == "tv" } }
                .mapNotNull { Discover.parseTmdb(it, w.series == true) }
            pick(hits, name, w.year)?.let { return it }
            // A year-filtered search finds the right one at the top even when its English name differs.
            if (w.year != null) hits.firstOrNull()?.let { return it }
        }
        return null
    }

    private suspend fun cinemetaSearch(query: String, series: Boolean): List<Discover.Title> {
        val type = if (series) "series" else "movie"
        val q = URLEncoder.encode(query.take(100), "UTF-8").replace("+", "%20")
        val text = app.get("${Metadata.cinemetaBase}/catalog/$type/top/search=$q.json", timeout = 20).text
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
