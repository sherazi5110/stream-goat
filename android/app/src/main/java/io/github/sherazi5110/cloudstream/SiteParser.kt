package io.github.sherazi5110.cloudstream

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Reading any streaming site's pages the way a person sees them, so one of "Your websites" works like an extension:
 * its home page as rows of posters (under the page's own section headings), its search box, and a title's page as
 * a film or a show with episodes. Only what's on the page is used; nothing is guessed from outside.
 */
object SiteParser {
    data class Card(val url: String, val title: String, val poster: String?)
    data class Section(val name: String, val cards: List<Card>)
    data class Episode(val url: String, val name: String, val season: Int?, val episode: Int?)
    data class Details(val title: String, val poster: String?, val plot: String?, val year: Int?,
                       val episodes: List<Episode>, val more: List<Card>)

    private val badImage = Regex("(?i)logo|icon|avatar|sprite|favicon|banner-ad|/ads?/|pixel|blank\\.|spacer|loading\\.gif|placeholder")
    private val navWords = Regex("(?i)^(home|login|log in|sign in|register|sign up|contact|dmca|privacy|terms|faq|about|request|genres?|menu|next|prev(ious)?|more|view all|see all|\\d+)$")

    /** The best address for an image: lazy-loading attributes first (the real picture is often there, not in src). */
    internal fun imageOf(img: Element): String? {
        val tries = listOf("data-src", "data-lazy-src", "data-original", "data-lazy", "data-srcset", "srcset", "src")
        for (a in tries) {
            val raw = img.attr(a).trim().takeIf { it.isNotBlank() } ?: continue
            val first = if ("srcset" in a) raw.split(',').map { it.trim().substringBefore(' ') }.lastOrNull { it.isNotBlank() } else raw
            if (first == null || first.startsWith("data:")) continue
            val abs = img.absUrl(a).takeIf { "srcset" !in a && it.isNotBlank() } ?: runCatching { java.net.URI(img.baseUri()).resolve(first).toString() }.getOrNull() ?: continue
            if (badImage.containsMatchIn(abs)) continue
            val w = img.attr("width").toIntOrNull(); val h = img.attr("height").toIntOrNull()
            if ((w != null && w < 60) || (h != null && h < 60)) continue
            return abs
        }
        // A poster set as a background (style="background-image:url(…)").
        return null
    }

    private fun backgroundOf(e: Element): String? = Regex("url\\(['\"]?([^'\")]+)").find(e.attr("style"))?.groupValues?.get(1)
        ?.let { runCatching { java.net.URI(e.baseUri()).resolve(it).toString() }.getOrNull() }?.takeIf { !badImage.containsMatchIn(it) }

    /**
     * A link's address. Sites built as one page (their titles at …/#title/movie/123) keep the part after # when it's a
     * route; a plain anchor (#top, #comments) is dropped as before.
     */
    internal fun hrefOf(a: Element): String {
        val raw = a.attr("href").trim()
        val abs = a.absUrl("href")
        val frag = abs.substringAfter('#', "")
        return if (frag.contains('/') || raw.startsWith("#!")) abs else abs.substringBefore('#')
    }

    private fun clean(t: String?) = t?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.length in 2..140 && !navWords.matches(it) }

    /** A link to a title on the same site: an <a> with a poster in or around it, and a name. */
    internal fun cardOf(a: Element, site: String): Card? {
        val url = hrefOf(a)
        if (url.isBlank() || !WebSites.sameSite(url, site) || url.trimEnd('/') == site.trimEnd('/')) return null
        val box = a.parents().firstOrNull { p -> p.select("img").size == 1 && p.select("a[href]").size <= 4 } ?: a
        val img = a.selectFirst("img") ?: box.selectFirst("img")
        val poster = img?.let(::imageOf) ?: backgroundOf(a) ?: a.select("[style*=background]").firstOrNull()?.let(::backgroundOf)
        if (poster == null) return null
        val title = clean(a.attr("title")) ?: clean(img?.attr("alt")) ?: clean(a.selectFirst("h1,h2,h3,h4,h5,.title,[class*=title],[class*=name]")?.text())
            ?: clean(box.selectFirst("h1,h2,h3,h4,h5,.title,[class*=title],[class*=name]")?.text()) ?: clean(a.text()) ?: return null
        return Card(url, title, poster)
    }

    /** The home page as rows: cards grouped by the block they sit in, named by that block's heading. */
    fun sections(doc: Document, site: String): List<Section> {
        val seen = HashSet<String>()
        val cards = doc.select("a[href]").mapNotNull { a -> cardOf(a, site)?.takeIf { seen.add(it.url) }?.let { a to it } }
        if (cards.isEmpty()) return emptyList()
        // The block: the nearest parent holding at least 3 of the cards (a row, a grid).
        val cardLinks = cards.map { it.first }.toSet()
        fun blockOf(a: Element): Element = a.parents().firstOrNull { p -> p.select("a[href]").count { it in cardLinks } >= 3 } ?: a.parent() ?: a
        val groups = LinkedHashMap<Element, MutableList<Card>>()
        cards.forEach { (a, c) -> groups.getOrPut(blockOf(a)) { mutableListOf() } += c }
        return groups.entries.mapIndexed { i, (block, list) -> Section(headingOf(block) ?: if (i == 0) "Latest" else "More", list) }
            .filter { it.cards.isNotEmpty() }
            // Same names (two "More"s) kept apart.
            .groupBy { it.name }.flatMap { (_, same) -> same.mapIndexed { i, s -> if (i == 0) s else s.copy(name = "${s.name} ${i + 1}") } }
    }

    /** A block's name: a heading inside it before the first card, or just before it on the page. */
    private fun headingOf(block: Element): String? {
        // A real heading first; then something named like one, never a link or a card's own title.
        fun ok(h: Element) = h.tagName() != "a" && h.selectFirst("a[href]") == null && h.parents().none { it.tagName() == "a" }
        val inside = (block.select("h1,h2,h3,h4").firstOrNull(::ok)
            ?: block.select(".section-title,[class*=heading],[class*=title]").firstOrNull { ok(it) && it.parents().none { p -> p.select("img").size == 1 && p != block } })
            ?.text()?.let(::clean)
        if (inside != null) return inside.take(60)
        var e: Element? = block
        repeat(4) {
            var prev = e?.previousElementSibling()
            repeat(3) {
                val t = prev?.let { p -> (if (p.tagName().matches(Regex("h[1-5]"))) p else p.selectFirst("h1,h2,h3,h4,h5"))?.text() }?.let(::clean)
                if (t != null) return t.take(60)
                prev = prev?.previousElementSibling()
            }
            e = e?.parent()
        }
        return null
    }

    /** The site's own search: its search form (address and box name), or WordPress's ?s= which most such sites use. */
    fun searchUrl(home: Document?, site: String, query: String): String {
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        val form = home?.select("form")?.firstOrNull { f ->
            f.selectFirst("input[type=search], input[name=s], input[name=q], input[name=query], input[name=keyword], input[name=search], input[name=k]") != null
        }
        if (form != null) {
            val input = form.selectFirst("input[type=search], input[name=s], input[name=q], input[name=query], input[name=keyword], input[name=search], input[name=k]")!!
            val name = input.attr("name").ifBlank { "q" }
            val action = form.absUrl("action").ifBlank { site.trimEnd('/') + "/" }
            val extra = form.select("input[type=hidden][name]").joinToString("") { "&${it.attr("name")}=${java.net.URLEncoder.encode(it.attr("value"), "UTF-8")}" }
            return action + (if ('?' in action) "&" else "?") + "$name=$q$extra"
        }
        return site.trimEnd('/') + "/?s=" + q
    }

    private val epText = Regex("(?i)\\b(?:ep(?:isode)?\\.?\\s*(\\d{1,4})|s(\\d{1,2})\\s*[ex](\\d{1,4})|(\\d{1,2})x(\\d{1,3}))\\b")
    private val epHref = Regex("(?i)(?:episode|ep)[-_/]?(\\d{1,4})|[-_/]s(\\d{1,2})e(\\d{1,4})(?:\\b|[-_/])|[-_/](\\d{1,2})x(\\d{1,3})(?:\\b|[-_/])")
    private val seasonText = Regex("(?i)season\\s*(\\d{1,2})")

    /** The season an episode link is under: "Season 2" in a heading or label beside its list, nearest first. */
    private fun seasonOf(a: Element): Int? = a.parents().take(5).firstNotNullOfOrNull { p ->
        seasonText.find(p.ownText())?.groupValues?.get(1)?.toIntOrNull()
            ?: p.children().filter { c -> c.selectFirst("a[href]") == null && c.text().length < 40 }
                .firstNotNullOfOrNull { c -> seasonText.find(c.text())?.groupValues?.get(1)?.toIntOrNull() }
    }

    /** A title's page: its name, poster, plot and year, and its episodes when it's a show. */
    fun details(doc: Document, page: String, siteTitle: String? = null): Details {
        // A site built as one page (titles at …/#title/movie/123) keeps the site's own name, description and picture in
        // its meta tags on every title: only the page's title, headings, pictures and text change. Its meta tags are skipped.
        val onePage = page.substringAfter('#', "").contains('/')
        fun meta(p: String) = if (onePage) null else doc.selectFirst("meta[property=$p], meta[name=$p]")?.attr("content")?.trim()?.takeIf { it.isNotBlank() }
        // A site built as one page keeps its own name in og:title and <title> on every page: the heading is the title's.
        val generic = siteTitle?.trim()?.takeIf { it.isNotBlank() }
        val og = meta("og:title")?.takeIf { it != generic }
        val h1 = doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotBlank() }
        // A title drawn as a logo picture: its alt text is the name.
        val logoAlt = doc.select("img[src*=logo], img[class*=logo], [class*=logo] img").firstNotNullOfOrNull { it.attr("alt").trim().takeIf { a -> a.length in 2..120 } }
        val rawTitle = if (onePage) logoAlt ?: doc.title().takeIf { it.isNotBlank() && it != generic } ?: h1 ?: doc.title()
            else og ?: h1 ?: doc.title().takeIf { it != generic } ?: h1 ?: logoAlt ?: doc.title()
        // "Name (2024) - Site" or "Name · Site" → "Name (2024)"
        val title = rawTitle.split(Regex("\\s+[|–—·-]\\s+")).firstOrNull()?.trim()?.ifBlank { null } ?: rawTitle.trim()
        val poster = meta("og:image") ?: doc.selectFirst("[class*=poster] img, [class*=still] img, img[class*=still], [class*=backdrop] img, .thumb img, article img")?.let(::imageOf)
        val plot = meta("og:description") ?: meta("description") ?: doc.selectFirst("[class*=desc], [class*=synopsis], [class*=plot], [class*=overview], [itemprop=description]")?.text()
            ?: if (onePage) doc.select("p").firstOrNull { p -> p.text().length > 80 && !Regex("credit|review|rev|comment|footer", RegexOption.IGNORE_CASE).containsMatchIn(p.className() + " " + p.parents().take(3).joinToString(" ") { it.className() }) }?.text() else null
        val year = Regex("\\b(19[5-9]\\d|20[0-4]\\d)\\b").find(title + " " + (doc.selectFirst("[class*=year], [class*=date], time")?.text() ?: ""))?.value?.toIntOrNull()
        val seen = HashSet<String>()
        val episodes = doc.select("a[href]").mapNotNull { a ->
            val url = hrefOf(a)
            if (url.isBlank() || url == page || !WebSites.sameSite(url, page) || !seen.add(url)) return@mapNotNull null
            val text = a.text().trim()
            val m = epText.find(text) ?: epText.find(a.attr("title"))
            val h = epHref.find(url)
            val inEpisodeList = a.parents().any { p -> p.className().contains("episode", true) || p.id().contains("episode", true) }
            if (m == null && h == null && !inEpisodeList) return@mapNotNull null
            val season = m?.groupValues?.get(2)?.toIntOrNull() ?: m?.groupValues?.get(4)?.toIntOrNull()
                ?: h?.groupValues?.get(2)?.toIntOrNull() ?: h?.groupValues?.get(4)?.toIntOrNull() ?: seasonOf(a)
            val ep = m?.groupValues?.let { g -> g[1].toIntOrNull() ?: g[3].toIntOrNull() ?: g[5].toIntOrNull() }
                ?: h?.groupValues?.let { g -> g[1].toIntOrNull() ?: g[3].toIntOrNull() ?: g[5].toIntOrNull() }
                ?: Regex("^\\d{1,4}$").find(text)?.value?.toIntOrNull()
            if (ep == null && !inEpisodeList) return@mapNotNull null
            Episode(url, text.ifBlank { "Episode ${ep ?: "?"}" }.take(80), season, ep)
        }.distinctBy { (it.season ?: 1) to (it.episode ?: it.url.hashCode()) }
            .sortedWith(compareBy({ it.season ?: 1 }, { it.episode ?: Int.MAX_VALUE }))
        val episodeUrls = episodes.map { it.url }.toSet()
        // Only other titles: on a one-page site the same kind of page (…/#title/…), and never the cast's pages (…/person/…).
        val kind = page.substringAfter('#', "").substringBefore('/')
        val more = sections(doc, page).flatMap { it.cards }.filter { it.url !in episodeUrls && it.url != page }
            .filter { !onePage || it.url.substringAfter('#', "").substringBefore('/') == kind }
            .filter { !Regex("[/#](person|people|actor|actors|cast|crew|name)/", RegexOption.IGNORE_CASE).containsMatchIn(it.url) }.distinctBy { it.url }.take(24)
        return Details(title, poster, plot?.take(1200), year, if (episodes.size >= 2) episodes else emptyList(), more)
    }
}
