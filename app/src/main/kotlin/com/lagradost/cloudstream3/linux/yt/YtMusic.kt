package com.lagradost.cloudstream3.linux.yt

import com.lagradost.cloudstream3.linux.Music
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * YouTube Music's own pages (music.youtube.com, as its website asks for them): Home with Quick picks and its shelves,
 * your library's playlists and a playlist's songs. Signed in to YouTube they're yours; otherwise, or when YouTube Music
 * refuses the sign-in, the signed-out pages are used.
 */
object YtMusic {
    data class Card(val title: String, val subtitle: String, val thumbnail: String?, val browseId: String?, val videoId: String?)
    data class Shelf(val title: String, val songs: List<Music.Track>, val cards: List<Card>)

    private const val ORIGIN = "https://music.youtube.com"
    /** Where the pages are asked for (tests: another address of the same service). */
    internal var api = ORIGIN
    private const val VERSION = "1.20251201.01.00"
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private fun browse(browseId: String): JSONObject = post("browse", JSONObject().put("browseId", browseId))

    /** A YouTube Music request ([endpoint]: browse, next…) with [fields] added to the client context: yours when signed in and accepted, else as nobody. */
    private fun post(endpoint: String, fields: JSONObject): JSONObject =
        tvAuthorization()?.let { call(endpoint, fields, it) } ?: call(endpoint, fields, null) ?: error("YouTube Music didn't answer")

