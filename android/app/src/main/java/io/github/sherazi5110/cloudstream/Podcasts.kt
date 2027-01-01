// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.net.URLEncoder

/**
 * Free podcasts: Apple's public podcast directory (search, top charts by country and genre; no account or key) and each
 * show's own RSS feed (its episodes, streamed from the show's host). Subscriptions, what you listened to and where you
 * stopped are kept in the "podcasts" settings file, which backups and Google Drive cloud backup include.
 */
object Podcasts {
    data class Show(val id: Long, val title: String, val author: String, val artwork: String?, val feedUrl: String?,
                    val genre: String?, val genreIds: List<String> = emptyList()) {
        fun json(): JSONObject = JSONObject().put("id", id).put("title", title).put("author", author).put("artwork", artwork ?: "")
            .put("feed", feedUrl ?: "").put("genre", genre ?: "").put("genres", JSONArray(genreIds))
    }
    data class Episode(val guid: String, val title: String, val description: String, val date: Long, val durationSec: Long,
                       val audioUrl: String, val mime: String?, val image: String?)

    /** A listened episode: where you stopped, for Continue listening and the recommendations. */
    data class Listen(val show: Show, val episode: Episode, val position: Long, val duration: Long, val updated: Long) {
        val finished get() = duration > 0 && position >= duration * 0.95
    }

    /** The genres Apple's charts know (id → name). */
    val genres = listOf("1303" to "Comedy", "1489" to "News", "1488" to "True Crime", "1324" to "Society & Culture",
        "1321" to "Business", "1304" to "Education", "1318" to "Technology", "1512" to "Health & Fitness", "1545" to "Sports",
        "1487" to "History", "1314" to "Religion & Spirituality", "1533" to "Science", "1309" to "TV & Film", "1310" to "Music",
        "1305" to "Kids & Family", "1301" to "Arts", "1511" to "Government", "1483" to "Fiction", "1502" to "Leisure")

    /** Bumped when subscriptions or history change (screens reload). */
    var version by mutableIntStateOf(0)
        private set
    /**
     * Bumped when only the place in the episode playing moved (saved every ~10 s): what shows the place (Continue
     * listening) reloads, not the lists and recommendations (they used to reload, and lose the remote's place, each time).
     */
    var progressVersion by mutableIntStateOf(0)
        private set

    private val prefs get() = App.context.getSharedPreferences("podcasts", 0)
    private val country get() = Settings.musicCountry.lowercase().takeIf { it.length == 2 }
        ?: java.util.Locale.getDefault().country.lowercase().takeIf { it.length == 2 } ?: "us"

