package io.github.sherazi5110.cloudstream

import android.content.ContentUris
import android.provider.MediaStore
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchQuality
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The videos on this device as a little library of their own: shows (files named "Show S01E02", "Show 1x02", or in
 * "Season 1" folders) with their seasons and episodes, and films, each with a poster from TMDB when there's a key.
 */
object LocalLibrary {
    data class Video(val uri: String, val name: String, val folder: String, val durationMs: Long, val size: Long, val added: Long)
    data class Episode(val video: Video, val season: Int, val episode: Int)
    data class Title(val key: String, val name: String, val year: Int?, val series: Boolean, val episodes: List<Episode>, val movie: Video?, val added: Long)

    /** Not on TVs, nor in the 32-bit (armeabi-v7a) APK, which TVs use. */
    val available: Boolean get() = !App.isTv && android.os.Build.VERSION.SDK_INT >= 23 && android.os.Process.is64Bit()

    @Volatile var titles: List<Title> = emptyList()
        private set
    @Volatile var scanned = false
        private set

    /** Reads the device's videos (MediaStore) and groups them. Needs the video permission. */
    suspend fun scan(): List<Title> = withContext(Dispatchers.IO) {
        val videos = mutableListOf<Video>()
        val cols = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.DURATION, MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DATE_ADDED)
        runCatching {
            App.context.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cols, null, null, null)?.use { c ->
                val id = c.getColumnIndexOrThrow(cols[0]); val name = c.getColumnIndexOrThrow(cols[1]); val data = c.getColumnIndex(cols[2])
                val dur = c.getColumnIndex(cols[3]); val size = c.getColumnIndex(cols[4]); val added = c.getColumnIndex(cols[5])
                while (c.moveToNext()) {
                    val durationMs = if (dur >= 0) c.getLong(dur) else 0L
                    // Clips (under 3 minutes: phone videos, WhatsApp) aren't films or episodes.
                    if (durationMs in 1 until 180_000) continue
                    val path = if (data >= 0) c.getString(data).orEmpty() else ""
                    videos += Video(ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(id)).toString(),
                        c.getString(name).orEmpty(), path.substringBeforeLast('/', ""), durationMs, if (size >= 0) c.getLong(size) else 0L,
                        if (added >= 0) c.getLong(added) * 1000 else 0L)
                }
            }
        }
        group(videos).also { titles = it; scanned = true }
    }

    private val sxe = Regex("(?i)\\bs(\\d{1,2})[ ._-]*e(\\d{1,3})\\b")
    private val nxn = Regex("(?i)\\b(\\d{1,2})x(\\d{1,3})\\b")
    private val epOnly = Regex("(?i)\\b(?:e|ep|episode)[ ._-]*(\\d{1,3})\\b")
    private val seasonDir = Regex("(?i)^(?:season|s)[ ._-]*(\\d{1,2})$")
    private val junk = Regex("(?i)\\b(2160p|1080p|720p|480p|4k|uhd|hdr|web[- .]?dl|webrip|bluray|brrip|hdrip|dvdrip|x264|x265|h\\.?264|h\\.?265|hevc|aac|ddp?5\\.?1|atmos|10bit|proper|repack|extended|yts|rarbg|esub|dual audio|hindi|english)\\b.*$")

    /** "The.Office.S02E03.720p.mkv" → "The Office". */
    internal fun clean(s: String): String = s.substringBeforeLast('.').replace(Regex("[._]+"), " ")
        .replace(Regex("\\[[^\\]]*]|\\([^)]*\\)"), " ").replace(junk, "").replace(Regex("\\s+"), " ").trim(' ', '-')

    internal fun yearOf(s: String): Int? = Regex("\\b(19[3-9]\\d|20[0-4]\\d)\\b").find(s)?.value?.toIntOrNull()

    internal fun group(videos: List<Video>): List<Title> {
        val shows = linkedMapOf<String, MutableList<Episode>>()
        val showNames = mutableMapOf<String, String>()
        val movies = mutableListOf<Video>()
        for (v in videos) {
            // Dots and underscores read as spaces ("the_office_s01e05": "_" counts as a letter for \b).
            val file = v.name.replace(Regex("[._]"), " ")
            val folders = v.folder.split('/').filter { it.isNotBlank() }
            val parent = folders.lastOrNull().orEmpty()
            val inSeasonDir = seasonDir.find(parent.trim())
            val m = sxe.find(file) ?: nxn.find(file)
            val (season, episode, showPart) = when {
                m != null -> Triple(m.groupValues[1].toInt(), m.groupValues[2].toInt(), file.substring(0, m.range.first))
                inSeasonDir != null -> epOnly.find(file)?.let { Triple(inSeasonDir.groupValues[1].toInt(), it.groupValues[1].toInt(), "") }
                    ?: Triple(-1, -1, "")
                else -> Triple(-1, -1, "")
            }
            if (season < 0) { movies += v; continue }
            // The show's name: from the file name, else the folder (above "Season 1").
            val name = clean(showPart).ifBlank { clean((if (inSeasonDir != null) folders.getOrNull(folders.size - 2) else parent).orEmpty() + ".x") }
                .ifBlank { "Videos" }
            val key = name.lowercase().replace(Regex("[^a-z0-9]"), "")
            showNames.putIfAbsent(key, name)
            shows.getOrPut(key) { mutableListOf() } += Episode(v, season, episode)
        }
        val showTitles = shows.map { (key, eps) ->
            val sorted = eps.distinctBy { it.season to it.episode }.sortedWith(compareBy({ it.season }, { it.episode }))
            Title("show:$key", showNames[key]!!, null, true, sorted, null, eps.maxOf { it.video.added })
        }
        val movieTitles = movies.map { v ->
            // "Inception 2010" → "Inception" (the year is kept apart).
            val name = clean(v.name).let { n -> n.replace(Regex("\\s*\\b(19[3-9]\\d|20[0-4]\\d)\\b.*$"), "").ifBlank { n } }.ifBlank { v.name }
            Title("movie:" + v.uri.substringAfterLast('/'), name, yearOf(v.name), false, emptyList(), v, v.added)
        }
        return (showTitles + movieTitles).sortedByDescending { it.added }
    }

    fun find(key: String): Title? = titles.firstOrNull { it.key == key }

    // ---------------------------------------------------------------- posters

    private val prefs by lazy { App.context.getSharedPreferences("local_library", 0) }

    /**
     * What TMDB knows about a title (name, plot, year, genres, rating, episode names and plots), saved on the phone
     * with its poster and backdrop as files: found once, then shown without the internet. Null without a TMDB key
     * or a match (also remembered, until "Scan again").
     */
    data class Info(val tmdbId: Int, val name: String?, val plot: String?, val year: Int?, val genres: List<String>, val rating: Double?,
                    val poster: String?, val backdrop: String?, val episodes: Map<String, JSONObject>)

    private val metaDir by lazy { java.io.File(App.context.filesDir, "local_library").apply { mkdirs() } }
    private fun fileFor(t: Title, ext: String) = java.io.File(metaDir, t.key.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120) + ext)
    private val infoLocks = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()

    suspend fun info(t: Title): Info? = withContext(Dispatchers.IO) {
        infoLocks.getOrPut(t.key) { kotlinx.coroutines.sync.Mutex() }.lock()
        try {
            val saved = fileFor(t, ".json")
            if (saved.isFile) return@withContext runCatching { read(JSONObject(saved.readText())) }.getOrNull()
            if (!Metadata.hasTmdb) return@withContext null
            val kind = if (t.series) "tv" else "movie"
            val params = buildMap { put("query", t.name); t.year?.let { put(if (t.series) "first_air_date_year" else "year", it.toString()) } }
            // No answer (offline, a timeout, a refused key, a busy server) isn't "not on TMDB": nothing is saved, so
            // it's looked up again next time instead of staying without a poster until "Scan again".
            val answer = runCatching { Metadata.tmdbGet("/search/$kind", params) }.getOrNull() ?: return@withContext null
            val hit = answer.optJSONArray("results")?.optJSONObject(0)
            val id = hit?.optInt("id") ?: 0
            if (id <= 0) { saved.writeText("{}"); return@withContext null }
            val full: JSONObject = Metadata.tmdbGet("/$kind/$id") ?: hit!!
            fun save(path: String?, size: String, ext: String): String? {
                val url = path?.takeIf { it.isNotBlank() && it != "null" }?.let { Metadata.tmdbImage(it, size) } ?: return null
                return runCatching {
                    val f = fileFor(t, ext)
                    val req = okhttp3.Request.Builder().url(url).build()
                    com.lagradost.cloudstream3.app.baseClient.newCall(req).execute().use { r -> if (!r.isSuccessful) return null; f.writeBytes(r.body.bytes()) }
                    android.net.Uri.fromFile(f).toString()
                }.getOrNull() ?: url
            }
            val o = JSONObject().put("tmdb", id)
                .put("name", full.optString("title").ifBlank { full.optString("name") })
                .put("plot", full.optString("overview"))
                .put("year", (full.optString("release_date").ifBlank { full.optString("first_air_date") }).take(4).toIntOrNull() ?: 0)
                .put("rating", full.optDouble("vote_average", 0.0))
                .put("genres", org.json.JSONArray((0 until (full.optJSONArray("genres")?.length() ?: 0)).mapNotNull { full.optJSONArray("genres")?.optJSONObject(it)?.optString("name") }))
                .put("poster", save(full.optString("poster_path"), "w342", ".poster.jpg") ?: "")
                .put("backdrop", save(full.optString("backdrop_path"), "w1280", ".backdrop.jpg") ?: "")
            // A show's episode names, plots and pictures, for the seasons on the phone.
            if (t.series) {
                val eps = JSONObject()
                t.episodes.map { it.season }.distinct().forEach { n ->
                    val season = runCatching { Metadata.tmdbGet("/tv/$id/season/$n") }.getOrNull()
                    val list = season?.optJSONArray("episodes") ?: return@forEach
                    for (i in 0 until list.length()) {
                        val e = list.optJSONObject(i) ?: continue
                        eps.put("$n|${e.optInt("episode_number")}", JSONObject().put("name", e.optString("name"))
                            .put("plot", e.optString("overview"))
                            .put("still", e.optString("still_path").takeIf { it.isNotBlank() && it != "null" }?.let { Metadata.tmdbImage(it, "w300") } ?: ""))
                    }
                }
                o.put("episodes", eps)
            }
            saved.writeText(o.toString())
            read(o)
        } finally { infoLocks[t.key]?.unlock() }
    }

    private fun read(o: JSONObject): Info? {
        val id = o.optInt("tmdb"); if (id <= 0) return null
        val eps = o.optJSONObject("episodes")?.let { e -> e.keys().asSequence().associateWith { e.getJSONObject(it) } }.orEmpty()
        val genres = o.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        return Info(id, o.optString("name").ifBlank { null }, o.optString("plot").ifBlank { null }, o.optInt("year").takeIf { it > 0 },
            genres, o.optDouble("rating", 0.0).takeIf { it > 0 }, o.optString("poster").ifBlank { null }, o.optString("backdrop").ifBlank { null }, eps)
    }

    /** The saved poster (a file on the phone once found). */
    suspend fun poster(t: Title): String? = info(t)?.poster

    /** "Scan again" also looks titles up again that weren't found (a new TMDB key, a renamed file). */
    fun forgetMisses() { metaDir.listFiles { f -> f.name.endsWith(".json") && f.length() <= 2 }?.forEach { it.delete() } }

    /** A title as a poster for the screens (opens with [LocalApi]). */
    fun card(t: Title, poster: String?): SearchResponse = Card(t.name, "local:${t.key}", if (t.series) TvType.TvSeries else TvType.Movie, poster, t.year)

    class Card(override val name: String, override val url: String, override var type: TvType?, override var posterUrl: String?, val year: Int?) : SearchResponse {
        override val apiName: String = LocalApi.NAME
        override var posterHeaders: Map<String, String>? = null
        override var id: Int? = null
        override var quality: SearchQuality? = null
        override var score: Score? = null
    }
}

