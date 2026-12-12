package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.LoadResponse.Companion.getAniListId
import com.lagradost.cloudstream3.LoadResponse.Companion.getMalId
import com.lagradost.cloudstream3.LoadResponse.Companion.getImdbId
import com.lagradost.cloudstream3.LoadResponse.Companion.getTMDbId
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Intro, recap and credits times for anime episodes from AniSkip (api.aniskip.com, a free community
 * database keyed by MyAnimeList id). The id comes from the extension, else from AniList by title.
 * Used by the player's "Skip intro" button and to start the next-episode countdown at the credits.
 */
object SkipTimes {
    enum class Kind(val label: String) { INTRO("Skip intro"), RECAP("Skip recap"), CREDITS("Skip credits") }

    /** Milliseconds from the start of the episode. */
    data class Segment(val kind: Kind, val start: Long, val end: Long)

    private val base get() = System.getProperty("cs.aniskip") ?: "https://api.aniskip.com"
    private val cache = mutableMapOf<String, List<Segment>>()

    private val animeTypes = setOf(TvType.Anime, TvType.OVA, TvType.AnimeMovie)

    /**
     * Whether this title is anime. Many extensions (MovieBox, Cinemeta, dubbed-anime sites) list anime as an ordinary
     * series, so the type alone missed them: an anime id from the extension, an anime-only extension or an "Anime"
     * tag also count.
     */
    fun applies(r: LoadResponse): Boolean {
        if (r.type in animeTypes) return true
        if (r.getMalId() != null || r.getAniListId() != null) return true
        val api = runCatching { Engine.provider(r.apiName) }.getOrNull()
        if (api != null && api.supportedTypes.isNotEmpty() && api.supportedTypes.all { it in animeTypes }) return true
        return r.tags.orEmpty().any { it.trim().equals("anime", true) || it.trim().equals("animes", true) }
    }

    /**
     * Skip times for what's playing: AniSkip for anime, then TheIntroDB (theintrodb.org: films and TV shows, by their
     * TMDB or IMDb id, from the extension or found by title).
     */
    suspend fun forEpisode(r: LoadResponse, season: Int?, episode: Int?, durationMs: Long): List<Segment> {
        val anime = if (applies(r)) aniSkip(r, episode, durationMs) else emptyList()
        return anime.ifEmpty { introDb(r, season, episode, durationMs) }
    }

    private val introBase get() = System.getProperty("cs.introdb") ?: "https://api.theintrodb.org/v4"

    private suspend fun introDb(r: LoadResponse, season: Int?, episode: Int?, durationMs: Long): List<Segment> = withContext(Dispatchers.IO) {
        val movie = r is com.lagradost.cloudstream3.MovieLoadResponse || r.type == TvType.Movie || r.type == TvType.AnimeMovie
        if (!movie && episode == null) return@withContext emptyList()
        var tmdb = r.getTMDbId()?.toIntOrNull()
        var imdb = r.getImdbId()?.takeIf { it.startsWith("tt") }
        if (tmdb == null && imdb == null) {
            val info = runCatching { Metadata.details(r) }.getOrNull()
            tmdb = info?.tmdbId; imdb = info?.imdbId
        }
        val id = tmdb?.let { "tmdb_id=$it" } ?: imdb?.let { "imdb_id=$it" }
            ?: run { android.util.Log.i("skip", "${r.name}: no TMDB or IMDb id, no skip times"); return@withContext emptyList() }
        val key = "introdb:$id:${if (movie) "" else "${season ?: 1}:$episode"}"
        synchronized(cache) { cache[key] }?.let { return@withContext it }
        val url = "$introBase/media?$id" + (if (movie) "" else "&season=${season ?: 1}&episode=$episode") +
            (if (durationMs > 0) "&duration_ms=$durationMs" else "")
        val segments = runCatching {
            parseIntroDb(app.get(url, headers = mapOf("Accept" to "application/json"), timeout = 10).text, durationMs)
        }.getOrDefault(emptyList())
        android.util.Log.i("skip", "${r.name} ($id) ${if (movie) "" else "S${season ?: 1}E$episode"}: " +
            if (segments.isEmpty()) "no skip times on TheIntroDB yet" else segments.joinToString { "${it.kind.label} ${it.start / 1000}-${it.end / 1000}s" })
        synchronized(cache) { cache[key] = segments }
        segments
    }

    /** TheIntroDB's answer: {"intro":[{"start_ms":…,"end_ms":…}],"recap":[…],"credits":[…]}; a missing start is 0, a missing end the end. */
    internal fun parseIntroDb(text: String, durationMs: Long): List<Segment> {
        val json = JSONObject(text)
        return listOf("intro" to Kind.INTRO, "recap" to Kind.RECAP, "credits" to Kind.CREDITS).flatMap { (name, kind) ->
            val list = json.optJSONArray(name) ?: return@flatMap emptyList()
            (0 until list.length()).mapNotNull { list.optJSONObject(it) }.mapNotNull { o ->
                val start = if (o.isNull("start_ms")) 0L else o.optLong("start_ms", -1)
                val end = if (o.isNull("end_ms")) durationMs else o.optLong("end_ms", -1)
                if (start < 0 || end <= start) null else Segment(kind, start, end)
            }
        }.sortedBy { it.start }
    }

    private suspend fun aniSkip(r: LoadResponse, episode: Int?, durationMs: Long): List<Segment> = withContext(Dispatchers.IO) {
        val mal = r.getMalId()?.toIntOrNull()
            ?: r.getAniListId()?.toIntOrNull()?.let { id -> runCatching { Metadata.anilistMalId(id) }.getOrNull() }
            ?: runCatching { Metadata.anilistMedia(Metadata.cleanTitle(r.name).first)?.optInt("idMal")?.takeIf { it > 0 } }.getOrNull()
            ?: run { android.util.Log.i("skip", "${r.name}: no MyAnimeList id found, no skip times"); return@withContext emptyList() }
        val ep = episode ?: 1
        val key = "$mal:$ep"
        synchronized(cache) { cache[key] }?.let { return@withContext it }
        val length = if (durationMs > 0) durationMs / 1000 else 0
        val url = "$base/v2/skip-times/$mal/$ep?types=op&types=ed&types=mixed-op&types=mixed-ed&types=recap&episodeLength=$length"
        val segments = runCatching {
            val json = JSONObject(app.get(url, timeout = 10).text)
            val results = json.optJSONArray("results") ?: return@runCatching emptyList()
            (0 until results.length()).mapNotNull { results.optJSONObject(it) }.mapNotNull { o ->
                val kind = when (o.optString("skipType")) {
                    "op", "mixed-op" -> Kind.INTRO
                    "ed", "mixed-ed" -> Kind.CREDITS
                    "recap" -> Kind.RECAP
                    else -> return@mapNotNull null
                }
                val i = o.optJSONObject("interval") ?: return@mapNotNull null
                Segment(kind, (i.optDouble("startTime") * 1000).toLong(), (i.optDouble("endTime") * 1000).toLong())
            }.filter { it.end > it.start }.sortedBy { it.start }
        }.getOrDefault(emptyList())
        android.util.Log.i("skip", "${r.name} (MAL $mal) episode $ep: " + if (segments.isEmpty()) "no skip times on AniSkip yet" else segments.joinToString { "${it.kind.label} ${it.start / 1000}-${it.end / 1000}s" })
        synchronized(cache) { cache[key] = segments }
        segments
    }
}