    /** With [account] ("Bearer …") when it isn't null; null when there's no account, or YouTube Music refuses it. */
    private fun call(endpoint: String, fields: JSONObject, account: String?, needed: Boolean = false): JSONObject? {
        if (needed && account == null) return null
        val locale = java.util.Locale.getDefault()
        val body = fields
            .put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", VERSION)
                .put("hl", locale.language.ifBlank { "en" }).put("gl", locale.country.ifBlank { "US" }))).toString()
        val req = okhttp3.Request.Builder().url("$api/youtubei/v1/$endpoint?prettyPrint=false").post(body.toRequestBody("application/json".toMediaType()))
            .header("User-Agent", UA).header("Origin", ORIGIN).header("Referer", "$ORIGIN/")
            .header("X-Youtube-Client-Name", "67").header("X-Youtube-Client-Version", VERSION)
            .apply { if (account != null) header("Authorization", account) }.build()
        val answer = runCatching {
            com.lagradost.cloudstream3.app.baseClient.newCall(req).execute().use { r ->
                if (r.isSuccessful) JSONObject(r.body.string()) else { android.util.Log.w("music", "YouTube Music $endpoint: HTTP ${r.code}"); null }
            }
        }.onFailure { android.util.Log.w("music", "YouTube Music $endpoint: $it") }.getOrNull()
        if (account != null) android.util.Log.i("music", "YouTube Music $endpoint with your sign-in: ${if (answer != null) "accepted" else "refused"}")
        return answer
    }

    /** The YouTube tab's TV sign-in ("Bearer …"), kept by its engine; null when it has none. */
    private fun tvAuthorization(): String? = if (!Yt.signedIn) null else runCatching {
        val f = Class.forName("com.liskovsoft.googlecommon.common.helpers.RetrofitOkHttpHelper").getDeclaredField("authHeaders").apply { isAccessible = true }
        (f.get(null) as? Map<*, *>)?.entries?.firstOrNull { (it.key as? String).equals("Authorization", true) }?.value as? String
    }.getOrNull()?.takeIf { it.startsWith("Bearer ", true) }

    // ---------- reading YouTube Music's answers ----------

    private fun text(o: JSONObject?): String = o?.optJSONArray("runs")?.let { r -> (0 until r.length()).joinToString("") { r.getJSONObject(it).optString("text") } }
        ?: o?.optString("simpleText").orEmpty()

    private fun thumb(o: JSONObject?): String? {
        val list = o?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            ?: o?.optJSONObject("thumbnail")?.optJSONArray("thumbnails") ?: return null
        return list.optJSONObject(list.length() - 1)?.optString("url")?.takeIf { it.isNotBlank() }
    }

    /** Every object under [o] with key [key], in order. */
    private fun findAll(o: Any?, key: String, out: MutableList<JSONObject> = mutableListOf()): MutableList<JSONObject> {
        when (o) {
            is JSONObject -> o.keys().forEach { k -> val v = o.opt(k); if (k == key && v is JSONObject) out += v else findAll(v, key, out) }
            is JSONArray -> for (i in 0 until o.length()) findAll(o.opt(i), key, out)
        }
        return out
    }

    private fun seconds(s: String): Long = s.split(':').mapNotNull { it.trim().toLongOrNull() }.fold(0L) { a, b -> a * 60 + b }

    /** A song row (Quick picks, playlists). */
    private fun song(r: JSONObject): Music.Track? {
        val videoId = r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: findAll(r, "watchEndpoint").firstOrNull()?.optString("videoId")?.takeIf { it.isNotBlank() } ?: return null
        val cols = r.optJSONArray("flexColumns") ?: return null
        fun col(i: Int) = text(cols.optJSONObject(i)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text"))
        val title = col(0).ifBlank { return null }
        val byLine = col(1)
        val artist = byLine.split(" • ").firstOrNull { !Regex("""^\d[\d.,]*[KMB]? (plays|views)$""").matches(it.trim()) }?.trim().orEmpty()
        val time = r.optJSONArray("fixedColumns")?.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")?.optJSONObject("text")
            ?.let(::text).orEmpty().ifBlank { Regex("""\b\d{1,2}:\d{2}(:\d{2})?\b""").find(byLine)?.value.orEmpty() }
        return Music.Track("https://www.youtube.com/watch?v=$videoId", title, artist, thumb(r.optJSONObject("thumbnail")), seconds(time))
    }

    /** A square card (playlists, albums, mixes; sometimes a song). */
    private fun card(r: JSONObject): Card? {
        val title = text(r.optJSONObject("title")).ifBlank { return null }
        val nav = r.optJSONObject("navigationEndpoint")
        val browseId = nav?.optJSONObject("browseEndpoint")?.optString("browseId")?.takeIf { it.isNotBlank() }
        val videoId = nav?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
        // Songs only: podcasts aren't music.
        if ((browseId == null && videoId == null) || browseId?.startsWith("MPSP") == true) return null
        return Card(title, text(r.optJSONObject("subtitle")), thumb(r.optJSONObject("thumbnailRenderer")), browseId, videoId)
    }

    private fun shelves(page: JSONObject): List<Shelf> = findAll(page, "musicCarouselShelfRenderer").mapNotNull { s ->
        val title = text(s.optJSONObject("header")?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")?.optJSONObject("title")).trim()
        val items = s.optJSONArray("contents") ?: return@mapNotNull null
        val songs = mutableListOf<Music.Track>(); val cards = mutableListOf<Card>()
        for (i in 0 until items.length()) {
            val it = items.optJSONObject(i) ?: continue
            it.optJSONObject("musicResponsiveListItemRenderer")?.let(::song)?.let { t -> songs += t }
            it.optJSONObject("musicTwoRowItemRenderer")?.let(::card)?.let { c ->
                // A song shown as a card goes with the songs.
                if (c.videoId != null && c.browseId == null) songs += Music.Track("https://www.youtube.com/watch?v=${c.videoId}", c.title,
                    c.subtitle.substringAfter("Song • ").substringBefore(" • "), c.thumbnail, 0) else cards += c
            }
        }
        Shelf(title, songs.distinctBy { it.url }, cards).takeIf { title.isNotBlank() && (songs.size >= 2 || cards.isNotEmpty()) }
    }

    /** YouTube Music's Home: Quick picks first, then its other shelves (yours when signed in). */
    suspend fun home(): List<Shelf> = withContext(Dispatchers.IO) {
        Yt.init()
        var list = shelves(browse("FEmusic_home"))
        // Someone YouTube Music doesn't know yet gets podcasts and "pick your artists" there: what's new and trending instead.
        if (list.size < 2) list = list + runCatching { shelves(browse("FEmusic_explore")) }.getOrDefault(emptyList())
        list.sortedBy { if (it.title.contains("quick picks", true)) 0 else 1 }
    }

    /** Your YouTube Music library's playlists, Liked music first (none when signed out, or when YouTube Music refuses the sign-in). */
    suspend fun playlists(): List<Card> = withContext(Dispatchers.IO) {
        val page = call("browse", JSONObject().put("browseId", "FEmusic_liked_playlists"), tvAuthorization(), needed = true) ?: return@withContext emptyList()
        findAll(page, "musicTwoRowItemRenderer").mapNotNull(::card).filter { it.browseId != null }.distinctBy { it.browseId }
    }

    /**
     * Songs like [videoId]: YouTube Music's radio for it (what its "Up next" plays), songs only — never ordinary
     * YouTube videos. Yours when signed in.
     */
    suspend fun radio(videoId: String): List<Music.Track> = withContext(Dispatchers.IO) {
        val page = post("next", JSONObject().put("videoId", videoId).put("playlistId", "RDAMVM$videoId").put("isAudioOnly", true)
            .put("enablePersistentPlaylistPanel", true).put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL"))
        findAll(page, "playlistPanelVideoRenderer").mapNotNull { r ->
            val id = r.optString("videoId").takeIf { it.isNotBlank() && it != videoId } ?: return@mapNotNull null
            val title = text(r.optJSONObject("title")).ifBlank { return@mapNotNull null }
            val by = text(r.optJSONObject("shortBylineText")).ifBlank { text(r.optJSONObject("longBylineText")).substringBefore(" • ") }
            Music.Track("https://www.youtube.com/watch?v=$id", title, by, thumb(r), seconds(text(r.optJSONObject("lengthText"))))
        }.distinctBy { it.url }
    }

    /** The songs of a playlist, album or mix card. */
    suspend fun songs(browseId: String): List<Music.Track> = withContext(Dispatchers.IO) {
        val page = browse(browseId)
        findAll(page, "musicResponsiveListItemRenderer").mapNotNull(::song).distinctBy { it.url }
    }
}
