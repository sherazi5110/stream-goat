package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import com.lagradost.cloudstream3.LoadResponse.Companion.addImdbId
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Titles from Discover (and WeTrakr/MDBList lists): their own page (artwork, plot, cast, seasons and episodes, from
 * Cinemeta by IMDb id), and their sources from every installed extension: each one is searched for the title (same
 * name, year and type), the same episode is found there, and its sources are gathered, grouped by extension.
 */
class DiscoverApi : MainAPI() {
    override var name = NAME
    override var mainUrl = "https://www.imdb.com"
    override var lang = "en"
    override val hasMainPage = false
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)
    // Searching every extension takes longer than one site.
    override val loadLinksTimeoutMs: Long = 90_000

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null
    override suspend fun search(query: String): List<SearchResponse> = emptyList()

    override suspend fun load(url: String): LoadResponse? = withContext(Dispatchers.IO) {
        val (imdb, seriesHint) = imdbOf(url) ?: return@withContext null
        val (meta, series) = cinemeta(imdb, seriesHint) ?: return@withContext null
        val title = meta.optString("name").ifBlank { return@withContext null }
        val year = meta.optString("releaseInfo").take(4).toIntOrNull() ?: meta.optString("year").take(4).toIntOrNull()
        val poster = meta.optString("poster").ifBlank { "https://images.metahub.space/poster/medium/$imdb/img" }
        val background = meta.optString("background").ifBlank { null }
        val genres = meta.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        val cast = meta.optJSONArray("cast")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        val rating = meta.optString("imdbRating").toDoubleOrNull()
        fun data(season: Int?, episode: Int?) = JSONObject().put("name", title).put("year", year ?: 0).put("imdb", imdb)
            .put("series", series).put("season", season ?: 0).put("episode", episode ?: 0).toString()
        if (!series) newMovieLoadResponse(title, url, TvType.Movie, data(null, null)) {
            posterUrl = poster; backgroundPosterUrl = background; plot = meta.optString("description").ifBlank { null }
            this.year = year; tags = genres; score = rating?.let { Score.from(it, 10) }
            addActors(cast); addImdbId(imdb)
        } else {
            val videos = meta.optJSONArray("videos")
            val episodes = (0 until (videos?.length() ?: 0)).mapNotNull { videos?.optJSONObject(it) }
                .filter { it.optInt("season") > 0 }
                .sortedWith(compareBy({ it.optInt("season") }, { it.optInt("episode", it.optInt("number")) }))
                .map { v ->
                    val s = v.optInt("season"); val e = v.optInt("episode", v.optInt("number"))
                    newEpisode(data(s, e)) {
                        name = v.optString("name").ifBlank { v.optString("title") }.ifBlank { null }
                        season = s; episode = e
                        posterUrl = v.optString("thumbnail").ifBlank { null }
                        description = v.optString("overview").ifBlank { v.optString("description") }.ifBlank { null }
                        runCatching { java.time.Instant.parse(v.optString("released")).toEpochMilli() }.getOrNull()?.let { date = it }
                    }
                }
            newTvSeriesLoadResponse(title, url, TvType.TvSeries, episodes) {
                posterUrl = poster; backgroundPosterUrl = background; plot = meta.optString("description").ifBlank { null }
                this.year = year; tags = genres; score = rating?.let { Score.from(it, 10) }
                addActors(cast); addImdbId(imdb)
            }
        }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val d = JSONObject(data)
        val want = Want(d.optString("name"), d.optInt("year").takeIf { it > 0 }, d.optBoolean("series"),
            d.optInt("season").takeIf { it > 0 }, d.optInt("episode").takeIf { it > 0 })
        var found = 0
        // A Stremio catalog among the extensions asks the Nuvio plugins too: each stream is listed once.
        val seen = ConcurrentHashMap.newKeySet<String>()
        coroutineScope {
            launch {
                runCatching {
                    val title = NuvioPlugins.Title(d.optString("imdb").takeIf { it.startsWith("tt") }, null, want.series, want.season, want.episode)
                    NuvioPlugins.links(title, subtitleCallback) { l -> if (seen.add(l.url)) { origin[l.url] = l.source; found++; callback(l) } }
                }
            }
            targets().forEach { other ->
                launch(Engine.dispatcher) {
                    withTimeoutOrNull(75_000) {
                        runCatching {
                            val p = find(other, want) ?: return@runCatching
                            Engine.links(other, p.data).collect { e ->
                                when (e) {
                                    is LinkEvent.Link -> if (seen.add(e.link.url)) { origin[e.link.url] = other.name; found++; callback(e.link) }
                                    is LinkEvent.Subtitle -> subtitleCallback(e.subtitle)
                                    else -> Unit
                                }
                                if (e is LinkEvent.Done) throw kotlinx.coroutines.CancellationException("done")
                            }
                        }
                    }
                }
            }
        }
        return found > 0
    }

    private data class Want(val name: String, val year: Int?, val series: Boolean, val season: Int?, val episode: Int?)

    /** The same title in [other] (name, then year within one and the type), and the same episode there. */
    private suspend fun find(other: MainAPI, want: Want): Playable? {
        val results = other.search(want.name, 1)?.items.orEmpty()
        val target = norm(want.name)
        val best = results.filter { norm(it.name) == target || norm(it.name).removePrefix("the") == target.removePrefix("the") }
            .filter { r -> val y = yearOf(r); want.year == null || y == null || kotlin.math.abs(y - want.year) <= 1 }
            .filter { r -> r.type == null || (r.type in setOf(TvType.Movie, TvType.AnimeMovie)) != want.series }
            .firstOrNull() ?: return null
        val loaded = Titles.load(other, best.url) ?: return null
        val list = Engine.playables(loaded)
        return if (!want.series) list.firstOrNull()
        else list.firstOrNull { it.episode == want.episode && (it.season ?: 1) == (want.season ?: 1) }
    }

    companion object {
        const val NAME = "Discover"

        /** Which extension each found source came from (the source list groups them by extension). */
        val origin = ConcurrentHashMap<String, String>()

        /** Every extension that can have films and shows (not lists, Live TV or this one). */
        fun targets(): List<MainAPI> = Engine.providers().filter {
            it !is DiscoverApi && it !is LocalApi && it !is WeTrakrApi && it !is MdbListApi &&
                !LiveTv.isTvType(it.supportedTypes.firstOrNull()?.name ?: "") &&
                // Adult-only extensions never have these films and shows, and some open a login window when searched.
                it.supportedTypes.any { t -> t != com.lagradost.cloudstream3.TvType.NSFW }
        }

        /** Whether a Discover/list title can open its own page (it has an IMDb or TMDB id). */
        fun canOpen(url: String): Boolean = Regex("^(discover|list):(tt\\d+|(tv|movie):\\d+)").containsMatchIn(url)

        /** IMDb id and whether it's a show (null: unknown) from "discover:tt…", "list:tt…" or "discover:tv:123". */
        internal suspend fun imdbOf(url: String): Pair<String, Boolean?>? {
            Regex("(tt\\d+)").find(url)?.let { return it.value to null }
            val m = Regex("discover:(tv|movie):(\\d+)").find(url) ?: return null
            val tv = m.groupValues[1] == "tv"
            val ids = Metadata.tmdbGet("/${m.groupValues[1]}/${m.groupValues[2]}/external_ids") ?: return null
            return ids.optString("imdb_id").takeIf { it.startsWith("tt") }?.let { it to tv }
        }

        /** Cinemeta's details of [imdb]: tries the hinted type first, then the other. */
        private suspend fun cinemeta(imdb: String, series: Boolean?): Pair<JSONObject, Boolean>? {
            for (s in listOfNotNull(series, series?.not()).ifEmpty { listOf(false, true) }) {
                val meta = runCatching {
                    JSONObject(app.get("https://v3-cinemeta.strem.io/meta/${if (s) "series" else "movie"}/$imdb.json", timeout = 20).text).optJSONObject("meta")
                }.getOrNull()
                if (meta != null && meta.optString("name").isNotBlank()) return meta to s
            }
            return null
        }

        private fun norm(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\(\\d{4}\\)|[^a-z0-9]"), "")

        private fun yearOf(r: SearchResponse): Int? = when (r) {
            is MovieSearchResponse -> r.year
            is TvSeriesSearchResponse -> r.year
            is AnimeSearchResponse -> r.year
            else -> null
        }
    }
}
