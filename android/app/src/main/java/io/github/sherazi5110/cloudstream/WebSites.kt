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

    private val apis = java.util.concurrent.ConcurrentHashMap<String, SiteApi>()

    /** Each saved site as an extension (in Home's extension list, Search and the source list). */
    fun apis(): List<SiteApi> = all().map { s -> apis[s.url]?.takeIf { it.name == s.name } ?: SiteApi(s).also { apis[s.url] = it } }

    fun all(): List<Site> = runCatching {
        val a = JSONArray(prefs.getString("sites", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Site(it.getString("name"), it.getString("url")) }
    }.getOrDefault(emptyList())

    private fun save(list: List<Site>) {
        prefs.edit().putString("sites", JSONArray(list.map { JSONObject().put("name", it.name).put("url", it.url) }).toString()).apply()
        // Home's extension list and Search pick the change up, as when an extension is installed.
        runCatching { PluginManager.bumpVersion() }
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

    /** A subtitle file a page loaded or its player lists. */
    data class Sub(val url: String, val lang: String, val label: String)

    /**
     * A video found while a site is open, as the player is given it: the headers its server expects (the frame that
     * asked for it as Referer, the browser's identity and cookies), and what reading it showed ([label]).
     */
    data class Found(
        val url: String, val type: ExtractorLinkType, val page: String, val title: String,
        val referer: String = page, val headers: Map<String, String> = emptyMap(), val label: String? = null,
        /** How good a pick it is (higher first); 0 hides it (an ad, a preview, a part of a stream already listed). */
        val score: Int = Sniffer.baseScore(url, type), val subs: List<Sub> = emptyList(), val checked: Boolean = false,
    )

    /** The words the page's own player gives a source, used as its name (1080p, Hindi, Server 2…). */
    internal fun cleanLabel(s: String?): String? = s?.trim()?.takeIf { it.isNotBlank() && it.length <= 40 }
}

/**
 * Reading what a site's player loads, whatever the player: which addresses are videos, subtitles or ads, which of
 * several is the real one, and what a stream holds (qualities, audio languages, subtitles, live or not).
 */
object Sniffer {
    private val adHosts = listOf("doubleclick.", "googlesyndication.", "googleadservices.", "imasdk.googleapis.", "adservice.",
        "adsystem.", "adnxs.", "popads.", "propellerads", "exoclick.", "juicyads.", "trafficjunky.", "adsterra", "hilltopads",
        "onclickads", "clickadu", "a-ads.", "vidoomy", "spotxchange", "springserve", "aniview")
    private val adPaths = listOf("/vast", "vpaid", "/ads/", "/ad/", "preroll", "/adserver", "/banner")

    fun isAd(url: String): Boolean {
        val u = url.lowercase()
        val host = runCatching { java.net.URI(url).host?.lowercase() }.getOrNull().orEmpty()
        return adHosts.any { it in host } || adPaths.any { it in u.substringBefore('?') }
    }

    /** A subtitle address (or type), with its language from the file name when there's one (…/en.vtt, …_eng.srt). */
    fun subtitleOf(url: String, mime: String? = null): WebSites.Sub? {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        val m = mime?.lowercase().orEmpty()
        if (!(path.endsWith(".vtt") || path.endsWith(".srt") || path.endsWith(".ass") || path.endsWith(".ssa") || "text/vtt" in m || "subrip" in m)) return null
        // Thumbnail sprites come as .vtt too.
        if ("thumb" in path || "sprite" in path || "storyboard" in path || "preview" in path) return null
        val name = path.substringAfterLast('/').substringBeforeLast('.')
        val lang = Regex("(?:^|[._-])([a-z]{2,3})$").find(name)?.groupValues?.get(1).orEmpty()
        return WebSites.Sub(url, lang, "")
    }

    /** Before reading it: whole streams first, then files; ads and previews hidden. */
    fun baseScore(url: String, type: ExtractorLinkType): Int {
        if (isAd(url)) return 0
        val path = url.substringBefore('?').lowercase()
        if ("preview" in path || "trailer" in path || "teaser" in path) return 10
        return when (type) {
            ExtractorLinkType.M3U8 -> if ("master" in path || "playlist" in path || "index" in path) 85 else 80
            ExtractorLinkType.DASH -> 82
            else -> 50
        }
    }

    /** What a master playlist holds: its parts (to hide from the list), qualities, audio languages and subtitles. */
    data class Hls(val master: Boolean, val parts: Set<String>, val heights: List<Int>, val audios: List<String>,
                   val subs: List<WebSites.Sub>, val live: Boolean)

    fun readHls(text: String, base: String): Hls {
        val lines = text.lines().map { it.trim() }
        fun abs(u: String) = runCatching { java.net.URI(base).resolve(u).toString() }.getOrDefault(u)
        val master = lines.any { it.startsWith("#EXT-X-STREAM-INF") }
        val parts = mutableSetOf<String>()
        lines.forEachIndexed { i, l -> if (l.startsWith("#EXT-X-STREAM-INF")) lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.let { parts += abs(it) } }
        val media = lines.filter { it.startsWith("#EXT-X-MEDIA") }
        fun attr(l: String, k: String) = Regex("$k=\"([^\"]*)\"").find(l)?.groupValues?.get(1)
        media.mapNotNull { attr(it, "URI") }.forEach { parts += abs(it) }
        val audios = media.filter { "TYPE=AUDIO" in it }.mapNotNull { attr(it, "NAME") ?: attr(it, "LANGUAGE") }.distinct()
        val subs = media.filter { "TYPE=SUBTITLES" in it }.mapNotNull { l -> attr(l, "URI")?.let { WebSites.Sub(abs(it), attr(l, "LANGUAGE").orEmpty(), attr(l, "NAME").orEmpty()) } }
        val heights = Regex("RESOLUTION=\\d+x(\\d+)").findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() }.distinct().sortedDescending().toList()
        return Hls(master, parts, heights, audios, subs, live = !master && "#EXTINF" in text && "#EXT-X-ENDLIST" !in text)
    }

    /** A source's name from what reading it showed: "HLS · 1080p · 3 audio · subtitles", "MP4 · 1.4 GB", "Live". */
    fun describe(type: ExtractorLinkType, hls: Hls?, bytes: Long, label: String?): String = listOfNotNull(
        label,
        when (type) { ExtractorLinkType.M3U8 -> "HLS"; ExtractorLinkType.DASH -> "DASH"; else -> "File" },
        hls?.heights?.firstOrNull()?.let { "${it}p" },
        hls?.audios?.size?.takeIf { it > 1 }?.let { "$it audio" },
        hls?.subs?.takeIf { it.isNotEmpty() }?.let { "subtitles" },
        if (hls?.live == true) "Live" else null,
        bytes.takeIf { it > 0 }?.let { if (it >= 1L shl 30) "%.1f GB".format(it / (1L shl 30).toDouble()) else "${it / (1L shl 20)} MB" },
    ).joinToString(" · ")

    /** After reading: a whole stream or a long file goes up; a short file (an ad, a preview) or a stream's part is hidden. */
    fun scoreAfter(f: WebSites.Found, hls: Hls?, bytes: Long, partOfAnother: Boolean): Int = when {
        f.score == 0 || partOfAnother -> 0
        hls?.master == true -> 100
        hls != null && hls.live -> 88
        f.type == ExtractorLinkType.VIDEO && bytes in 1 until 3L * 1024 * 1024 -> 5
        f.type == ExtractorLinkType.VIDEO && bytes > 50L * 1024 * 1024 -> 75
        else -> f.score
    }
}

