package io.github.sherazi5110.cloudstream.yt

import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.Music
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * YouTube Music's own pages (music.youtube.com, as its website asks for them): Home with Quick picks and its shelves,
 * your library's playlists and a playlist's songs. Signed in on the web (Google's page, as in MeeTube), they're yours;
 * otherwise, or when YouTube Music refuses the sign-in, the signed-out pages are used.
 */
object YtMusic {
    data class Card(val title: String, val subtitle: String, val thumbnail: String?, val browseId: String?, val videoId: String?)
    data class Shelf(val title: String, val songs: List<Music.Track>, val cards: List<Card>)

    private const val ORIGIN = "https://music.youtube.com"
    private const val VERSION = "1.20251201.01.00"
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private fun browse(browseId: String, signedIn: Boolean = true): JSONObject = post("browse", JSONObject().put("browseId", browseId), signedIn)

    /** A YouTube Music request ([endpoint]: browse, next…) with [fields] added to the client context. */
    private fun post(endpoint: String, fields: JSONObject, signedIn: Boolean = true): JSONObject {
        val locale = java.util.Locale.getDefault()
        val body = fields
            .put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", VERSION)
                .put("hl", locale.language.ifBlank { "en" }).put("gl", locale.country.ifBlank { "US" }))).toString()
        // Signed in on the web: the youtube.com cookies and their SAPISIDHASH for music.youtube.com, as MeeTube sends them.
        fun call(web: Boolean, tv: String? = null): JSONObject? {
            val req = okhttp3.Request.Builder().url("$ORIGIN/youtubei/v1/$endpoint?prettyPrint=false").post(body.toRequestBody("application/json".toMediaType()))
                .header("User-Agent", UA).header("Origin", ORIGIN).header("Referer", "$ORIGIN/").header("X-Origin", ORIGIN)
                .header("X-Youtube-Client-Name", "67").header("X-Youtube-Client-Version", VERSION)
                .apply {
                    if (web) {
                        val cookies = android.webkit.CookieManager.getInstance().getCookie("$ORIGIN/").orEmpty()
                        val auth = com.liskovsoft.youtubeapi.web.WebSession.authorization(cookies, System.currentTimeMillis() / 1000, ORIGIN)
                        if (auth == null) { android.util.Log.w("music", "YouTube Music: no web sign-in cookie"); return null }
                        header("Cookie", cookies).header("Authorization", auth).header("X-Goog-AuthUser", "0")
                    }
                    if (tv != null) header("Authorization", tv)
                }.build()
            return com.lagradost.cloudstream3.app.baseClient.newCall(req).execute().use { r ->
                if (!r.isSuccessful) { android.util.Log.w("music", "YouTube Music $endpoint (signed in: $web): HTTP ${r.code}"); null }
                else JSONObject(r.body.string())
            }
        }
        val web = signedIn && Yt.webSignedIn
        // Signed in on the TV with a code (no web sign-in): that account's token, so Quick picks and Home are yours too
        // (before, Music asked as nobody and got everyone's picks). If YouTube Music refuses it, as nobody, as before.
        val tv = if (signedIn && !web && Yt.signedIn) tvAuthorization() else null
        return (if (web) runCatching { call(true) }.onFailure { android.util.Log.w("music", "YouTube Music $endpoint: $it") }.getOrNull() else null)
            ?: tv?.let { t -> runCatching { call(false, t) }.onFailure { android.util.Log.w("music", "YouTube Music $endpoint (TV sign-in): $it") }.getOrNull()
                .also { io.github.sherazi5110.cloudstream.PlaybackTrace.note("music", "YouTube Music $endpoint with the TV sign-in: ${if (it != null) "accepted" else "refused"}") } }
            ?: call(false) ?: error("YouTube Music didn't answer")
    }

    /** The YouTube tab's TV sign-in ("Bearer …"), kept by its engine; null when it has none. */
    private fun tvAuthorization(): String? = runCatching {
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
        Yt.init(App.context)
        var list = shelves(browse("FEmusic_home"))
        // Someone YouTube Music doesn't know yet gets podcasts and "pick your artists" there: what's new and trending instead.
        if (list.size < 2) list = list + runCatching { shelves(browse("FEmusic_explore")) }.getOrDefault(emptyList())
        list.sortedBy { if (it.title.contains("quick picks", true)) 0 else 1 }
    }

    /** Your YouTube Music library's playlists (signed in), Liked music first. */
    suspend fun playlists(): List<Card> = withContext(Dispatchers.IO) {
        if (!Yt.webSignedIn) return@withContext emptyList()
        val page = browse("FEmusic_liked_playlists")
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