/** Plays the device's own videos (Local files): title pages from [LocalLibrary], the file itself as the source. */
class LocalApi : MainAPI() {
    override var name = NAME
    override var mainUrl = "local://"
    override var lang = "en"
    override val hasMainPage = false
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null
    override suspend fun search(query: String): List<SearchResponse> = emptyList()

    override suspend fun load(url: String): LoadResponse? {
        if (!LocalLibrary.scanned) LocalLibrary.scan()
        val t = LocalLibrary.find(url.removePrefix("local:")) ?: return null
        // Everything shown here comes from the phone once saved (works offline).
        val info = runCatching { LocalLibrary.info(t) }.getOrNull()
        val title = info?.name ?: t.name
        fun LoadResponse.fill() {
            posterUrl = info?.poster; backgroundPosterUrl = info?.backdrop; plot = info?.plot; year = info?.year ?: t.year
            tags = info?.genres; score = info?.rating?.let { com.lagradost.cloudstream3.Score.from(it, 10) }
        }
        return if (!t.series) newMovieLoadResponse(title, url, TvType.Movie, data(t.movie!!)) { fill() }
        else newTvSeriesLoadResponse(title, url, TvType.TvSeries, t.episodes.map { e ->
            val about = info?.episodes?.get("${e.season}|${e.episode}")
            newEpisode(data(e.video)) {
                season = e.season; episode = e.episode
                name = about?.optString("name")?.ifBlank { null } ?: LocalLibrary.clean(e.video.name)
                description = about?.optString("plot")?.ifBlank { null }
                posterUrl = about?.optString("still")?.ifBlank { null }
            }
        }) { fill() }
    }

    private fun data(v: LocalLibrary.Video) = JSONObject().put("uri", v.uri).put("name", v.name).toString()

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val o = runCatching { JSONObject(data) }.getOrNull() ?: return false
        callback(newExtractorLink(SOURCE, "This device", o.getString("uri"), ExtractorLinkType.VIDEO) {
            quality = com.lagradost.cloudstream3.utils.Qualities.Unknown.value
        })
        return true
    }

    companion object {
        const val NAME = "Local files"
        const val SOURCE = "Local file"
    }
}
