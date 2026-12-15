package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSubtitleFile
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.newExtractorLink
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * One of "Your websites" as an extension: in Home's extension list under its name, its home page as Home's rows,
 * Search through its own search box, a title's page as a film or a show with episodes, and Play finding the videos its
 * player loads (with their qualities, audio languages and subtitles) for the app's own player. The person added the
 * site after a warning; Stream Goat ships none and doesn't check them.
 */
class SiteApi(private val site: WebSites.Site) : MainAPI() {
    override var name = site.name
    override var mainUrl = site.url
    override var lang = "en"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries, TvType.Anime, TvType.Others)
    override val mainPage = listOf(MainPageData("Home", site.url))
    // A site that needs the background browser (a check page, pages built by scripts) takes longer than an extension.
    override val getMainPageTimeoutMs: Long = 90_000

    @Volatile private var home: Document? = null

    /** A page, read as the site's visitors' browsers get it: plain first, the invisible browser when that's empty or refused. */
    private suspend fun page(url: String, needsCards: Boolean): Document {
        // A route after # (a site built as one page): the server sends the same empty shell for all of them.
        if (url.substringAfter('#', "").contains('/')) return SiteWeb.html(url)?.let { Jsoup.parse(it, url) } ?: error("${site.name} didn't open that page")
        val plain = runCatching {
            val r = app.get(url, headers = mapOf("User-Agent" to (SiteWeb.userAgent ?: UA)), timeout = 20)
            if (r.code in 200..299) Jsoup.parse(r.text, url) else null.also { android.util.Log.w("site", "${site.name}: HTTP ${r.code}; trying the browser") }
        }.onFailure { android.util.Log.w("site", "${site.name}: ${it.javaClass.simpleName} ${it.message}; trying the browser") }.getOrNull()
        val looksEmpty = plain == null || (needsCards && SiteParser.sections(plain, site.url).sumOf { it.cards.size } < 3) ||
            plain.title().contains("just a moment", true) || plain.title().contains("attention required", true)
        if (!looksEmpty) return plain!!
        val rendered = SiteWeb.html(url)?.let { Jsoup.parse(it, url) }
        return rendered ?: plain ?: error("${site.name} didn't answer")
    }

    private fun card(c: SiteParser.Card): SearchResponse = newMovieSearchResponse(c.title, c.url, TvType.Movie) { posterUrl = c.poster }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        if (page > 1) return newHomePageResponse(emptyList<HomePageList>(), false)
        val doc = page(site.url, needsCards = true).also { home = it }
        val rows = SiteParser.sections(doc, site.url).map { HomePageList(it.name, it.cards.map(::card)) }
        PlaybackTrace.note("site", "home: ${rows.size} rows, ${rows.sumOf { it.list.size }} titles (page ${doc.html().length} characters)")
        android.util.Log.i("site", "${site.name}: ${rows.size} rows, ${rows.sumOf { it.list.size }} titles, page ${doc.html().length} chars, title '${doc.title().take(60)}'")
        // Home says why it's empty instead of showing nothing.
        if (rows.isEmpty()) error(when {
            doc.title().contains("just a moment", true) || doc.title().contains("attention", true) -> "the site asks for a browser check that couldn't be passed"
            doc.html().length < 3000 -> "the site sent an almost empty page"
            else -> "no titles with pictures found on its home page"
        })
        return newHomePageResponse(rows, false)
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val h = home ?: runCatching { page(site.url, needsCards = false) }.getOrNull()?.also { home = it }
        val doc = page(SiteParser.searchUrl(h, site.url, query), needsCards = true)
        return SiteParser.sections(doc, site.url).flatMap { it.cards }.distinctBy { it.url }.map(::card)
    }

    override suspend fun load(url: String): LoadResponse {
        val d = SiteParser.details(page(url, needsCards = false), url, home?.title())
        val more = d.more.map(::card)
        return if (d.episodes.isNotEmpty()) {
            newTvSeriesLoadResponse(d.title, url, TvType.TvSeries, d.episodes.map { e ->
                newEpisode(e.url) { name = e.name; season = e.season; episode = e.episode }
            }) { posterUrl = d.poster; plot = d.plot; year = d.year; recommendations = more }
        } else newMovieLoadResponse(d.title, url, TvType.Movie, url) { posterUrl = d.poster; plot = d.plot; year = d.year; recommendations = more }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val (videos, subs) = SiteWeb.videos(data)
        PlaybackTrace.note("site", "found ${videos.size} videos and ${subs.size} subtitles on a page of one of Your websites")
        videos.forEach { f ->
            callback(newExtractorLink(name, f.label?.takeIf { it.isNotBlank() } ?: name, f.url, f.type) {
                referer = f.headers["Referer"] ?: data
                headers = f.headers
            })
        }
        val h = videos.firstOrNull()?.headers.orEmpty()
        subs.forEachIndexed { i, s ->
            subtitleCallback(newSubtitleFile(s.label.ifBlank { s.lang.ifBlank { "Subtitles ${i + 1}" } }, s.url) { headers = h })
        }
        return videos.isNotEmpty()
    }

    private companion object {
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
