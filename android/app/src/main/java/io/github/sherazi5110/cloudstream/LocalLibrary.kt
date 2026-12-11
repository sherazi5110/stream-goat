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
        .replace(Regex("\\[[^]]*]|\\([^)]*\\)"), " ").replace(junk, "").replace(Regex("\\s+"), " ").trim(' ', '-')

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

    /** TMDB's poster (and id) for a title, remembered; null without a TMDB key or a match. */
    suspend fun poster(t: Title): String? = withContext(Dispatchers.IO) {
        prefs.getString("poster|${t.key}", null)?.let { return@withContext it.ifBlank { null } }
        if (!Metadata.hasTmdb) return@withContext null
        val r = runCatching {
            val params = buildMap { put("query", t.name); t.year?.let { put(if (t.series) "first_air_date_year" else "year", it.toString()) } }
            Metadata.tmdbGet(if (t.series) "/search/tv" else "/search/movie", params)?.optJSONArray("results")?.optJSONObject(0)
        }.getOrNull()
        val poster = r?.optString("poster_path")?.takeIf { it.isNotBlank() && it != "null" }?.let { Metadata.tmdbImage(it, "w342") }
        prefs.edit().putString("poster|${t.key}", poster.orEmpty()).apply()
        poster
    }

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
        val poster = LocalLibrary.poster(t)
        return if (!t.series) newMovieLoadResponse(t.name, url, TvType.Movie, data(t.movie!!)) { posterUrl = poster; year = t.year }
        else newTvSeriesLoadResponse(t.name, url, TvType.TvSeries, t.episodes.map { e ->
            newEpisode(data(e.video)) { season = e.season; episode = e.episode; name = LocalLibrary.clean(e.video.name) }
        }) { posterUrl = poster }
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
