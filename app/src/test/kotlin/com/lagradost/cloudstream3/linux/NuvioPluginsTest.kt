package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Nuvio plugins: adding a repository, running its scripts (what they find around them), and their streams. */
class NuvioPluginsTest {
    private val files = ConcurrentHashMap<String, String>()
    private val asked = ConcurrentHashMap<String, String>()
    private lateinit var server: HttpServer
    private lateinit var base: String

    @BeforeTest fun setUp() {
        Platform.init()
        NuvioRuntime.allowHome = true
        NuvioPlugins.repos().forEach { NuvioPlugins.remove(it.url) }
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = Executors.newCachedThreadPool { r -> Thread(r).apply { isDaemon = true } }
            createContext("/") { x ->
                val path = x.requestURI.path
                val sent = x.requestBody.readBytes().toString(Charsets.UTF_8)
                asked[path] = x.requestMethod + " " + (x.requestURI.rawQuery ?: "") + " " + sent + " " + (x.requestHeaders.getFirst("Referer") ?: "")
                if (path == "/slow") Thread.sleep(700)
                if (path == "/moved") x.responseHeaders.add("Location", "/page")
                if (path == "/moved") { x.responseHeaders.add("Set-Cookie", "a=1"); x.responseHeaders.add("Set-Cookie", "b=2") }
                val body = files[path]?.toByteArray()
                if (path == "/moved") x.sendResponseHeaders(302, -1) else if (body == null) x.sendResponseHeaders(404, -1)
                else { x.sendResponseHeaders(200, body.size.toLong()); x.responseBody.use { it.write(body) } }
                x.close()
            }
            start()
        }
        base = "http://127.0.0.1:${server.address.port}"
        System.setProperty("cs.subtitles.meta", "$base/meta-service")
        files["/meta-service/meta/series/tt0903747.json"] = """{"meta":{"id":"tt0903747","moviedb_id":1396}}"""
        files["/meta-service/meta/movie/tt0133093.json"] = """{"meta":{"id":"tt0133093","moviedb_id":603}}"""
    }

    @AfterTest fun tearDown() {
        NuvioPlugins.repos().forEach { NuvioPlugins.remove(it.url) }
        NuvioRuntime.allowHome = false
        System.clearProperty("cs.subtitles.meta")
        server.stop(0)
    }

    private fun run(code: String, type: String = "movie", season: Int? = null, episode: Int? = null, timeout: Long = 15_000): JSONArray =
        runBlocking { NuvioRuntime.run("test", code, "603", type, season, episode, timeoutMs = timeout) }

    /** What [expression] is inside a plugin, as JSON. */
    private fun js(expression: String): String = run("async function getStreams() { return [{v: $expression}]; }\nmodule.exports = { getStreams };").getJSONObject(0).get("v").toString()

    @Test fun `addresses people paste`() {
        val raw = "https://raw.githubusercontent.com/someone/plugins"
        assertEquals("$raw/HEAD/manifest.json", NuvioPlugins.normalize("https://github.com/someone/plugins"))
        assertEquals("$raw/HEAD/manifest.json", NuvioPlugins.normalize(" github.com/someone/plugins.git/ "))
        assertEquals("$raw/dev/manifest.json", NuvioPlugins.normalize("https://github.com/someone/plugins/blob/dev/manifest.json"))
        assertEquals("$raw/refs/heads/main/manifest.json", NuvioPlugins.normalize("$raw/refs/heads/main/manifest.json"))
        assertEquals("$raw/main/manifest.json", NuvioPlugins.normalize("$raw/main/"))
        assertEquals("https://host.example/p/manifest.json?key=1", NuvioPlugins.normalize("nuvio://host.example/p/manifest.json?key=1"))
    }

    @Test fun `what titles they're asked for`() {
        val of = NuvioPlugins.Title.Companion::of
        assertEquals(NuvioPlugins.Title("tt0133093", null, false, null, null), of("movie", "tt0133093"))
        assertEquals(NuvioPlugins.Title("tt0903747", null, true, 2, 5), of("series", "tt0903747:2:5"))
        assertEquals(NuvioPlugins.Title(null, 1396, true, 2, 5), of("series", "tmdb:1396:2:5"))
        assertNull(of("series", "tt0903747"))
        assertNull(of("series", "kitsu:12:3"))
        assertNull(of("channel", "abc"))
    }

    @Test fun `web addresses, text and bytes`() {
        assertEquals("https://a.example/x/z?q=1&r=a+b", js("(() => { const u = new URL('../x/z?q=1', 'https://a.example/y/w'); u.searchParams.set('r', 'a b'); return u.href })()"))
        assertEquals("a.example:8080|https://a.example:8080|/p|?a=1|#h", js("(() => { const u = new URL('https://a.example:8080/p?a=1#h'); return [u.host, u.origin, u.pathname, u.search, u.hash].join('|') })()"))
        assertEquals("[\"1\",\"2\"]", js("new URLSearchParams('a=1&b=x&a=2').getAll('a')"))
        assertEquals("[[\"k\",\"v w\"]]", js("[...new URLSearchParams({k: 'v w'})]"))
        assertEquals("bad", js("(() => { try { return new URL('nonsense').href } catch (e) { return 'bad' } })()"))
        assertEquals("aMOp|hé", js("btoa('h\\u00e9'.replace('\\u00e9', '\\u00c3\\u00a9')) + '|' + new TextDecoder().decode(new TextEncoder().encode('hé'))"))
        assertEquals("a?>b", js("atob('YT8-Yg')"))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", js("require('crypto-js').MD5('abc').toString()"))
        assertEquals("secret", js("(() => { const C = CryptoJS, c = C.AES.encrypt('secret', 'pw').toString(); return C.AES.decrypt(c, 'pw').toString(C.enc.Utf8) })()"))
        assertEquals("[1,2,3]", js("[[1],[2,[3]]].flat(2)"))
    }

    @Test fun `pages are read like with cheerio`() {
        val page = "<div class='list'><a class='x' href='/1' data-id='7'>One <b>b</b></a><a class='x y' href='/2'>Two</a><p>Size</p><span>1 GB</span></div>"
        fun page(e: String) = js("(() => { const $ = require('cheerio-without-node-native').load(${JSONObject.quote(page)}); return $e })()")
        assertEquals("[\"/1\",\"/2\"]", page("$('a.x').map((i, el) => $(el).attr('href')).get()"))
        assertEquals("One b|2|/2|7", page("[$('a').first().text(), $('a').length, $('a').eq(1).attr('href'), $('a').data('id')].join('|')"))
        assertEquals("/1/2", page("(() => { let s = ''; $('.list a').each(function (i, el) { s += $(this).attr('href') }); return s })()"))
        assertEquals("/1", page("(() => { let s = ''; $('.list a').each((i, el) => { s += el.attribs.href; return false }); return s })()"))
        assertEquals("1 GB", page("$('p:contains(\"Size\")').next().text()"))
        assertEquals("list|b|One <b>b</b>", page("[$('b').closest('div').attr('class'), $('a').find('b').text(), $('a').html()].join('|')"))
        assertEquals("true|1|2|undefined", page("[$('a').last().hasClass('y'), $('a').filter('.y').length, $('a.y').index() + 1, typeof $('a').attr('none')].join('|')"))
        assertEquals("One Two", page("(() => { $('b').remove(); return $('a').toArray().map(e => $(e).text().trim()).join(' ') })()"))
        assertEquals("/2", page("$('a', $('.list')).last()[0].attribs.href"))
    }

    @Test fun `requests, side by side`() {
        files["/page"] = "{\"hello\": \"wörld\"}"; files["/slow"] = "ok"; files["/post"] = "[1]"
        val started = System.currentTimeMillis()
        val r = run("""
            async function getStreams() {
              const all = await Promise.all([1, 2, 3, 4].map(() => fetch('$base/slow').then(r => r.text())));
              const page = await fetch('$base/page', { headers: { Referer: 'https://from.example/' } });
              const data = await page.clone().json();
              const moved = await fetch('$base/moved', { redirect: 'manual' });
              const followed = await fetch('$base/moved');
              const form = await fetch('$base/post', { method: 'POST', body: new URLSearchParams({ a: 'b c' }) });
              const missing = await fetch('$base/none'), broken = await fetch('http://127.0.0.1:1/');
              const axios = await require('axios').get('$base/page', { params: { q: 1 } });
              const bytes = new Uint8Array(await page.arrayBuffer());
              let stopped = '';
              const c = new AbortController(); setTimeout(() => c.abort(), 50);
              try { await fetch('$base/slow', { signal: c.signal }) } catch (e) { stopped = e.name }
              return [{ all, hello: data.hello, moved: [moved.status, moved.headers.get('Location'), moved.headers.getSetCookie().length], followed: followed.url,
                form: await form.json(), missing: [missing.ok, missing.status], broken: [broken.ok, broken.status], axios: axios.data.hello, bytes: bytes.length, stopped }];
            }
            exports.getStreams = getStreams;
        """).getJSONObject(0)
        val took = System.currentTimeMillis() - started
        assertEquals(JSONObject("""{"all":["ok","ok","ok","ok"],"hello":"wörld","moved":[302,"/page",2],"followed":"$base/page","form":[1],"missing":[false,404],
            "broken":[false,0],"axios":"wörld","bytes":19,"stopped":"AbortError"}""").toMap(), r.toMap())
        assertTrue(took < 2500, "4 requests of 0.7 s ran side by side: $took ms")
        assertTrue("a=b+c" in asked["/post"]!!, asked["/post"])
    }

    @Test fun `a plugin that fails says why, and never holds up the rest`() {
        fun why(code: String, timeout: Long = 5000) = assertFailsWith<NuvioRuntime.Failed> { run(code, timeout = timeout) }.message!!
        assertEquals("boom", why("exports.getStreams = async () => { throw new Error('boom') }"))
        assertEquals("The plugin has no getStreams", why("const x = 1"))
        assertTrue("nope" in why("nope()"))
        assertTrue(why("this is not javascript").isNotBlank())
        assertEquals("The plugin stopped without an answer", why("exports.getStreams = () => new Promise(() => {})"))
        assertEquals("No answer after 1 seconds", why("exports.getStreams = () => new Promise(r => setTimeout(r, 60000))", 1000))
        assertEquals("Module 'fs' is not available", why("require('fs')"))
        assertEquals(0, run("exports.getStreams = async () => null").length())
        // Older plugins: compiled to generators, or only a global function.
        assertEquals(1, run("function getStreams(id, type) { return Promise.resolve([{ url: id + type }]) }").length())
    }

    @Test fun `plugins can't reach the home network`() {
        files["/page"] = "router"
        NuvioRuntime.allowHome = false
        assertEquals("0", js("await fetch('$base/page').then(r => r.status + r._text)"))
        assertNull(asked["/page"])
        fun home(a: String) = NuvioRuntime.isHome(java.net.InetAddress.getByName(a))
        assertTrue(listOf("192.168.1.1", "10.0.0.2", "172.20.1.1", "127.0.0.1", "169.254.1.1", "100.64.0.1", "::1", "fd00::1", "fe80::1").all(::home))
        assertFalse(home("1.1.1.1") || home("100.1.1.1") || home("2606:4700::1111"))
    }

    private val good = """
        async function getStreams(tmdbId, mediaType, season, episode) {
          const page = await (await fetch('@BASE@/site/' + tmdbId)).text();
          const $ = require('cheerio').load(page);
          return $('a').map((i, a) => ({ name: 'Good', title: mediaType + ' ' + season + 'x' + episode + ' ' + $(a).text(), url: $(a).attr('href'), quality: $(a).text(),
            headers: { Referer: 'https://ref.example/' }, subtitles: [{ url: 'https://s.example/en.srt', language: 'en' }] })).get();
        }
        module.exports = { getStreams };
    """

    private fun repository() {
        files["/repo/manifest.json"] = """{"name":"Test plugins","version":"1.0.0","scrapers":[
            {"id":"good","name":"Good","version":"1.0.0","filename":"providers/good.js","supportedTypes":["movie","tv"],"enabled":true,"contentLanguage":["en"]},
            {"id":"bad","name":"Bad","version":"1.0.0","filename":"providers/bad.js","supportedTypes":["movie"],"enabled":true},
            {"id":"off","name":"Off","version":"1.0.0","filename":"providers/off.js","supportedTypes":["movie","tv"],"enabled":false},
            {"id":"ios","name":"iPhone only","version":"1.0.0","filename":"providers/ios.js","supportedPlatforms":["ios"]}]}"""
        files["/repo/providers/good.js"] = good.replace("@BASE@", base)
        files["/repo/providers/bad.js"] = "exports.getStreams = async () => { throw new Error('site is down') }"
        files["/repo/providers/off.js"] = "exports.getStreams = async () => [{ url: 'https://off.example/v.mp4' }]"
        files["/site/603"] = "<a href='https://v.example/a.m3u8'>1080p</a><a href='https://v.example/b.mkv'>4K</a>"
        files["/site/1396"] = "<a href='https://v.example/e.mp4'>720p</a>"
    }

    private fun links(title: NuvioPlugins.Title): Pair<List<ExtractorLink>, List<SubtitleFile>> {
        val links = java.util.Collections.synchronizedList(mutableListOf<ExtractorLink>()); val subs = java.util.Collections.synchronizedList(mutableListOf<SubtitleFile>())
        runBlocking { NuvioPlugins.links(title, { subs += it }, { links += it }) }
        return links to subs
    }

    @Test fun `a repository's plugins give their streams`() {
        repository()
        val repo = runBlocking { NuvioPlugins.add("$base/repo") }
        assertEquals("Test plugins", repo.name)
        assertEquals(listOf("Good" to true, "Bad" to true, "Off" to false), repo.plugins.map { it.name to it.enabled })
        assertEquals("v1.0.0 · Films, series · EN", repo.plugins[0].summary())

        val (film, subs) = links(NuvioPlugins.Title("tt0133093", null, false, null, null))
        assertEquals(listOf("https://v.example/a.m3u8", "https://v.example/b.mkv"), film.map { it.url })
        assertEquals(listOf(ExtractorLinkType.M3U8, ExtractorLinkType.VIDEO), film.map { it.type })
        assertEquals(listOf(1080, 2160), film.map { it.quality })
        assertEquals("Good", film[0].source)
        assertEquals("Good · movie nullxnull 1080p", film[0].name)
        assertEquals("https://ref.example/", film[0].referer)
        assertEquals("https://s.example/en.srt", subs[0].url)
        assertEquals("site is down", NuvioPlugins.lastRuns[repo.plugins[1].id]?.error)
        assertTrue(NuvioPlugins.lastRuns[repo.plugins[0].id].toString().startsWith("2 streams · "))

        // An episode, through a Stremio catalog's title; "Off" switched on, "Good" off, then the repository off.
        val addon = StremioAddons.Addon("$base/x/manifest.json", StremioAddons.Manifest.parse(JSONObject("""{"id":"x","name":"X","resources":[],"types":["series"],"catalogs":[]}""")), true)
        fun episode(): List<String> { val out = mutableListOf<String>()
            runBlocking { StremioApi(addon).loadLinks("""{"type":"series","id":"tt0903747:2:5"}""", false, {}, { synchronized(out) { out += it.url } }) }; return out }
        assertEquals(listOf("https://v.example/e.mp4"), episode())
        NuvioPlugins.setEnabled(listOf(repo.plugins[2]), true)
        NuvioPlugins.setEnabled(listOf(repo.plugins[0]), false)
        assertEquals(listOf("https://off.example/v.mp4"), episode())
        NuvioPlugins.setEnabled(repo, false)
        assertEquals(emptyList(), episode())

        // A new version: read again, what was switched on or off stays.
        files["/repo/manifest.json"] = files["/repo/manifest.json"]!!.replaceFirst("\"1.0.0\",\"filename\"", "\"2.0.0\",\"filename\"")
        assertEquals(emptyList(), runBlocking { NuvioPlugins.updateAll() })
        val after = NuvioPlugins.repos().single()
        assertEquals("2.0.0", after.plugins[0].version)
        assertEquals(listOf(false, true, true), after.plugins.map { it.enabled })
        assertFalse(after.enabled)
        // The day's check has just been done.
        files.remove("/repo/manifest.json")
        assertEquals(emptyList(), runBlocking { NuvioPlugins.updateAll(1000_000) })
        assertEquals(listOf("Test plugins"), runBlocking { NuvioPlugins.updateAll() })
        assertEquals(1, NuvioPlugins.repos().size, "a repository that can't be reached stays")
    }

    @Test fun `after restoring a backup the scripts are downloaded again`() {
        repository()
        runBlocking { NuvioPlugins.add("$base/repo") }
        java.io.File(Platform.context.getFilesDir(), "nuvio").listFiles()!!.forEach { it.delete() }
        assertEquals(2, links(NuvioPlugins.Title(null, 603, false, null, null)).first.size)
    }

    @Test fun `lists without a name, and things that aren't repositories`() {
        files["/list/manifest.json"] = """[{"id":"a","name":"A","version":"1","filename":"a.js"}]"""; files["/list/a.js"] = "exports.getStreams = async () => []"
        assertEquals(listOf("A"), runBlocking { NuvioPlugins.add("$base/list/manifest.json") }.plugins.map { it.name })
        fun why(url: String) = assertFailsWith<IllegalArgumentException> { runBlocking { NuvioPlugins.add(url) } }.message
        files["/stremio/manifest.json"] = """{"id":"x","name":"X","resources":["stream"],"types":["movie"]}"""; files["/web/manifest.json"] = "<html>"
        assertEquals("This is a Stremio add-on: add it under Stremio add-ons", why("$base/stremio"))
        assertEquals("That address doesn't list any Nuvio plugins", why("$base/web"))
        assertEquals("There's no plugin repository at this address", why("$base/nothing"))
    }

    @Test fun `streams as plugins describe them`() = runBlocking {
        val p = NuvioPlugins.Plugin("r#p", "Plug", "1", "", "p.js", listOf("movie"), emptyList(), null, true, true)
        suspend fun link(json: String) = NuvioPlugins.stream(p, JSONObject(json)) {}
        assertNull(link("""{"title":"no address"}"""))
        assertNull(link("""{"url":"javascript:1"}"""))
        assertNull(link("""{"url":"[object Object]"}"""))
        assertEquals("Site 1080p · 2 GB", link("""{"url":"https://v.example/x","name":"Site","title":"Site 1080p","quality":"1080p","size":"2 GB"}""")!!.name)
        assertEquals("https://v.example/y.m3u8", link("""{"url":{"url":"https://v.example/y.m3u8","headers":{"Origin":"o"}}}""")!!.also { assertEquals(mapOf("Origin" to "o"), it.headers) }.url)
        assertEquals(ExtractorLinkType.M3U8, link("""{"url":"https://v.example/play?id=1","type":"hls"}""")!!.type)
        val hash = "a".repeat(40)
        assertEquals(ExtractorLinkType.MAGNET, link("""{"infoHash":"$hash","title":"T 720p"}""")!!.also { assertTrue(hash in it.url); assertEquals(720, it.quality) }.type)
    }
}
