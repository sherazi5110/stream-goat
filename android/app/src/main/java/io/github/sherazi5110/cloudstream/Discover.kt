package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SearchQuality
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Discover: what's out there, from a film database rather than an extension. With a TMDB key (Settings → Metadata &
 * integrations) TMDB's lists (trending, popular, top rated, in cinemas, on Netflix…) and genres; without one, IMDb's
 * charts through Cinemeta's public catalogue (no key, no add-on needed). Opening a title searches every extension for
 * it, as typing its name in Search would.
 */
object Discover {
    /** A title from the database: shown as a poster; [url] is only a key ("discover:…"), it opens a search. */
    class Title(
        override val name: String, override val url: String, override var type: TvType?, override var posterUrl: String?,
        override var score: Score?, val year: Int?, val overview: String?,
        /** What opening it searches for, when [name] has more in it ("Tracker · S4 E1" searches "Tracker"). */
        val searchName: String? = null,
    ) : SearchResponse {
        override val apiName: String = "Discover"
        override var posterHeaders: Map<String, String>? = null
        override var id: Int? = null
        override var quality: SearchQuality? = null
    }

    /** [genre]: what "See all" opens (a genre's id, or a service). */
    data class Row(val title: String, val items: List<Title>, val genre: String? = null)
    enum class Sort(val label: String) { POPULAR("Popular"), TOP("Top rated"), NEW("Newest") }

    /** Streaming services (TMDB's watch providers): name to id; a [page] "genre" of "service:8" is Netflix. */
    val services = listOf("Netflix" to "8", "Prime Video" to "9", "Disney+" to "337", "Apple TV+" to "350", "Max" to "1899", "Hulu" to "15")
    const val SERVICE = "service:"
    private val region: String get() = java.util.Locale.getDefault().country.ifBlank { "US" }

    val fromTmdb: Boolean get() = Metadata.hasTmdb
    val source: String get() = if (fromTmdb) "TMDB" else "IMDb (Cinemeta)"
    val sorts: List<Sort> get() = if (fromTmdb) Sort.entries else listOf(Sort.POPULAR, Sort.TOP)

    private val memory = HashMap<String, Pair<Long, List<Title>>>()