    private fun get(url: String): String {
        val req = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Linux; Android 14) StreamGoat").build()
        app.baseClient.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            return r.body.string()
        }
    }

    private fun show(o: JSONObject): Show? {
        val id = o.optLong("collectionId").takeIf { it > 0 } ?: return null
        return Show(id, o.optString("collectionName").ifBlank { o.optString("trackName") }, o.optString("artistName"),
            o.optString("artworkUrl600").ifBlank { o.optString("artworkUrl100") }.ifBlank { null },
            o.optString("feedUrl").ifBlank { null }, o.optString("primaryGenreName").ifBlank { null },
            o.optJSONArray("genreIds")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty())
    }

    private fun showFrom(o: JSONObject) = Show(o.optLong("id"), o.optString("title"), o.optString("author"), o.optString("artwork").ifBlank { null },
        o.optString("feed").ifBlank { null }, o.optString("genre").ifBlank { null },
        o.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty())

    // ---------------------------------------------------------------- directory

    /** Episodes by their name, with the show they're from. */
    suspend fun searchEpisodes(term: String): List<Pair<Show, Episode>> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(term.trim(), "UTF-8")
        episodesFrom(JSONObject(get("https://itunes.apple.com/search?media=podcast&entity=podcastEpisode&limit=30&country=$country&term=$q")))
    }

    internal fun episodesFrom(res: JSONObject): List<Pair<Show, Episode>> = res.optJSONArray("results")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty().mapNotNull { o ->
        val audio = o.optString("episodeUrl").ifBlank { return@mapNotNull null }
        val title = o.optString("trackName").ifBlank { return@mapNotNull null }
        val s = show(o) ?: return@mapNotNull null
        // Only what plays as audio here: an episode can be a film or a PDF.
        if (o.optString("episodeContentType").let { it.isNotBlank() && it != "audio" }) return@mapNotNull null
        val date = runCatching { java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.parse(o.optString("releaseDate").take(19))?.time }.getOrNull() ?: 0L
        s.copy(title = o.optString("collectionName").ifBlank { s.title }) to Episode(o.optString("episodeGuid").ifBlank { audio }, title, o.optString("description"), date,
            o.optLong("trackTimeMillis") / 1000, audio, null, o.optString("artworkUrl600").ifBlank { null })
    }.distinctBy { it.second.guid }

    suspend fun search(term: String): List<Show> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(term.trim(), "UTF-8")
        val res = JSONObject(get("https://itunes.apple.com/search?media=podcast&entity=podcast&limit=40&country=$country&term=$q"))
        res.optJSONArray("results")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::show) } }.orEmpty()
            .filter { it.feedUrl != null }
    }

    /** The country's top podcasts, of one genre or all. */
    suspend fun top(genreId: String? = null, limit: Int = 30): List<Show> = withContext(Dispatchers.IO) {
        val g = genreId?.let { "/genre=$it" }.orEmpty()
        val feed = JSONObject(get("https://itunes.apple.com/$country/rss/toppodcasts/limit=$limit$g/json")).optJSONObject("feed")
        // One entry comes as an object, more as an array.
        val entries = feed?.optJSONArray("entry") ?: feed?.optJSONObject("entry")?.let { JSONArray().put(it) } ?: return@withContext emptyList()
        val ids = (0 until entries.length()).mapNotNull { entries.optJSONObject(it)?.optJSONObject("id")?.optJSONObject("attributes")?.optString("im:id") }
        lookup(ids)
    }

    /** Full details (feed address, genres) of shows by id, in the order given. */
    suspend fun lookup(ids: List<String>): List<Show> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyList()
        val found = ids.chunked(100).flatMap { chunk ->
            val res = JSONObject(get("https://itunes.apple.com/lookup?country=$country&entity=podcast&id=${chunk.joinToString(",")}"))
            res.optJSONArray("results")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::show) } }.orEmpty()
        }.associateBy { it.id.toString() }
        ids.mapNotNull { found[it] }.filter { it.feedUrl != null }
    }

    // ---------------------------------------------------------------- episodes (the show's RSS feed)

    private val feeds = mutableMapOf<String, Pair<Long, List<Episode>>>()

    /** The show's episodes, newest first (kept for 30 minutes). */
    suspend fun episodes(show: Show, force: Boolean = false): List<Episode> = withContext(Dispatchers.IO) {
        val url = show.feedUrl ?: return@withContext emptyList()
        feeds[url]?.takeIf { !force && System.currentTimeMillis() - it.first < 30 * 60_000 }?.let { return@withContext it.second }
        val list = parseFeed(get(url), show.artwork) { d -> synchronized(descriptions) { descriptions[url] = plain(d).take(1500) } }
            .sortedByDescending { it.date }
        synchronized(feeds) { feeds[url] = System.currentTimeMillis() to list }
        list
    }

    /** The show's description, from its feed (kept with the episodes). */
    private val descriptions = mutableMapOf<String, String>()
    fun description(show: Show): String? = show.feedUrl?.let { descriptions[it] }

    internal fun parseFeed(xml: String, fallbackImage: String?, onChannelDescription: (String) -> Unit = {}): List<Episode> {
        val parser = android.util.Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); setInput(xml.reader()) }
        val out = mutableListOf<Episode>()
        var inItem = false
        var title = ""; var desc = ""; var guid = ""; var date = 0L; var dur = 0L; var audio = ""; var mime: String? = null; var image: String? = null
        var channelDesc = ""
        val rfc = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", java.util.Locale.US)
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "item" -> { inItem = true; title = ""; desc = ""; guid = ""; date = 0; dur = 0; audio = ""; mime = null; image = null }
                    "enclosure" -> if (inItem) { audio = parser.getAttributeValue(null, "url").orEmpty(); mime = parser.getAttributeValue(null, "type") }
                    "itunes:image" -> if (inItem) image = parser.getAttributeValue(null, "href")
                    "title" -> if (inItem) title = parser.safeText()
                    "guid" -> if (inItem) guid = parser.safeText()
                    "pubDate" -> if (inItem) date = runCatching { rfc.parse(parser.safeText().trim())?.time }.getOrNull() ?: 0
                    "itunes:duration" -> if (inItem) dur = duration(parser.safeText())
                    "description", "itunes:summary", "content:encoded" -> {
                        val t = parser.safeText()
                        if (inItem) { if (desc.isBlank() || parser.name == "description") desc = t } else if (channelDesc.isBlank()) channelDesc = t
                    }
                }
                XmlPullParser.END_TAG -> if (parser.name == "item") {
                    inItem = false
                    if (audio.isNotBlank()) out += Episode(guid.ifBlank { audio }, title.trim(), plain(desc).take(1200), date, dur, audio, mime, image ?: fallbackImage)
                }
            }
        }
        if (channelDesc.isNotBlank()) onChannelDescription(channelDesc)
        return out
    }

    private fun XmlPullParser.safeText(): String = runCatching { nextText() }.getOrDefault("")

    /** "1:02:03", "62:03" or seconds. */
    internal fun duration(s: String): Long {
        val parts = s.trim().split(':').mapNotNull { it.trim().toLongOrNull() }
        return parts.fold(0L) { acc, p -> acc * 60 + p }
    }

    /** HTML (show notes) to plain text. */
    fun plain(html: String): String = android.text.Html.fromHtml(html, android.text.Html.FROM_HTML_MODE_COMPACT).toString()
        .replace(Regex("\\uFFFC"), "").replace(Regex("\n{3,}"), "\n\n").trim()

    // ---------------------------------------------------------------- your podcasts (backed up)

    fun subscriptions(): List<Show> = runCatching {
        val a = JSONArray(prefs.getString("subscriptions", "[]")); (0 until a.length()).map { showFrom(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun subscribed(show: Show) = subscriptions().any { it.id == show.id }

    fun toggleSubscription(show: Show) {
        val now = subscriptions()
        val next = if (now.any { it.id == show.id }) now.filter { it.id != show.id } else listOf(show) + now
        prefs.edit().putString("subscriptions", JSONArray(next.map { it.json() }).toString()).apply()
        version++
    }

    fun history(): List<Listen> = runCatching {
        val a = JSONArray(prefs.getString("history", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Listen(showFrom(o.getJSONObject("show")), episodeFrom(o.getJSONObject("episode")), o.optLong("pos"), o.optLong("duration"), o.optLong("updated"))
        }
    }.getOrDefault(emptyList())

    private fun episodeFrom(e: JSONObject) = Episode(e.optString("guid"), e.optString("title"), e.optString("desc"), e.optLong("date"),
        e.optLong("dur"), e.optString("audio"), e.optString("mime").ifBlank { null }, e.optString("image").ifBlank { null })
    private fun json(e: Episode) = JSONObject().put("guid", e.guid).put("title", e.title).put("desc", e.description.take(300)).put("date", e.date)
        .put("dur", e.durationSec).put("audio", e.audioUrl).put("mime", e.mime ?: "").put("image", e.image ?: "")

    /** The episodes you saved, in the order they play ([PodcastPlayer.queue]). */
    fun saved(): List<Pair<Show, Episode>> = runCatching {
        val a = JSONArray(prefs.getString("saved", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { showFrom(it.getJSONObject("show")) to episodeFrom(it.getJSONObject("episode")) }
    }.getOrDefault(emptyList())
    fun keepSaved(list: List<Pair<Show, Episode>>) { runCatching { prefs.edit().putString("saved", JSONArray(list.map { (s, e) -> JSONObject().put("show", s.json()).put("episode", json(e)) }).toString()).apply() } }

    fun positionOf(e: Episode): Long = history().firstOrNull { it.episode.guid == e.guid }?.position ?: 0

    /** Where you are in [e] (ms); newest first, 200 kept. */
    fun saveProgress(show: Show, e: Episode, position: Long, duration: Long) {
        val entry = JSONObject().put("show", show.json()).put("episode", json(e))
            .put("pos", position).put("duration", duration).put("updated", System.currentTimeMillis())
        val rest = runCatching { JSONArray(prefs.getString("history", "[]")) }.getOrDefault(JSONArray())
        // Already the newest: only its place moved, the history list stays as it is.
        val placeOnly = rest.optJSONObject(0)?.optJSONObject("episode")?.optString("guid") == e.guid
        val out = JSONArray().put(entry)
        for (i in 0 until rest.length()) {
            val o = rest.optJSONObject(i) ?: continue
            if (o.optJSONObject("episode")?.optString("guid") != e.guid && out.length() < 200) out.put(o)
        }
        prefs.edit().putString("history", out.toString()).apply()
        if (placeOnly) progressVersion++ else version++
    }

    fun clearHistory() { prefs.edit().remove("history").apply(); version++ }

    /**
     * For you: the top shows of the genres you listen to and subscribe to most (what you listened to counts double),
     * leaving out the ones you already follow. With nothing yet, the country's top podcasts.
     */
    suspend fun recommendations(): List<Pair<String, List<Show>>> = coroutineScope {
        val weights = mutableMapOf<String, Int>()
        subscriptions().forEach { s -> s.genreIds.filter { id -> genres.any { it.first == id } }.forEach { weights[it] = (weights[it] ?: 0) + 1 } }
        history().take(50).forEach { l -> l.show.genreIds.filter { id -> genres.any { it.first == id } }.forEach { weights[it] = (weights[it] ?: 0) + 2 } }
        val mine = (subscriptions().map { it.id } + history().map { it.show.id }).toSet()
        val picks = weights.entries.sortedByDescending { it.value }.take(3).map { it.key }
        if (picks.isEmpty()) return@coroutineScope emptyList()
        picks.map { id -> async { runCatching { top(id, 25) }.getOrDefault(emptyList()).filter { it.id !in mine }.let { list ->
            ("Because you like " + (genres.firstOrNull { it.first == id }?.second ?: "these")) to list } } }
            .awaitAll().filter { it.second.isNotEmpty() }
    }
}
