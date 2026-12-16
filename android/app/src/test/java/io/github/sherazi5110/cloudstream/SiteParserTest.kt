package io.github.sherazi5110.cloudstream

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Your websites as extensions: a site's home as rows, its search box, a title's page as a film or a show. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class SiteParserTest {
    private val site = "https://watch.example.com"

    private val home = """
        <html><head><title>Example Watch</title></head><body>
        <header><a href="/"><img src="/logo.png" alt="Example"></a>
          <nav><a href="/movies/">Movies</a><a href="/login">Login</a></nav>
          <form action="/search" method="get"><input type="text" name="keyword"><button>Go</button></form></header>
        <section class="block"><h2 class="section-title">Trending Now</h2>
          <div class="row">
            <div class="item"><a href="/movie/dune-part-two/"><img data-src="/img/dune.jpg" src="data:image/gif;base64,R0lG" alt="Dune: Part Two"></a></div>
            <div class="item"><a href="/series/the-bear/"><img src="/img/bear.jpg" alt="The Bear"></a></div>
            <div class="item"><a href="/movie/inside-out-2/" title="Inside Out 2"><img srcset="/img/io2-small.jpg 300w, /img/io2.jpg 600w"></a></div>
          </div></section>
        <h2>Latest Episodes</h2>
        <ul class="list">
          <li><a href="/series/shogun/"><div class="thumb" style="background-image:url('/img/shogun.jpg')"></div><h3 class="name">Shōgun</h3></a></li>
          <li><a href="/series/fallout/"><img src="/img/fallout.jpg"><span class="title">Fallout</span></a></li>
          <li><a href="/series/the-boys/"><img src="/img/boys.jpg"><span class="title">The Boys</span></a></li>
        </ul>
        <a href="https://ads.other.net/win"><img src="https://ads.other.net/banner.jpg" alt="Win a phone"></a>
        </body></html>
    """.trimIndent()

    @Test fun theHomePageBecomesRowsUnderItsOwnHeadings() {
        val rows = SiteParser.sections(Jsoup.parse(home, "$site/"), site)
        assertEquals(listOf("Trending Now", "Latest Episodes"), rows.map { it.name })
        val trending = rows[0].cards
        assertEquals(listOf("Dune: Part Two", "The Bear", "Inside Out 2"), trending.map { it.title })
        // The lazy picture, not the placeholder; the biggest of a srcset.
        assertEquals("$site/img/dune.jpg", trending[0].poster)
        assertEquals("$site/img/io2.jpg", trending[2].poster)
        val latest = rows[1].cards
        assertEquals(listOf("Shōgun", "Fallout", "The Boys"), latest.map { it.title })
        assertEquals("$site/img/shogun.jpg", latest[0].poster)
        // Another site's ad and the logo aren't titles.
        assertFalse(rows.flatMap { it.cards }.any { "ads.other.net" in it.url || it.title == "Example" })
    }

    @Test fun searchUsesTheSitesOwnBoxOrWordPress() {
        assertEquals("$site/search?keyword=the+bear", SiteParser.searchUrl(Jsoup.parse(home, "$site/"), site, "the bear"))
        assertEquals("$site/?s=dune", SiteParser.searchUrl(null, site, "dune"))
    }

    @Test fun aShowPageHasItsEpisodesInOrder() {
        val page = """
            <html><head><meta property="og:title" content="The Bear (2022) - Example Watch">
            <meta property="og:image" content="$site/img/bear-big.jpg">
            <meta property="og:description" content="A young chef returns to Chicago to run his family's sandwich shop."></head><body>
            <h1>The Bear</h1>
            <div id="seasons"><div class="se-c"><span class="title">Season 1</span>
              <ul class="episodios">
                <li><a href="/episode/the-bear-1x2/">The Bear 1x2</a></li>
                <li><a href="/episode/the-bear-1x1/">The Bear 1x1</a></li>
              </ul></div>
              <div class="se-c"><span class="title">Season 2</span>
              <ul class="episodios"><li><a href="/episode/the-bear-2x1/">Episode 1</a></li></ul></div></div>
            <a href="/series/shogun/"><img src="/img/shogun.jpg" alt="Shōgun"></a>
            <a href="/series/fallout/"><img src="/img/fallout.jpg" alt="Fallout"></a>
            <a href="/series/the-boys/"><img src="/img/boys.jpg" alt="The Boys"></a>
            </body></html>
        """.trimIndent()
        val d = SiteParser.details(Jsoup.parse(page, "$site/series/the-bear/"), "$site/series/the-bear/")
        assertEquals("The Bear (2022)", d.title)
        assertEquals(2022, d.year)
        assertEquals("$site/img/bear-big.jpg", d.poster)
        assertTrue(d.plot!!.startsWith("A young chef"))
        assertEquals(listOf(1 to 1, 1 to 2, 2 to 1), d.episodes.map { (it.season ?: 1) to it.episode })
        assertEquals(listOf("Shōgun", "Fallout", "The Boys"), d.more.map { it.title })
    }

    @Test fun episodeLinksByAddressAndSeasonEpisodeText() {
        val page = """<html><body><h1>Fallout</h1>
            <a href="/watch/fallout-s01e03">S01E03</a><a href="/watch/fallout-s01e01">S01E01</a><a href="/watch/fallout-s01e02">S01E02</a>
            </body></html>"""
        val d = SiteParser.details(Jsoup.parse(page, "$site/series/fallout/"), "$site/series/fallout/")
        assertEquals(listOf(1, 2, 3), d.episodes.map { it.episode })
        assertTrue(d.episodes.all { it.season == 1 })
    }

    @Test fun aFilmPageHasNoEpisodes() {
        val page = """<html><head><title>Dune: Part Two | Example Watch</title></head><body>
            <h1>Dune: Part Two</h1><div class="player"><iframe src="https://player.example.org/embed/9"></iframe></div>
            <a href="/movies/">Movies</a></body></html>"""
        val d = SiteParser.details(Jsoup.parse(page, "$site/movie/dune-part-two/"), "$site/movie/dune-part-two/")
        assertEquals("Dune: Part Two", d.title)
        assertTrue(d.episodes.isEmpty())
    }

    // A site built as one page (as sweetfox.st is): cards are boxes with a title link to a route after #.
    private val app = "https://app.example.st"
    private fun spaCard(id: Int, type: String, title: String) = """
        <div class="MediaCard__card" data-open="$id" data-media-type="$type"><div class="MediaCard__artBox">
          <div class="MediaCard__imageWrap"><img src="https://image.tmdb.org/t/p/w342/p$id.jpg" alt="" loading="lazy"></div></div>
          <a class="MediaCard__title" href="#title/$type/$id">$title</a><div class="MediaCard__meta"><span>8.1</span></div></div>"""

    @Test fun aSiteBuiltAsOnePageGivesRowsAndTitlePages() {
        val home = """<html><head><title>App · Watch movies and TV shows</title></head><body><nav><a href="#home">Home</a></nav>
            <section class="MediaRow__section" data-row="Trending"><div class="MediaRow__header"><h2>Trending</h2></div><div class="MediaRow__rail">
            ${spaCard(693134, "movie", "Dune: Part Two")}${spaCard(136315, "tv", "The Bear")}${spaCard(1022789, "movie", "Inside Out 2")}</div></section>
            </body></html>"""
        val rows = SiteParser.sections(Jsoup.parse(home, "$app/"), app)
        assertEquals(listOf("Trending"), rows.map { it.name })
        assertEquals(listOf("Dune: Part Two", "The Bear", "Inside Out 2"), rows[0].cards.map { it.title })
        assertEquals("$app/#title/movie/693134", rows[0].cards[0].url)
        assertEquals("https://image.tmdb.org/t/p/w342/p693134.jpg", rows[0].cards[0].poster)

        // Its title page keeps the site's name in <title> and og:title: the heading names the title.
        val page = """<html><head><title>App · Watch movies and TV shows</title><meta property="og:title" content="App · Watch movies and TV shows"></head>
            <body><h1>Dune: Part Two</h1><p>Paul Atreides unites with the Fremen.</p></body></html>"""
        val d = SiteParser.details(Jsoup.parse(page, "$app/#title/movie/693134"), "$app/#title/movie/693134", "App · Watch movies and TV shows")
        assertEquals("Dune: Part Two", d.title)
    }

    @Test fun aOnePageTitleUsesItsOwnLogoStillAndText() {
        // As sweetfox.st draws a title: the meta tags describe the whole site, the name is a logo picture.
        val url = "$app/#title/movie/1381273"
        val page = """<html><head><title>Paper Tiger · App</title><meta property="og:title" content="App · Watch movies and TV shows">
            <meta name="description" content="Watch movies and TV shows on App"><meta property="og:image" content="$app/og.png"></head>
            <body><h1 class="kt-logo"></h1><img class="kt-still" src="https://image.tmdb.org/t/p/w1280/still.jpg"><img alt="Paper Tiger" src="$app/tlogo/x.webp">
            <p class="kt-credit">Starring Adam Driver, Miles Teller</p><p>Two brothers become entangled in a scheme that turns out to be too good to be true, and pay for it.</p>
            <section><h2>Cast &amp; crew</h2>${spaCard(1, "person", "Adam Driver")}${spaCard(2, "person", "Miles Teller")}${spaCard(3, "person", "Scarlett Johansson")}</section>
            <section><h2>More like this</h2>${spaCard(693134, "movie", "Dune: Part Two")}${spaCard(136315, "tv", "The Bear")}${spaCard(1022789, "movie", "Inside Out 2")}</section>
            </body></html>"""
        val d = SiteParser.details(Jsoup.parse(page, url), url, "App · Watch movies and TV shows")
        assertEquals("Paper Tiger", d.title)
        assertEquals("https://image.tmdb.org/t/p/w1280/still.jpg", d.poster)
        assertTrue(d.plot!!.startsWith("Two brothers"))
        assertEquals(listOf("Dune: Part Two", "The Bear", "Inside Out 2"), d.more.map { it.title })
    }
}
