package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.newHomePageResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Your lists as sources in Home's extension picker, like an extension: pick "WeTrakr" or "MDBList" and Home shows
 * only their rows. They list titles, they don't play them: opening one searches every extension for it.
 */
object ListSources {
    private val weTrakr by lazy { WeTrakrApi() }
    private val mdbList by lazy { MdbListApi() }
    private val discover by lazy { DiscoverApi() }
    private val local by lazy { LocalApi() }
    private val cloud by lazy { CloudApi() }

    /** The ones you've set up: WeTrakr once connected, MDBList once a list or key is added. */
    fun apis(): List<MainAPI> = listOfNotNull(
        weTrakr.takeIf { runCatching { WeTrakr.available && WeTrakr.connected }.getOrDefault(false) },
        mdbList.takeIf { Settings.mdblistKey.isNotBlank() || Settings.mdblistLinks.any { it.isNotBlank() } },
        // Not in the extension picker (no Home of its own): it opens Discover's and the lists' titles.
        discover,
        // My list → Local files: this device's videos.
        local,
        // The debrid account's own files (Cloud library), while signed in.
        cloud.takeIf { Debrid.active },
    )

    /** A title from a list: its name (and episode), poster by IMDb id. */
    internal fun title(name: String, imdb: String?, series: Boolean, year: Int? = null, label: String? = null, poster: String? = null) =
        Discover.Title(if (label != null) "$name · $label" else name, "list:${imdb ?: name}", if (series) TvType.TvSeries else TvType.Movie,
            poster ?: imdb?.let { "https://images.metahub.space/poster/medium/$it/img" }, null, year, null, searchName = name)
}

/**
 * WeTrakr, from your history: Up next (shows watched in the last 30 days, with their next episode), Haven't finished
 * (shows with episodes left that you haven't watched for longer), Up to date and Recently watched movies. A show is
 * in one of the first three only, so no two rows repeat each other.
 */
class WeTrakrApi : MainAPI() {
    override var name = "WeTrakr"
    override var mainUrl = "https://wetrakr.com"
    override var lang = "en"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)
    override val mainPage = listOf(
        MainPageData("Up next", "upnext"), MainPageData("Haven't finished", "watching"),
        MainPageData("Up to date", "uptodate"), MainPageData("Recently watched movies", "movies"),
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        if (page > 1) return newHomePageResponse(request, emptyList(), false)
        val shows = Shows.load()
        val list: List<SearchResponse> = when (request.data) {
            "upnext" -> shows.filter { it.next != null && it.recent }.map { ListSources.title(it.name, it.imdb, true, label = "S${it.next!!.first} E${it.next.second}", poster = it.poster) }
            "watching" -> shows.filter { it.next != null && !it.recent }.map { ListSources.title(it.name, it.imdb, true, label = "S${it.next!!.first} E${it.next.second}", poster = it.poster) }
            "uptodate" -> shows.filter { it.next == null }.map { ListSources.title(it.name, it.imdb, true, poster = it.poster) }
            else -> WeTrakrSync.recent("recent_movies").let { o ->
                o.keys().asSequence().map { o.getJSONObject(it) }.sortedByDescending { it.optString("at") }.take(30).toList()
            }.mapNotNull { m -> m.optString("imdb").takeIf { it.startsWith("tt") }?.let { ListSources.title(m.optString("title").ifBlank { it }, it, false) } }
        }
        return newHomePageResponse(request, list, false)
    }

    override suspend fun load(url: String): LoadResponse? = null
    override suspend fun search(query: String): List<SearchResponse> = emptyList()

    /** Each show you've been watching (newest first) with its next aired episode, from Cinemeta's episode list. */
    private object Shows {
        /** [recent]: watched in the last 30 days (Up next); otherwise, with episodes left, it's in Haven't finished. */
        data class Show(val name: String, val imdb: String, val poster: String?, val next: Pair<Int, Int>?, val recent: Boolean)
        private var cache: Pair<Long, List<Show>>? = null

        suspend fun load(): List<Show> = withContext(Dispatchers.IO) {
            cache?.takeIf { System.currentTimeMillis() - it.first < 10 * 60_000 }?.let { return@withContext it.second }
            // Connected before this version: the history was read without what these rows need, so read it all once.
            if (WeTrakrSync.recent("recent_shows").length() == 0) runCatching { WeTrakrSync.pull(force = true, full = true) }
            val recent = WeTrakrSync.recent("recent_shows").let { o -> o.keys().asSequence().map { o.getJSONObject(it) }.toList() }
                .sortedByDescending { it.optString("at") }.take(40)
            val shows = coroutineScope {
                recent.map { r -> async { runCatching { show(r) }.getOrNull() } }.awaitAll().filterNotNull()
            }
            if (shows.isNotEmpty()) cache = System.currentTimeMillis() to shows
            shows
        }

        private suspend fun show(r: JSONObject): Show? {
            val imdb = r.optString("imdb").takeIf { it.startsWith("tt") }
                ?: r.optInt("tmdb").takeIf { it > 0 && Metadata.hasTmdb }?.let { Metadata.tmdbGet("/tv/$it/external_ids")?.optString("imdb_id")?.takeIf { s -> s.startsWith("tt") } }
                ?: return null
            val meta = JSONObject(app.get("https://v3-cinemeta.strem.io/meta/series/$imdb.json", timeout = 20).text).optJSONObject("meta") ?: return null
            val next = nextEpisode(meta, r.optInt("s"), r.optInt("n"), java.time.Instant.now().toString())
            val at = r.optString("at")
            val recent = at.isBlank() || at >= java.time.Instant.now().minus(java.time.Duration.ofDays(30)).toString()
            return Show(meta.optString("name").ifBlank { r.optString("title") }.ifBlank { imdb }, imdb, meta.optString("poster").ifBlank { null }, next, recent)
        }
    }

    companion object {
        /** The first episode after season [s] episode [n] that has aired by [now] (specials skipped); null when caught up. */
        internal fun nextEpisode(meta: JSONObject, s: Int, n: Int, now: String): Pair<Int, Int>? {
            val v = meta.optJSONArray("videos") ?: return null
            return (0 until v.length()).mapNotNull { v.optJSONObject(it) }
                .map { Triple(it.optInt("season"), it.optInt("episode", it.optInt("number")), it.optString("released")) }
                .filter { (se, ep, rel) -> se > 0 && ep > 0 && rel.isNotBlank() && rel <= now && (se > s || (se == s && ep > n)) }
                .minWithOrNull(compareBy({ it.first }, { it.second }))?.let { it.first to it.second }
        }
    }
}

/** MDBList: a row for each of your lists (Settings → Metadata & integrations → MDBList). */
class MdbListApi : MainAPI() {
    override var name = "MDBList"
    override var mainUrl = "https://mdblist.com"
    override var lang = "en"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)
    // The lists' names are known once loaded: one section that holds every list's row.
    override val mainPage = listOf(MainPageData("Your lists", "all"))

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        if (page > 1) return newHomePageResponse(request, emptyList(), false)
        val rows = MdbList.rows()
        @Suppress("DEPRECATION_ERROR")
        return HomePageResponse(rows.map { com.lagradost.cloudstream3.HomePageList(it.title, it.items) }, hasNext = false)
    }

    override suspend fun load(url: String): LoadResponse? = null
    override suspend fun search(query: String): List<SearchResponse> = emptyList()
}