    /** The genres to choose from: (id, name). */
    suspend fun genres(series: Boolean): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        if (fromTmdb) runCatching {
            val a = Metadata.tmdbGet("/genre/${if (series) "tv" else "movie"}/list")?.optJSONArray("genres") ?: return@runCatching null
            (0 until a.length()).map { a.getJSONObject(it) }.map { it.optInt("id").toString() to it.optString("name") }
        }.getOrNull().orEmpty().ifEmpty { cinemetaGenres(series).map { it to it } }
        else cinemetaGenres(series).map { it to it }
    }

    private fun cinemetaGenres(series: Boolean) = listOf("Action", "Adventure", "Animation", "Biography", "Comedy", "Crime", "Documentary",
        "Drama", "Family", "Fantasy", "History", "Horror", "Mystery", "Romance", "Sci-Fi", "Sport", "Thriller", "War", "Western") +
        (if (series) listOf("Reality-TV", "Talk-Show", "Game-Show") else emptyList())

    /** The front page: the lists, then a row for each of the main genres. */
    suspend fun rows(series: Boolean): List<Row> = withContext(Dispatchers.IO) {
        val kind = if (series) "tv" else "movie"
        val lists: List<Pair<String, suspend () -> List<Title>>> = if (fromTmdb) buildList {
            add("Trending this week" to { tmdbList("/trending/$kind/week", emptyMap(), series) })
            add("Popular" to { tmdbList("/$kind/popular", emptyMap(), series) })
            add("Top rated" to { tmdbList("/$kind/top_rated", emptyMap(), series) })
            if (series) {
                add("Airing today" to { tmdbList("/tv/airing_today", emptyMap(), true) })
                add("On TV this week" to { tmdbList("/tv/on_the_air", emptyMap(), true) })
            } else {
                add("In cinemas" to { tmdbList("/movie/now_playing", mapOf("region" to region), false) })
                add("Coming soon" to { tmdbList("/movie/upcoming", mapOf("region" to region), false) })
            }
            services.forEach { (name, id) -> add("On $name" to { page(series, SERVICE + id, Sort.POPULAR, 1) }) }
        } else buildList {
            add("Popular" to { cinemeta(series, "top", null, 0) })
            add("Top rated" to { cinemeta(series, "imdbRating", null, 0) })
            add("New this year" to { cinemeta(series, "year", java.time.Year.now().value.toString(), 0) })
        }
        val main = if (series) listOf("Action & Adventure", "Comedy", "Crime", "Drama", "Animation", "Sci-Fi & Fantasy", "Mystery", "Documentary", "Reality-TV")
            else listOf("Action", "Comedy", "Horror", "Science Fiction", "Sci-Fi", "Thriller", "Romance", "Animation", "Family", "Documentary")
        val genreRows = genres(series).filter { (_, name) -> name in main }
        coroutineScope {
            val a = lists.map { (t, load) -> async { runCatching { Row(t, load(), genre = services.firstOrNull { "On ${it.first}" == t }?.let { SERVICE + it.second }) }.getOrNull() } }
            val b = genreRows.map { (id, t) -> async { runCatching { Row(t, page(series, id, Sort.POPULAR, 1), genre = id) }.getOrNull() } }
            (a + b).awaitAll().filterNotNull().filter { it.items.size >= 4 }
        }
    }

    /** One page of a genre (all genres when null), sorted. */
    suspend fun page(series: Boolean, genre: String?, sort: Sort, page: Int): List<Title> = withContext(Dispatchers.IO) {
        if (fromTmdb) {
            val kind = if (series) "tv" else "movie"
            val dateField = if (series) "first_air_date" else "primary_release_date"
            val params = buildMap {
                if (genre?.startsWith(SERVICE) == true) { put("with_watch_providers", genre.removePrefix(SERVICE)); put("watch_region", region) }
                else genre?.let { put("with_genres", it) }
                put("page", page.toString())
                when (sort) {
                    Sort.POPULAR -> put("sort_by", "popularity.desc")
                    Sort.TOP -> { put("sort_by", "vote_average.desc"); put("vote_count.gte", "300") }
                    Sort.NEW -> { put("sort_by", "$dateField.desc"); put("$dateField.lte", java.time.LocalDate.now().toString()); put("vote_count.gte", "20") }
                }
            }
            tmdbList("/discover/$kind", params, series)
        } else cinemeta(series, if (sort == Sort.TOP) "imdbRating" else "top", genre, (page - 1) * 100)
    }

    private fun tmdbList(path: String, params: Map<String, String>, series: Boolean): List<Title> = remembered("tmdb$path$params") {
        val a = Metadata.tmdbGet(path, params)?.optJSONArray("results") ?: return@remembered emptyList()
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { parseTmdb(it, series) }
    }

    /** TMDB: {"title"|"name", "poster_path", "release_date"|"first_air_date", "vote_average", "overview"}. */
    internal fun parseTmdb(o: JSONObject, series: Boolean): Title? {
        val name = o.optString("title").ifBlank { o.optString("name") }.takeIf { it.isNotBlank() } ?: return null
        val poster = Metadata.tmdbImage(o.optString("poster_path").takeIf { it.isNotBlank() && it != "null" }, "w342") ?: return null
        val tv = series || o.optString("media_type") == "tv"
        val year = (o.optString("release_date").ifBlank { o.optString("first_air_date") }).take(4).toIntOrNull()
        val vote = o.optDouble("vote_average", 0.0).takeIf { it > 0 && o.optInt("vote_count") >= 10 }
        return Title(name, "discover:${if (tv) "tv" else "movie"}:${o.optInt("id")}", if (tv) TvType.TvSeries else TvType.Movie, poster,
            vote?.let { Score.from(it, 10) }, year, o.optString("overview").ifBlank { null })
    }

    private suspend fun cinemeta(series: Boolean, catalog: String, genre: String?, skip: Int): List<Title> {
        val type = if (series) "series" else "movie"
        val extra = listOfNotNull(genre?.let { "genre=" + URLEncoder.encode(it, "UTF-8").replace("+", "%20") }, skip.takeIf { it > 0 }?.let { "skip=$it" })
        val url = "https://v3-cinemeta.strem.io/catalog/$type/$catalog" + (if (extra.isEmpty()) "" else "/" + extra.joinToString("&")) + ".json"
        memory[url]?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000 }?.let { return it.second }
        val list = parseCinemeta(app.get(url, timeout = 20).text, series)
        if (list.isNotEmpty()) synchronized(memory) { memory[url] = System.currentTimeMillis() to list }
        return list
    }

    /** Cinemeta: {"metas":[{"id":"tt…","name","poster","releaseInfo","imdbRating","description"}]}. */
    internal fun parseCinemeta(text: String, series: Boolean): List<Title> {
        val a = JSONObject(text).optJSONArray("metas") ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
            val name = o.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val imdb = o.optString("id")
            val poster = o.optString("poster").ifBlank { if (imdb.startsWith("tt")) "https://images.metahub.space/poster/medium/$imdb/img" else "" }.ifBlank { null }
            Title(name, "discover:$imdb", if (series) TvType.TvSeries else TvType.Movie, poster,
                o.optString("imdbRating").toDoubleOrNull()?.let { Score.from(it, 10) }, o.optString("releaseInfo").take(4).toIntOrNull(),
                o.optString("description").ifBlank { null })
        }
    }

    private fun remembered(key: String, load: () -> List<Title>): List<Title> {
        synchronized(memory) { memory[key] }?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000 }?.let { return it.second }
        val list = load()
        if (list.isNotEmpty()) synchronized(memory) { memory[key] = System.currentTimeMillis() to list }
        return list
    }
}
