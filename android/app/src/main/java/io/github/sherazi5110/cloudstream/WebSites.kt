package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import org.json.JSONArray
import org.json.JSONObject

/**
 * "Your websites": sites a person adds themselves (Extensions → Your websites), opened inside the app like an
 * extension. Stream Goat ships no sites and doesn't check them: adding one needs the warning accepted first. While a
 * site is open, the video it starts (HLS, MP4, DASH…) can be played in the app's own player ([WebSitesApi]); pop-ups,
 * jumps to other sites and other apps are blocked. Kept on the device and in the backup like other settings.
 */
object WebSites {
    data class Site(val name: String, val url: String)

    private val prefs get() = App.context.getSharedPreferences("websites", 0)

    /** The page each site was last on (this run), so coming back from the player returns to it. */
    val lastPage = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** The warning was accepted (once per device). */
    var accepted: Boolean
        get() = prefs.getBoolean("accepted", false)
        set(v) { prefs.edit().putBoolean("accepted", v).apply() }

    fun all(): List<Site> = runCatching {
        val a = JSONArray(prefs.getString("sites", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Site(it.getString("name"), it.getString("url")) }
    }.getOrDefault(emptyList())

    private fun save(list: List<Site>) {
        prefs.edit().putString("sites", JSONArray(list.map { JSONObject().put("name", it.name).put("url", it.url) }).toString()).apply()
    }

    /** Adds [url] (https:// added when missing); false when it isn't a web address. */
    fun add(name: String, url: String): Site? {
        val u = normalize(url) ?: return null
        val site = Site(name.trim().ifBlank { host(u) ?: u }, u)
        save(all().filterNot { it.url == u } + site)
        return site
    }

    fun remove(site: Site) = save(all().filterNot { it.url == site.url })

    internal fun normalize(url: String): String? {
        val t = url.trim().let { if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it" }
        val h = host(t) ?: return null
        return if ('.' in h && ' ' !in t) t else null
    }

    fun host(url: String?): String? = runCatching { android.net.Uri.parse(url).host?.lowercase()?.removePrefix("www.") }.getOrNull()?.takeIf { it.isNotBlank() }

    /** The site's own name for comparing (sub.example.co.uk and example.co.uk are the same site). */
    internal fun siteOf(host: String?): String? {
        val parts = host?.split('.')?.filter { it.isNotBlank() } ?: return null
        if (parts.size <= 2) return parts.joinToString(".")
        val two = parts.takeLast(2)
        // co.uk, com.br…: keep three parts.
        return if (two[0].length <= 3 && two[1].length == 2) parts.takeLast(3).joinToString(".") else two.joinToString(".")
    }

    fun sameSite(a: String?, b: String?) = siteOf(host(a)) != null && siteOf(host(a)) == siteOf(host(b))

    /** A media address seen while a site is open: what it is, if it's a video the app can play. */
    internal fun mediaKind(url: String, mime: String? = null): ExtractorLinkType? {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        val m = mime?.lowercase().orEmpty()
        return when {
            path.endsWith(".m3u8") || "mpegurl" in m -> ExtractorLinkType.M3U8
            path.endsWith(".mpd") || "dash+xml" in m -> ExtractorLinkType.DASH
            path.endsWith(".mp4") || path.endsWith(".mkv") || path.endsWith(".webm") || path.endsWith(".m4v") ||
                m.startsWith("video/") -> ExtractorLinkType.VIDEO
            else -> null
        }
    }

    /** A video found on a page, as the player is given it (with the page as its referer). */
    data class Found(val url: String, val type: ExtractorLinkType, val page: String, val title: String)
}

/** Plays a video found on one of "Your websites" in the app's own player (a movie with one source). */
object WebSitesApi : MainAPI() {
    override var name = "Your websites"
    override var mainUrl = "https://localhost"
    override val hasMainPage = false
    override val supportedTypes = setOf(TvType.Others)

    fun data(f: WebSites.Found) = JSONObject().put("url", f.url).put("type", f.type.name).put("page", f.page).put("title", f.title).toString()

    override suspend fun load(url: String): LoadResponse {
        val o = JSONObject(url)
        return newMovieLoadResponse(o.optString("title").ifBlank { "Video" }, url, TvType.Others, url) {
            plot = "From ${WebSites.host(o.optString("page")) ?: "your website"} (a site you added; Stream Goat doesn't check it)."
        }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val o = JSONObject(data)
        val page = o.optString("page")
        val type = runCatching { ExtractorLinkType.valueOf(o.optString("type")) }.getOrDefault(ExtractorLinkType.VIDEO)
        callback(newExtractorLink(WebSites.host(page) ?: name, WebSites.host(page) ?: name, o.getString("url"), type) {
            referer = page
            headers = mapOf("Referer" to page, "Origin" to (runCatching { android.net.Uri.parse(page).let { "${it.scheme}://${it.host}" } }.getOrNull() ?: page))
        })
        return true
    }
}
