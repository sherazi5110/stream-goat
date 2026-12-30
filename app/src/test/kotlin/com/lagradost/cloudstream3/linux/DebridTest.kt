package com.lagradost.cloudstream3.linux

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Debrid services against answers shaped like their API documentation (Real-Debrid's api.real-debrid.com page,
 * TorBox's api-docs.torbox.app, AllDebrid's docs.alldebrid.com, Premiumize's premiumize.me/api) and the error bodies
 * the live services send without a key.
 */
class DebridTest {
    private class Fake : Debrid.Http {
        val calls = ArrayList<String>()
        private val answers = ArrayList<Pair<String, ArrayDeque<Debrid.Response>>>()
        fun on(method: String, urlPart: String, vararg r: Pair<Int, String>) {
            answers += "$method $urlPart" to ArrayDeque(r.map { Debrid.Response(it.first, it.second) })
        }
        private fun answer(method: String, url: String, extra: String): Debrid.Response {
            calls += "$method $url $extra".trim()
            val q = answers.firstOrNull { (k, _) -> k.substringBefore(' ') == method && url.contains(k.substringAfter(' ')) }?.second
                ?: error("no answer for $method $url")
            return if (q.size > 1) q.removeFirst() else q.first()
        }
        override fun get(url: String, headers: Map<String, String>) = answer("GET", url, "")
        override fun form(url: String, fields: List<Pair<String, String>>, headers: Map<String, String>) =
            answer("POST", url, fields.joinToString("&") { "${it.first}=${it.second}" })
        override fun multipart(url: String, fields: List<Pair<String, String>>, headers: Map<String, String>) =
            answer("POST", url, fields.joinToString("&") { "${it.first}=${it.second}" })
        override fun json(url: String, body: String, headers: Map<String, String>) = answer("POST", url, body)
    }

    private val fake = Fake()
    private val hash = "dd8255ecdc7ca55fb0bbf81323d87062db1f6d1c"
    private val magnet = "magnet:?xt=urn:btih:$hash&dn=Show.S01E02.1080p.mkv"

    @BeforeEach fun setUp() { Debrid.httpOverride = fake; Debrid.pause = {} }
    @AfterEach fun tearDown() { Debrid.httpOverride = null; Debrid.pause = { Thread.sleep(it) } }

    private fun service(k: Debrid.Kind) = Debrid.service(Debrid.Creds(k, "KEY"))

    // ---- Picking the file ----

    private val pack = listOf(
        Debrid.File("1", "/Show S01/Show.S01E01.1080p.mkv", 900),
        Debrid.File("2", "/Show S01/Show.S01E02.1080p.mkv", 800),
        Debrid.File("3", "/Show S01/Show.S01E10.1080p.mkv", 1000),
        Debrid.File("4", "/Show S01/sample.mkv", 5000),
        Debrid.File("5", "/Show S01/notes.nfo", 99999),
    )

    @Test fun picksTheNamedFile() =
        assertEquals("2", Debrid.pick(pack, Debrid.Want(fileName = "Show.S01E02.1080p.mkv"))?.id)

    @Test fun picksTheEpisodeNotOneWithTheSameStart() {
        assertEquals("1", Debrid.pick(pack, Debrid.Want(season = 1, episode = 1))?.id)
        assertEquals("3", Debrid.pick(pack, Debrid.Want(season = 1, episode = 10))?.id)
        assertEquals("a", Debrid.pick(listOf(Debrid.File("a", "Show 1x02.mp4", 1), Debrid.File("b", "Show 1x20.mp4", 2)),
            Debrid.Want(season = 1, episode = 2))?.id)
    }

    @Test fun picksTheBiggestVideoButNotASample() =
        assertEquals("3", Debrid.pick(pack, Debrid.Want())?.id)

    @Test fun usesTheSourcesFileIndex() =
        assertEquals("2", Debrid.pick(pack, Debrid.Want(fileIdx = 1)) { i -> (i + 1).toString() }?.id)

    @Test fun noVideoMeansNothing() =
        assertNull(Debrid.pick(listOf(Debrid.File("1", "a.nfo", 1)), Debrid.Want()))

    @Test fun readsTheHash() {
        assertEquals(hash, Debrid.hashOf(magnet))
        assertEquals(hash, Debrid.hashOf(hash.uppercase()))
        assertNull(Debrid.hashOf("magnet:?dn=x"))
    }

    // ---- Real-Debrid ----

    @Test fun realDebridAddsChoosesAndUnrestricts() {
        fake.on("GET", "/rest/1.0/torrents?limit", 200 to "[]")
        fake.on("POST", "/torrents/addMagnet", 201 to """{"id":"T1","uri":"https://api.real-debrid.com/rest/1.0/torrents/info/T1"}""")
        val files = """[{"id":1,"path":"/Show.S01E01.1080p.mkv","bytes":900,"selected":0},{"id":2,"path":"/Show.S01E02.1080p.mkv","bytes":800,"selected":0}]"""
        val chosen = """[{"id":1,"path":"/Show.S01E01.1080p.mkv","bytes":900,"selected":0},{"id":2,"path":"/Show.S01E02.1080p.mkv","bytes":800,"selected":1}]"""
        fake.on("GET", "/torrents/info/T1",
            200 to """{"id":"T1","status":"magnet_conversion","files":[],"links":[]}""",
            200 to """{"id":"T1","status":"waiting_files_selection","files":$files,"links":[]}""",
            200 to """{"id":"T1","status":"downloaded","progress":100,"files":$chosen,"links":["https://real-debrid.com/d/ABC"]}""")
        fake.on("POST", "/torrents/selectFiles/T1", 204 to "")
        fake.on("POST", "/unrestrict/link", 200 to """{"id":"X","filename":"Show.S01E02.1080p.mkv","download":"https://cdn.real-debrid.com/d/Show.S01E02.mkv"}""")
        val url = service(Debrid.Kind.REAL_DEBRID).resolve(magnet, hash, Debrid.Want(fileName = "Show.S01E02.1080p.mkv")) {}
        assertEquals("https://cdn.real-debrid.com/d/Show.S01E02.mkv", url)
        assertTrue(fake.calls.any { it.startsWith("POST https://api.real-debrid.com/rest/1.0/torrents/selectFiles/T1 files=2") })
        assertTrue(fake.calls.any { it.contains("unrestrict/link link=https://real-debrid.com/d/ABC") })
    }

    @Test fun realDebridSaysWhenItIsStillDownloading() {
        fake.on("GET", "/rest/1.0/torrents?limit", 200 to "[]")
        fake.on("POST", "/torrents/addMagnet", 201 to """{"id":"T1"}""")
        fake.on("GET", "/torrents/info/T1",
            200 to """{"status":"waiting_files_selection","files":[{"id":1,"path":"/a.mkv","bytes":5,"selected":0}],"links":[]}""",
            200 to """{"status":"downloading","progress":12,"files":[{"id":1,"path":"/a.mkv","bytes":5,"selected":1}],"links":[]}""")
        fake.on("POST", "/torrents/selectFiles/T1", 204 to "")
        try {
            service(Debrid.Kind.REAL_DEBRID).resolve(magnet, hash, Debrid.Want()) {}
            fail<Unit>("expected not cached")
        } catch (p: Debrid.Problem) {
            assertTrue(p.notCached)
            assertTrue(p.message!!.contains("12%"), p.message)
        }
    }

    @Test fun realDebridReusesATorrentAlreadyThere() {
        fake.on("GET", "/rest/1.0/torrents?limit", 200 to """[{"id":"OLD","hash":"${hash.uppercase()}","status":"downloaded"}]""")
        fake.on("GET", "/torrents/info/OLD", 200 to """{"status":"downloaded","files":[{"id":1,"path":"/Show.S01E02.1080p.mkv","bytes":8,"selected":1}],"links":["https://real-debrid.com/d/OLD"]}""")
        fake.on("POST", "/unrestrict/link", 200 to """{"download":"https://cdn/old.mkv"}""")
        assertEquals("https://cdn/old.mkv", service(Debrid.Kind.REAL_DEBRID).resolve(magnet, hash, Debrid.Want()) {})
        assertTrue(fake.calls.none { it.contains("addMagnet") })
    }

    @Test fun realDebridDoesNotAddATorrentTwiceWhileItDownloads() {
        fake.on("GET", "/rest/1.0/torrents?limit", 200 to """[{"id":"OLD","hash":"$hash","status":"downloading"}]""")
        fake.on("GET", "/torrents/info/OLD", 200 to """{"status":"downloading","progress":40,"files":[{"id":1,"path":"/Show.S01E02.1080p.mkv","bytes":8,"selected":1}],"links":[]}""")
        try { service(Debrid.Kind.REAL_DEBRID).resolve(magnet, hash, Debrid.Want()) {}; fail<Unit>() } catch (p: Debrid.Problem) {
            assertTrue(p.notCached); assertTrue(p.message!!.contains("40%"), p.message)
        }
        assertTrue(fake.calls.none { it.contains("addMagnet") })
    }

    @Test fun torBoxFindsATorrentAddedBefore() {
        fake.on("POST", "/torrents/createtorrent", 409 to """{"success":false,"error":"DUPLICATE_ITEM","detail":"This item already exists.","data":null}""")
        fake.on("GET", "/torrents/mylist?bypass_cache", 200 to """{"success":true,"data":[{"id":7,"hash":"other"},{"id":42,"hash":"${hash.uppercase()}"}]}""")
        fake.on("GET", "/torrents/mylist?id=42", 200 to """{"success":true,"data":{"id":42,"download_present":true,"files":[{"id":3,"name":"Show/Show.S01E02.1080p.mkv","size":800}]}}""")
        fake.on("GET", "/torrents/requestdl", 200 to """{"success":true,"data":"https://store/x"}""")
        assertEquals("https://store/x", service(Debrid.Kind.TORBOX).resolve(magnet, hash, Debrid.Want()) {})
        assertTrue(fake.calls.any { it.contains("torrent_id=42&file_id=3") })
    }

    @Test fun realDebridBadTokenSignsOut() {
        // What api.real-debrid.com answers to a wrong token.
        fake.on("GET", "/rest/1.0/user", 401 to """{"error":"bad_token","error_code":8}""")
        try { service(Debrid.Kind.REAL_DEBRID).account(); fail<Unit>() } catch (p: Debrid.Problem) { assertTrue(p.signedOut) }
    }

    @Test fun realDebridCodeSignIn() {
        // The device code answer as api.real-debrid.com sends it; 403 with nulls until the code is entered.
        fake.on("GET", "/oauth/v2/device/code", 200 to """{"device_code":"DEV","user_code":"BCGI4E5X","interval":5,"expires_in":900,"verification_url":"https:\/\/real-debrid.com\/device","direct_verification_url":"https:\/\/real-debrid.com\/authorize?client_id=X245A4XAIBGVM&device_id=DEV"}""")
        fake.on("GET", "/oauth/v2/device/credentials", 403 to """{"error":null,"error_code":null}""", 200 to """{"client_id":"CID","client_secret":"SEC"}""")
        fake.on("POST", "/oauth/v2/token", 200 to """{"access_token":"AT","expires_in":3600,"token_type":"Bearer","refresh_token":"RT"}""")
        val rd = service(Debrid.Kind.REAL_DEBRID)
        val code = rd.startCode()
        assertEquals("BCGI4E5X", code.code)
        assertEquals("https://real-debrid.com/device", code.url)
        assertNull(rd.pollCode(code))
        val c = rd.pollCode(code)!!
        assertEquals("AT", c.token); assertEquals("CID", c.clientId); assertEquals("RT", c.refresh)
        assertTrue(fake.calls.any { it.contains("client_id=CID&client_secret=SEC&code=DEV&grant_type=http://oauth.net/grant_type/device/1.0") })
    }

    @Test fun realDebridRefreshesAnExpiredToken() {
        var saved: String? = null
        val rd = Debrid.service(Debrid.Creds(Debrid.Kind.REAL_DEBRID, "OLD", "CID", "SEC", "RT") { saved = it })
        fake.on("GET", "/rest/1.0/user", 401 to """{"error":"bad_token","error_code":8}""", 200 to """{"username":"u","type":"premium","expiration":"2027-01-01T00:00:00.000Z"}""")
        fake.on("POST", "/oauth/v2/token", 200 to """{"access_token":"NEW","refresh_token":"RT"}""")
        val a = rd.account()
        assertEquals("NEW", saved)
        assertTrue(a.premium)
        assertEquals(java.time.Instant.parse("2027-01-01T00:00:00Z").toEpochMilli(), a.expires)
    }

    // ---- TorBox ----

    @Test fun torBoxCachedCheck() {
        fake.on("GET", "/torrents/checkcached", 200 to """{"success":true,"error":null,"detail":"Found cached.","data":{"$hash":{"name":"Show","size":5,"hash":"$hash"}}}""")
        val other = "0123456789abcdef0123456789abcdef01234567"
        val r = service(Debrid.Kind.TORBOX).cached(listOf(hash, other))
        assertEquals(true, r[hash]); assertEquals(false, r[other])
        // None cached: data is null.
        fake.on("GET", "/torrents/checkcached", 200 to """{"success":true,"error":null,"detail":"none","data":null}""")
    }

    @Test fun torBoxAddsListsAndRequestsTheLink() {
        fake.on("POST", "/torrents/createtorrent", 200 to """{"success":true,"error":null,"detail":"Found Cached Torrent.","data":{"hash":"$hash","torrent_id":42,"auth_id":"x"}}""")
        fake.on("GET", "/torrents/mylist", 200 to """{"success":true,"data":{"id":42,"download_present":true,"download_finished":true,"download_state":"cached","files":[{"id":0,"name":"Show/Show.S01E01.1080p.mkv","short_name":"Show.S01E01.1080p.mkv","size":900},{"id":1,"name":"Show/Show.S01E02.1080p.mkv","short_name":"Show.S01E02.1080p.mkv","size":800}]}}""")
        fake.on("GET", "/torrents/requestdl", 200 to """{"success":true,"error":null,"detail":"ok","data":"https://store-1.torbox.app/dl/abc"}""")
        val url = service(Debrid.Kind.TORBOX).resolve(magnet, hash, Debrid.Want(fileName = "Show.S01E02.1080p.mkv")) {}
        assertEquals("https://store-1.torbox.app/dl/abc", url)
        assertTrue(fake.calls.any { it.contains("requestdl?token=KEY&torrent_id=42&file_id=1") })
    }

    @Test fun torBoxNotCachedYet() {
        fake.on("POST", "/torrents/createtorrent", 200 to """{"success":true,"data":{"torrent_id":42}}""")
        fake.on("GET", "/torrents/mylist", 200 to """{"success":true,"data":{"id":42,"download_present":false,"download_finished":false,"download_state":"downloading","progress":0.34,"files":null}}""")
        try { service(Debrid.Kind.TORBOX).resolve(magnet, hash, Debrid.Want()) {}; fail<Unit>() } catch (p: Debrid.Problem) {
            assertTrue(p.notCached); assertTrue(p.message!!.contains("34%"), p.message)
        }
    }

    @Test fun torBoxBadKey() {
        // What api.torbox.app answers to a wrong key.
        fake.on("GET", "/user/me", 401 to """{"success":false,"error":"BAD_TOKEN","detail":"Your token is invalid or has expired. Please log in again or reset your token.","data":null}""")
        try { service(Debrid.Kind.TORBOX).account(); fail<Unit>() } catch (p: Debrid.Problem) { assertTrue(p.signedOut) }
    }

    @Test fun torBoxCodeSignIn() {
        // The start answer as api.torbox.app sends it.
        fake.on("GET", "/user/auth/device/start", 200 to """{"success":true,"error":null,"detail":"Successfully created your device code authorization.","data":{"device_code":"DC","code":"557036","interval":5,"expires_in":600,"verification_url":"https://torbox.app/oauth/device?app=StreamGoat","verification_url_complete":"https://torbox.app/oauth/device?app=StreamGoat&code=557036","friendly_verification_url":"https://tor.box/link"}}""")
        fake.on("POST", "/user/auth/device/token",
            400 to """{"success":false,"error":"DEVICE_CODE_NOT_USED","detail":"Not yet","data":null}""",
            200 to """{"success":true,"error":null,"detail":"ok","data":{"access_token":"TBKEY","token_type":"Bearer"}}""")
        val tb = service(Debrid.Kind.TORBOX)
        val code = tb.startCode()
        assertEquals("557036", code.code); assertEquals("https://tor.box/link", code.url)
        assertNull(tb.pollCode(code))
        assertEquals("TBKEY", tb.pollCode(code)!!.token)
    }

    // ---- AllDebrid ----

    @Test fun allDebridWalksTheFileTreeAndUnlocks() {
        fake.on("POST", "/v4/magnet/upload", 200 to """{"status":"success","data":{"magnets":[{"magnet":"$magnet","hash":"$hash","name":"Show","size":5,"ready":true,"id":123456}]}}""")
        fake.on("POST", "/v4/magnet/files", 200 to """{"status":"success","data":{"magnets":[{"id":123456,"files":[{"n":"Show S01","e":[{"n":"Show.S01E01.1080p.mkv","s":900,"l":"https://alldebrid.com/f/1"},{"n":"Extras","e":[{"n":"Show.S01E02.1080p.mkv","s":800,"l":"https://alldebrid.com/f/2"}]}]}]}]}}""")
        fake.on("POST", "/v4/link/unlock", 200 to """{"status":"success","data":{"link":"https://x.debrid.it/dl/abc/Show.S01E02.mkv","filename":"Show.S01E02.1080p.mkv","filesize":800}}""")
        val url = service(Debrid.Kind.ALLDEBRID).resolve(magnet, hash, Debrid.Want(season = 1, episode = 2)) {}
        assertEquals("https://x.debrid.it/dl/abc/Show.S01E02.mkv", url)
        assertTrue(fake.calls.any { it.contains("link/unlock link=https://alldebrid.com/f/2") })
    }

    @Test fun allDebridNotReady() {
        fake.on("POST", "/v4/magnet/upload", 200 to """{"status":"success","data":{"magnets":[{"hash":"$hash","ready":false,"id":7}]}}""")
        fake.on("POST", "/v4.1/magnet/status", 200 to """{"status":"success","data":{"magnets":{"id":7,"status":"Downloading","statusCode":1,"size":1000,"downloaded":250}}}""")
        try { service(Debrid.Kind.ALLDEBRID).resolve(magnet, hash, Debrid.Want()) {}; fail<Unit>() } catch (p: Debrid.Problem) {
            assertTrue(p.notCached); assertTrue(p.message!!.contains("25%"), p.message)
        }
    }

    @Test fun allDebridBadKeyAndPin() {
        // What api.alldebrid.com answers to a wrong key, and its PIN answers.
        fake.on("GET", "/v4/user", 200 to """{"status":"error","error":{"code":"AUTH_BAD_APIKEY","message":"The auth apikey is invalid"}}""")
        try { service(Debrid.Kind.ALLDEBRID).account(); fail<Unit>() } catch (p: Debrid.Problem) { assertTrue(p.signedOut) }
        fake.on("GET", "/v4.1/pin/get", 200 to """{"status":"success","data":{"pin":"TH59","check":"fed9","expires_in":600,"user_url":"https:\/\/alldebrid.com\/pin\/?pin=TH59","base_url":"https:\/\/alldebrid.com\/pin\/"}}""")
        fake.on("POST", "/v4/pin/check", 200 to """{"status":"success","data":{"activated":false,"expires_in":581}}""",
            200 to """{"status":"success","data":{"apikey":"ADKEY","activated":true,"expires_in":570}}""")
        val ad = service(Debrid.Kind.ALLDEBRID)
        val code = ad.startCode()
        assertEquals("TH59", code.code); assertEquals("https://alldebrid.com/pin/", code.url)
        assertNull(ad.pollCode(code))
        assertEquals("ADKEY", ad.pollCode(code)!!.token)
        assertTrue(fake.calls.any { it.contains("pin/check check=fed9&pin=TH59") })
    }

    // ---- Premiumize ----

    @Test fun premiumizeDirectLink() {
        fake.on("POST", "/api/cache/check", 200 to """{"status":"success","response":[true],"filename":["Show"],"filesize":["1700"]}""")
        fake.on("POST", "/api/transfer/directdl", 200 to """{"status":"success","content":[{"path":"Show/Show.S01E01.1080p.mkv","size":900,"link":"https://pm/1"},{"path":"Show/Show.S01E02.1080p.mkv","size":800,"link":"https://pm/2"}]}""")
        assertEquals("https://pm/2", service(Debrid.Kind.PREMIUMIZE).resolve(magnet, hash, Debrid.Want(fileName = "Show.S01E02.1080p.mkv")) {})
    }

    @Test fun premiumizeNotCachedAndBadKey() {
        fake.on("POST", "/api/cache/check", 200 to """{"status":"success","response":[false],"filename":[null],"filesize":[0]}""")
        try { service(Debrid.Kind.PREMIUMIZE).resolve(magnet, hash, Debrid.Want()) {}; fail<Unit>() } catch (p: Debrid.Problem) { assertTrue(p.notCached) }
        // What www.premiumize.me answers to a wrong key.
        fake.on("GET", "/api/account/info", 200 to """{"status":"error","message":"Not logged in.","code":"authentication_failed"}""")
        try { service(Debrid.Kind.PREMIUMIZE).account(); fail<Unit>() } catch (p: Debrid.Problem) { assertTrue(p.signedOut) }
    }

    // ---- Cloud library ----

    @Test fun torBoxCloudListsTorrentsUsenetAndWebAndLinksEach() {
        fake.on("GET", "/torrents/mylist", 200 to """{"success":true,"data":[{"id":11,"name":"Show S01","size":2000,"download_finished":true,
            "created_at":"2026-01-02T00:00:00Z","files":[{"id":0,"name":"Show S01/Show.S01E01.mkv","size":1000},{"id":1,"name":"Show S01/Show.S01E02.mkv","size":1000}]},
            {"id":12,"name":"Movie","size":5000,"download_finished":false,"progress":0.4,"files":[]}]}""")
        fake.on("GET", "/usenet/mylist", 200 to """{"success":true,"data":[{"id":21,"name":"Film.nzb","size":3000,"download_present":true,"files":[{"id":5,"name":"Film.mkv","size":3000}]}]}""")
        fake.on("GET", "/webdl/mylist", 403 to """{"success":false,"error":"PLAN_RESTRICTED_FEATURE"}""")
        val items = service(Debrid.Kind.TORBOX).cloud()
        assertEquals(listOf("11", "12", "21"), items.map { it.id })
        assertTrue(items[0].ready); assertEquals(2, items[0].files.size)
        assertEquals(false, items[1].ready); assertEquals(40, items[1].progress)
        assertEquals("usenet", items[2].type)
        fake.on("GET", "/usenet/requestdl", 200 to """{"success":true,"data":"https://cdn.torbox.app/film.mkv"}""")
        assertEquals("https://cdn.torbox.app/film.mkv", service(Debrid.Kind.TORBOX).cloudLink(items[2], items[2].files[0]))
        assertTrue(fake.calls.last().contains("usenet_id=21") && fake.calls.last().contains("file_id=5"))
    }

    @Test fun realDebridCloudReadsChosenFilesAndUnrestricts() {
        fake.on("GET", "/torrents?limit=100", 200 to """[{"id":"AB","filename":"Show S01","bytes":2000,"status":"downloaded","added":"2026-01-01T00:00:00.000Z"}]""")
        fake.on("GET", "/torrents/info/AB", 200 to """{"id":"AB","status":"downloaded","files":[{"id":1,"path":"/a.mkv","bytes":10,"selected":0},
            {"id":2,"path":"/b.mkv","bytes":20,"selected":1}],"links":["https://real-debrid.com/d/B"]}""")
        fake.on("POST", "/unrestrict/link", 200 to """{"download":"https://dl.real-debrid.com/b.mkv"}""")
        val rd = service(Debrid.Kind.REAL_DEBRID)
        val item = rd.cloud().single()
        val files = rd.cloudFiles(item)
        assertEquals(listOf("2"), files.map { it.id })
        assertEquals("https://dl.real-debrid.com/b.mkv", rd.cloudLink(item, files[0]))
    }

    @Test fun premiumizeCloudGroupsByFolder() {
        fake.on("GET", "/item/listall", 200 to """{"status":"success","files":[{"id":"1","name":"e1.mkv","path":"Show/e1.mkv","size":5,"link":"https://p/1"},
            {"id":"2","name":"e2.mkv","path":"Show/e2.mkv","size":6,"link":"https://p/2"},{"id":"3","name":"film.mp4","path":"film.mp4","size":9,"link":"https://p/3"}]}""")
        val items = service(Debrid.Kind.PREMIUMIZE).cloud().sortedBy { it.name }
        assertEquals(listOf("Show", "film.mp4"), items.map { it.name })
        assertEquals(2, items[0].files.size); assertEquals(11L, items[0].size)
        assertEquals("https://p/3", service(Debrid.Kind.PREMIUMIZE).cloudLink(items[1], items[1].files[0]))
    }

    // ---- Torrent results ----

    @Test fun readsSizesFromDescriptions() {
        assertEquals((12.3 * (1L shl 30)).toLong(), DebridResults.size("Show.S01E02.1080p\n👤 12 💾 12.3 GB ⚙️ ThePirateBay"))
        assertEquals(700L shl 20, DebridResults.size("Film 700 MB"))
        assertNull(DebridResults.size("no size here"))
    }

    // ---- In the app: which torrents are offered, and their order ----

    @Test fun torrentsNeedAServiceAndReadyOnesGoFirst() = kotlinx.coroutines.runBlocking {
        Platform.init()
        fun hex(c: Char) = c.toString().repeat(40)
        suspend fun link(name: String, url: String, q: Int) = com.lagradost.cloudstream3.utils.newExtractorLink("T", name, url,
            if (url.startsWith("magnet")) com.lagradost.cloudstream3.utils.ExtractorLinkType.MAGNET else com.lagradost.cloudstream3.utils.ExtractorLinkType.VIDEO) { quality = q }
        val ready = link("ready 💾 8 GB", Torrents.magnet(hex('a'), "a.mkv", emptyList(), 2), 1080)
        val not = link("not ready 💾 1 GB", Torrents.magnet(hex('b'), null, emptyList(), null), 1080)
        val direct = link("direct", "https://h/v.mp4", 720)
        Debrid.signOut()
        assertEquals(false, Torrents.viaDebrid(ready))
        assertNull(Torrents.tag(ready))

        fake.on("GET", "/user/me", 200 to """{"success":true,"data":{"email":"x","plan":1,"premium_expires_at":"2030-01-01T00:00:00Z"}}""")
        fake.on("GET", "/torrents/checkcached", 200 to """{"success":true,"data":{"${hex('a')}":{"name":"a"}}}""")
        try {
            Debrid.signInWithKey(Debrid.Kind.TORBOX, "tb-secret-4711")
            Debrid.checkCached(listOf(hex('a'), hex('b')))
            assertEquals("⚡ Cached", Torrents.tag(ready)); assertEquals("Not ready on TorBox", Torrents.tag(not))
            val ranked = Engine.rank(listOf(not, direct, ready)).sortedBy { Torrents.order(it) }
            assertEquals(listOf(ready, direct, not), ranked)
            Settings.debridOnlyCached = true
            assertEquals(listOf(ready, direct), DebridResults.arrange(ranked, Torrents::viaDebrid, Torrents::order))
            // The sign-in never leaves this computer in a backup.
            assertTrue("tb-secret-4711" !in Backup.export())
        } finally { Settings.debridOnlyCached = false; Debrid.signOut() }
    }
}