/** Plays a video found on one of "Your websites" in the app's own player (a movie with one source). */
object WebSitesApi : MainAPI() {
    override var name = "Your websites"
    override var mainUrl = "https://localhost"
    override val hasMainPage = false
    override val supportedTypes = setOf(TvType.Others)

    fun data(f: WebSites.Found): String = JSONObject().put("url", f.url).put("type", f.type.name).put("page", f.page).put("title", f.title)
        .put("label", f.label ?: "").put("headers", JSONObject(f.headers))
        .put("subs", JSONArray(f.subs.map { JSONObject().put("url", it.url).put("lang", it.lang).put("label", it.label) })).toString()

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
        val h = o.optJSONObject("headers")?.let { j -> j.keys().asSequence().associateWith { j.getString(it) } }.orEmpty()
        val site = WebSites.host(page) ?: name
        callback(newExtractorLink(site, o.optString("label").ifBlank { site }, o.getString("url"), type) {
            referer = h["Referer"] ?: page
            headers = h
        })
        // The subtitle files the page's player listed or loaded (the stream's own come with it in the player).
        val subs = o.optJSONArray("subs")
        if (subs != null) for (i in 0 until subs.length()) {
            val sj = subs.getJSONObject(i)
            val name = sj.optString("label").ifBlank { sj.optString("lang").ifBlank { "Subtitles ${i + 1}" } }
            subtitleCallback(com.lagradost.cloudstream3.newSubtitleFile(name, sj.getString("url")) { headers = h.filterKeys { it != "Range" } })
        }
        return true
    }
}
