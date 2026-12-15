package io.github.sherazi5110.cloudstream

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import io.github.sherazi5110.cloudstream.ui.AppRoot
import io.github.sherazi5110.cloudstream.ui.CloudStreamTheme
import io.github.sherazi5110.cloudstream.ui.Nav
import io.github.sherazi5110.cloudstream.ui.Screen
import io.github.sherazi5110.cloudstream.ui.Tab
import io.github.sherazi5110.cloudstream.ui.ThemeState
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.asImageBitmap
import io.github.sherazi5110.cloudstream.ui.GoatArt
import com.lagradost.cloudstream3.newMovieSearchResponse

/**
 * Pictures of the real Android screens, drawn on the computer (no phone or emulator):
 * ./gradlew :app:recordPaparazziDebug writes them to app/src/test/snapshots/images.
 */
class ScreenshotsTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Before
    fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        Nav.stack.clear()
        Nav.tab = Tab.HOME
        // The test device reports no touchscreen, which the app takes for a TV box: these are phones.
        io.github.sherazi5110.cloudstream.ui.tvForTests = false
    }

    @org.junit.After fun tearDown() { io.github.sherazi5110.cloudstream.ui.tvForTests = null }

    private fun shot(name: String) = paparazzi.snapshot(name) { WithActivityResults { CloudStreamTheme { AppRoot() } } }

    @Test fun phoneHome() { shot("phone-home") }

    /** Settings in Urdu: translated and laid out right to left. */
    @Test fun phoneSettingsUrdu() {
        I18n.use("ur", java.io.File("src/main/assets/i18n/ur.json").readText())
        try { Nav.tab = Tab.MORE; shot("phone-settings-urdu") } finally { I18n.use("en", null) }
    }

    @Test fun phoneSettings() { Nav.tab = Tab.MORE; shot("phone-settings") }

    @Test fun phoneAbout() { Nav.tab = Tab.MORE; Nav.stack.add(Screen.SettingsPage("ABOUT")); shot("phone-about") }

    @Test fun phonePlayerSettings() { Nav.tab = Tab.MORE; Nav.stack.add(Screen.SettingsPage("PLAYER")); shot("phone-player-settings") }

    @Test fun phoneSearch() { Nav.tab = Tab.SEARCH; Nav.searchQuery = ""; Nav.searchSubmitted = ""; shot("phone-search") }

    /** Typed but not searched yet: the box must show the typed text (7.2.0 showed the last search instead). */
    @Test fun phoneSearchTyping() { Nav.tab = Tab.SEARCH; Nav.searchQuery = "pixel"; Nav.searchSubmitted = ""; shot("phone-search-typing") }
}

/** Android TV: the icon rail and the settings beside it. */
class TvScreenshotsTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Before
    fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        Nav.stack.clear()
    }

    private fun shot(name: String) = paparazzi.snapshot(name) { WithActivityResults { CloudStreamTheme { AppRoot() } } }

    @Test fun tabletHome() { Nav.tab = Tab.HOME; shot("tablet-home") }

    @Test fun tabletSettings() { Nav.tab = Tab.MORE; shot("tablet-settings") }
}

/** Android TV at 1080p (960x540 to the app): the home banner must fit its title, plot and buttons below the top bar. */
class TvHomeBannerTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 1920, screenHeight = 1080,
        density = com.android.resources.Density.XHIGH, orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Before
    fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        Nav.stack.clear()
    }

    @Test
    fun banner() {
        val api = object : com.lagradost.cloudstream3.MainAPI() { override var name = "Eclipsia"; override val hasMainPage = true }
        val items = (1..6).map { i ->
            kotlinx.coroutines.runBlocking {
                api.newMovieSearchResponse("Resident Evil: The Final Chapter of a Long Title $i", "https://x/$i", com.lagradost.cloudstream3.TvType.Movie) { year = 2026 }
            }
        }
        val state = io.github.sherazi5110.cloudstream.ui.HomeState().apply {
            providers = listOf(api); this.api = api
            sections += Engine.HomeSection(0, api, com.lagradost.cloudstream3.MainPageData("Trending", ""),
                com.lagradost.cloudstream3.HomePageList("Trending", items))
        }
        paparazzi.snapshot("tv-home-banner") {
            CloudStreamTheme {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(io.github.sherazi5110.cloudstream.ui.Palette.background)) {
                    io.github.sherazi5110.cloudstream.ui.WideHome(state)
                    io.github.sherazi5110.cloudstream.ui.TopNav()
                }
            }
        }
    }
}

/** The phone's Home: greeting, section chips, "From …", the hero card and the floating bar. */
class PhoneHomeTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Test
    fun home() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        Nav.stack.clear(); Nav.tab = Tab.HOME
        val api = object : com.lagradost.cloudstream3.MainAPI() { override var name = "MovieBox"; override val hasMainPage = true }
        val items = (1..6).map { i ->
            kotlinx.coroutines.runBlocking { api.newMovieSearchResponse("The Odyssey $i", "https://x/$i", com.lagradost.cloudstream3.TvType.Movie) { year = 2026 } }
        }
        val state = io.github.sherazi5110.cloudstream.ui.HomeState().apply {
            providers = listOf(api); this.api = api
            sections += Engine.HomeSection(0, api, com.lagradost.cloudstream3.MainPageData("Popular", ""), com.lagradost.cloudstream3.HomePageList("Popular", items))
        }
        paparazzi.snapshot("phone-home-new") {
            CloudStreamTheme {
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.background(io.github.sherazi5110.cloudstream.ui.Palette.background)) {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) { io.github.sherazi5110.cloudstream.ui.PhoneHome(state) }
                    io.github.sherazi5110.cloudstream.ui.FloatingBar()
                }
            }
        }
    }
}

/** Sports in the reference's style: a live match with its goals, the week and a league list. */
class SportsCardsTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Test
    fun cards() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        fun side(n: String, s: String) = Sports.Side(n, n.take(3).uppercase(), null, s, false)
        val live = Sports.Match("1", "Football", "LaLiga", "Real Madrid at Barcelona", "in", "67'", 0L, "Camp Nou", null,
            listOf(side("Real Madrid", "1"), side("Barcelona", "2")), emptyList(), minute = 67)
        val later = Sports.Match("2", "Football", "LaLiga", "Sevilla at Elche", "pre", "", 1_773_420_000_000L, null, null,
            listOf(side("Sevilla", ""), side("Elche CF", "")), emptyList())
        val events = listOf(Sports.Event(23, 1, "Lewandowski · Barcelona", true), Sports.Event(41, 0, "Mbappé · Real Madrid", true), Sports.Event(60, 1, "Yamal · Barcelona", true))
        paparazzi.snapshot("sports-cards") { CloudStreamTheme { io.github.sherazi5110.cloudstream.ui.SportsShowcase(listOf(live, later), events) } }
    }
}

/** Stream Goat's profile pictures, as the profile editor shows them. */
class AvatarPicturesTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Test
    fun pictures() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        paparazzi.snapshot("avatar-pictures") {
            CloudStreamTheme {
                androidx.compose.foundation.layout.FlowRow(
                    androidx.compose.ui.Modifier.background(io.github.sherazi5110.cloudstream.ui.Palette.background).padding(12.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                ) {
                    io.github.sherazi5110.cloudstream.ui.Avatars.groups.flatMap { it.second }.forEach { io.github.sherazi5110.cloudstream.ui.Avatar(it, 64.dp) }
                    // An older profile's picture shows as one of the new avatars.
                    io.github.sherazi5110.cloudstream.ui.Avatar("art:goat-blue", 64.dp)
                }
            }
        }
    }
}

/** Syed Ali Hamza's goat artwork: the logo in both styles, intro frames and offline frames in the rainbow and an accent. */
class GoatArtTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Test
    fun artwork() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        val green = 0xFF22C55E.toInt()
        val rows = listOf(true to green, false to green, false to 0xFFE8194F.toInt())
        paparazzi.snapshot("goat-art") {
            CloudStreamTheme {
                androidx.compose.foundation.layout.Column(
                    androidx.compose.ui.Modifier.background(io.github.sherazi5110.cloudstream.ui.Palette.background).padding(8.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                ) {
                    rows.forEach { (rainbow, accent) ->
                        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
                            val pics = listOf(GoatArt.logo(240, rainbow, accent)) +
                                listOf(0, 5, 8).map { GoatArt.frame("eat", it, 240, rainbow, accent) } +
                                listOf(2, 5).map { GoatArt.frame("offline", it, 240, rainbow, accent) }
                            pics.forEach { b ->
                                androidx.compose.foundation.Image(b.asImageBitmap(), null, androidx.compose.ui.Modifier.size(62.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "Add from phone": how links are sorted, and the phone page, code check and sending over HTTP. */
class PhoneLinkTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test
    fun linksAreSortedAndSentWithTheCode() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        val k = PhoneLink.Kind.entries.associateBy { it }
        // Stremio add-ons, CloudStream repositories (link, cloudstreamrepo://, shortcode), playlists.
        org.junit.Assert.assertEquals(PhoneLink.Kind.STREMIO, PhoneLink.classify("https://torrentio.strem.fun/providers=yts/manifest.json"))
        org.junit.Assert.assertEquals(PhoneLink.Kind.STREMIO, PhoneLink.classify("stremio://v3-cinemeta.strem.io/manifest.json"))
        org.junit.Assert.assertEquals(PhoneLink.Kind.REPO, PhoneLink.classify("https://raw.githubusercontent.com/user/repo/builds/repo.json"))
        org.junit.Assert.assertEquals(PhoneLink.Kind.REPO, PhoneLink.classify("cloudstreamrepo://raw.githubusercontent.com/user/repo/builds/repo.json"))
        org.junit.Assert.assertEquals(PhoneLink.Kind.REPO, PhoneLink.classify("759"))
        org.junit.Assert.assertEquals(PhoneLink.Kind.REPO, PhoneLink.classify("!abc"))
        org.junit.Assert.assertEquals(PhoneLink.Kind.PLAYLIST, PhoneLink.classify("https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8"))
        org.junit.Assert.assertEquals(PhoneLink.Kind.UNKNOWN, PhoneLink.classify("https://example.org/some/addon/"))
        k.size

        PhoneLink.testAddress = java.net.InetAddress.getByName("127.0.0.1")
        try {
            org.junit.Assert.assertTrue(PhoneLink.start())
            val base = PhoneLink.address!!
            org.junit.Assert.assertTrue(PhoneLink.qrUrl!!.endsWith("/?c=" + PhoneLink.code))
            fun call(method: String, path: String, body: String? = null): Pair<Int, String> {
                val c = java.net.URL(base + path).openConnection() as java.net.HttpURLConnection
                c.requestMethod = method
                if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
                val code = c.responseCode
                val text = (if (code < 400) c.inputStream else c.errorStream).use { it.readBytes().decodeToString() }
                return code to text
            }
            // The phone's page.
            val (pageCode, page) = call("GET", "/?c=" + PhoneLink.code)
            org.junit.Assert.assertEquals(200, pageCode)
            org.junit.Assert.assertTrue(page.contains("Send to Stream Goat"))
            // A wrong code is refused; the right one sends every line, sorted.
            val wrong = if (PhoneLink.code == "0000") "1111" else "0000"
            org.junit.Assert.assertEquals(403, call("POST", "/send", """{"code":"$wrong","text":"759"}""").first)
            val (ok, sent) = call("POST", "/send", """{"code":"${PhoneLink.code}","text":"https://a.example/manifest.json\n759\n"}""")
            org.junit.Assert.assertEquals(200, ok)
            val items = org.json.JSONObject(sent).getJSONArray("items")
            org.junit.Assert.assertEquals(2, items.length())
            org.junit.Assert.assertEquals("Stremio add-on", items.getJSONObject(0).getString("kind"))
            org.junit.Assert.assertEquals("CloudStream repository", items.getJSONObject(1).getString("kind"))
            org.junit.Assert.assertEquals(404, call("GET", "/other").first)
            // Five wrong codes in a row change the code (guessing isn't practical).
            val before = PhoneLink.code
            repeat(5) { call("POST", "/send", """{"code":"x","text":"759"}""") }
            org.junit.Assert.assertNotEquals(before, PhoneLink.code)
        } finally {
            PhoneLink.stop()
            PhoneLink.testAddress = null
        }
    }
}

/** "Add from phone" on a 1080p TV: the QR code, the address and code, and a link waiting to be added. */
class AddFromPhoneScreenTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 1920, screenHeight = 1080,
        density = com.android.resources.Density.XHIGH, orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Test
    fun tv() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        PhoneLink.testAddress = java.net.InetAddress.getByName("127.0.0.1")
        PhoneLink.fixedCode = "4821"
        PhoneLink.received.clear()
        PhoneLink.received += PhoneLink.Received(1, "https://torrentio.strem.fun/lite/manifest.json", PhoneLink.Kind.STREMIO)
        PhoneLink.received += PhoneLink.Received(2, "https://raw.githubusercontent.com/user/repo/builds/repo.json", PhoneLink.Kind.REPO,
            PhoneLink.ADDED, "Example repo: open it to install its extensions", "https://raw.githubusercontent.com/user/repo/builds/repo.json", "Example repo")
        try {
            paparazzi.snapshot("add-from-phone") {
                CloudStreamTheme {
                    androidx.compose.runtime.CompositionLocalProvider(io.github.sherazi5110.cloudstream.ui.LocalWide provides true) {
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(io.github.sherazi5110.cloudstream.ui.Palette.background)) {
                            io.github.sherazi5110.cloudstream.ui.AddFromPhoneScreen()
                        }
                    }
                }
            }
        } finally {
            PhoneLink.stop(); PhoneLink.testAddress = null; PhoneLink.fixedCode = null; PhoneLink.received.clear()
        }
    }
}

/** After a crash, the next start shows what went wrong (Copy / Share), readable on a TV. */
class CrashDialogTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 1920, screenHeight = 1080,
        orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Before
    fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        Nav.stack.clear()
    }

    @Test
    fun crashReport() {
        CrashReport.pending = """
            Stream Goat closed because of an error
            Stream Goat 8.0.1 on Amazon AFTMM, Android 9 (API 28), armeabi-v7a
            When: 2026-11-14 10:58:12
            Was playing: AniList: Frieren (Episode 1); source Gravix [M3U8] from 127.0.0.1
            Thread: main

            java.lang.IllegalStateException: example
            	at org.videolan.libvlc.AWindow.attachViews(AWindow.java:224)
            	at io.github.sherazi5110.cloudstream.player.PlayerController.play(PlayerController.kt:222)
        """.trimIndent()
        paparazzi.snapshot("crash-dialog") { CloudStreamTheme { io.github.sherazi5110.cloudstream.ui.CrashDialog() } }
        CrashReport.pending = null
    }
}

/** Google Drive sign-in on a 1080p TV: the code to enter at google.com/device, readable from the sofa, with a QR code. */
class CloudSignInTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 1920, screenHeight = 1080,
        orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Before
    fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
    }

    @Test
    fun signInCode() {
        val signIn = CloudBackup.SignIn("GQV-XHF-RNL", "https://www.google.com/device", "dev", 5, Long.MAX_VALUE)
        paparazzi.snapshot("cloud-sign-in") {
            CloudStreamTheme {
                io.github.sherazi5110.cloudstream.ui.SimpleDialog("Sign in with Google", {}) {
                    io.github.sherazi5110.cloudstream.ui.SignInBody(signIn, null, tv = true)
                }
            }
        }
    }

    @Test
    fun signInCodePhone() {
        val signIn = CloudBackup.SignIn("GQV-XHF-RNL", "https://www.google.com/device", "dev", 5, Long.MAX_VALUE)
        paparazzi.snapshot("cloud-sign-in-phone") {
            CloudStreamTheme {
                io.github.sherazi5110.cloudstream.ui.SimpleDialog("Sign in with Google", {}) {
                    io.github.sherazi5110.cloudstream.ui.SignInBody(signIn, null, tv = false)
                }
            }
        }
    }
}

/**
 * An extension listing the same title twice in a Home row once closed the app ("Key … was already used"; reported
 * from a Lenovo tablet with an aoneroom extension). The row must show both, and keys must stay unique.
 */
class DuplicateItemsTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Before
    fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
    }

    @Test
    fun keysStayUnique() {
        val keys = io.github.sherazi5110.cloudstream.ui.uniqueKeys(listOf("a", "b", "a", "a#2", "a")) { it }
        org.junit.Assert.assertEquals(listOf("a", "b", "a#2", "a#2#2", "a#3"), keys)
        org.junit.Assert.assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun homeRowWithTheSameTitleTwice() {
        val api = object : com.lagradost.cloudstream3.MainAPI() { override var name = "Test"; override var mainUrl = "https://example.com" }
        val url = "https://api3.aoneroom.com/2034847458500429816"
        val item = api.newMovieSearchResponse("Same title", url, com.lagradost.cloudstream3.TvType.Movie)
        val other = api.newMovieSearchResponse("Other title", "https://example.com/other", com.lagradost.cloudstream3.TvType.Movie)
        val section = io.github.sherazi5110.cloudstream.Engine.HomeSection(0, api, com.lagradost.cloudstream3.MainPageData("Trending", ""),
            com.lagradost.cloudstream3.HomePageList("Trending", listOf(item, other, item)))
        paparazzi.snapshot("home-row-duplicates") {
            CloudStreamTheme { io.github.sherazi5110.cloudstream.ui.CatalogRow(section, 112.dp) }
        }
    }
}

/** Search with recent searches (this profile's), to search again with one tap. */
class RecentSearchesTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Before
    fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
    }

    @Test
    fun newestFirstWithoutRepeats() {
        var list = emptyList<String>()
        listOf("Frieren", "Heart of the Beast", "frieren ", "Student of the Year").forEach { list = SearchHistory.merge(list, it) }
        org.junit.Assert.assertEquals(listOf("Student of the Year", "frieren", "Heart of the Beast"), list)
        org.junit.Assert.assertEquals(20, (1..30).fold(emptyList<String>()) { l, n -> SearchHistory.merge(l, "q$n") }.size)
    }

    @Test
    fun recentSearches() {
        paparazzi.snapshot("search-recent") {
            CloudStreamTheme {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(io.github.sherazi5110.cloudstream.ui.Palette.background)) {
                    io.github.sherazi5110.cloudstream.ui.RecentSearches({}, listOf("Student of the Year", "Frieren", "Heart of the Beast")) {}
                }
            }
        }
    }
}

/** The sources panel on a tablet: whole names, search and language/quality chips. */
class SourcesPanelTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Before
    fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
    }

    @Test
    fun sources() {
        val links = kotlinx.coroutines.runBlocking {
            listOf(
                "🐧 PenguPlay 🧊 1080p • 2Peckle · 🍿 A Dog's Perfect Christmas (2026) 🎞 1080p WEB-DL [Hindi DD5.1 + English] Dual Audio x264",
                "🐧 PenguPlay 🧊 1080p • 4KHDHub · R2 · 🍿 A Dog's Perfect Christmas (2026) 🎞 1080p NF WEB-DL English DDP5.1 HEVC",
                "🐧 PenguPlay 🧊 1080p • Cinejoy · Lisbon · 🍿 A Dog's Perfect Christmas (2026) Hindi 720p HDRip",
                "🐧 PenguPlay 🧊 1080p • Obejrzyj · 🍿 O psie, który uratował święta 🎞 1080p • Polski lektor",
                "🐧 PenguPlay 🧊 2160p • VegaMovies · FSL · 🍿 A Dog's Perfect Christmas (2026) 4K HDR Multi Audio [Hindi + Tamil + Telugu + English]",
            ).mapIndexed { i, name ->
                com.lagradost.cloudstream3.utils.newExtractorLink("PenguPlay", name, "https://example.com/$i.m3u8",
                    if (i % 2 == 0) com.lagradost.cloudstream3.utils.ExtractorLinkType.M3U8 else com.lagradost.cloudstream3.utils.ExtractorLinkType.VIDEO) {
                    quality = if (i == 4) 2160 else 1080
                }
            }
        }
        paparazzi.snapshot("sources-panel") {
            CloudStreamTheme {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color(0xFF101018))) {
                    io.github.sherazi5110.cloudstream.ui.SourcesPanel(links, links[1].url, searching = true, onPick = {}, onClose = {})
                }
            }
        }
    }
}

/** The Extensions page's header: the two kinds as a switch, the buttons apart from it. */
class ExtensionsPageTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Before
    fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
    }

    @Test
    fun extensions() {
        paparazzi.snapshot("extensions-page") {
            // The file picker needs an activity's result registry; a do-nothing one is enough for a picture.
            val registry = object : androidx.activity.result.ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>, input: I,
                                             options: androidx.core.app.ActivityOptionsCompat?) = Unit
            }
            val owner = object : androidx.activity.result.ActivityResultRegistryOwner { override val activityResultRegistry = registry }
            androidx.compose.runtime.CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides owner) {
                CloudStreamTheme { io.github.sherazi5110.cloudstream.ui.ExtensionsScreen() }
            }
        }
    }
}


/** The app always runs in an activity; Paparazzi has none, and screens with a voice button need its result registry. */
@androidx.compose.runtime.Composable
internal fun WithActivityResults(content: @androidx.compose.runtime.Composable () -> Unit) {
    val owner = androidx.compose.runtime.remember {
        object : androidx.activity.result.ActivityResultRegistryOwner {
            override val activityResultRegistry = object : androidx.activity.result.ActivityResultRegistry() {
                override fun <I, O> onLaunch(requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>,
                    input: I, options: androidx.core.app.ActivityOptionsCompat?) = Unit
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides owner) { content() }
}

/** The "Join our Reddit community" banner on a phone and on a 1080p TV. */
class CommunityBannerTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Test fun phone() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        paparazzi.snapshot("community-phone") {
            CloudStreamTheme {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xCC000000)),
                    contentAlignment = androidx.compose.ui.Alignment.Center) {
                    io.github.sherazi5110.cloudstream.ui.CommunityCard(false, {}, {}, {})
                }
            }
        }
    }
}

class TvCommunityBannerTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 1920, screenHeight = 1080,
        density = com.android.resources.Density.XHIGH, orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Test fun tv() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        paparazzi.snapshot("community-tv") {
            CloudStreamTheme {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xCC000000)),
                    contentAlignment = androidx.compose.ui.Alignment.Center) {
                    io.github.sherazi5110.cloudstream.ui.CommunityCard(true, {}, {}, {})
                }
            }
        }
    }
}

/** Live TV's channel list on a tablet (categories with counts, compact rows, preview and channel info). */
class LiveListLayoutTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Test fun tablet() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        io.github.sherazi5110.cloudstream.ui.tvForTests = false
        val names = listOf("Cricket Gold", "Crime 360", "Crime 360", "Crime Scene TV", "Crime Scene TV", "Crimen Y Historia", "Crímenes Reales", "Curro Jimenez", "Daystar Español", "Daystar Español", "Dateline 24/7", "Deal or No Deal")
        val list = names.mapIndexed { i, n -> LiveTv.Channel("k$i", "s", n, null, if (i % 2 == 0) "United States" else "Canada", "http://x/$i.m3u8", number = 1778 + i) }
        val merged = LiveTv.mergeSame(list)
        try {
            paparazzi.snapshot("live-list-tablet") {
                CloudStreamTheme {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(io.github.sherazi5110.cloudstream.ui.Palette.background)) {
                        io.github.sherazi5110.cloudstream.ui.LiveChannelList(merged, listOf("All", "★ Favourites", "United States", "Canada"),
                            mapOf("All" to merged.size, "★ Favourites" to 1, "United States" to 6, "Canada" to 4), "All", {}, setOf("k3"),
                            { it.number }, System.currentTimeMillis(), 0, { androidx.compose.material3.Text("  [search row]") }, {}, {})
                    }
                }
            }
        } finally { io.github.sherazi5110.cloudstream.ui.tvForTests = null }
    }
}

/** Live TV's channel list on a phone (filter chips, the list; a tap opens the channel's panel from the bottom). */
class LiveListPhoneTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Test fun phone() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        io.github.sherazi5110.cloudstream.ui.tvForTests = false
        val list = listOf("00s Replay", "48 Hours", "5 Cops", "5 Emergency Rescue", "80s Rewind", "Crime 360").mapIndexed { i, n ->
            LiveTv.Channel("k$i", "s", n, null, "United States", "http://x/$i.m3u8", number = 160 + i) }
        try {
            paparazzi.snapshot("live-list-phone") {
                CloudStreamTheme {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(io.github.sherazi5110.cloudstream.ui.Palette.background)) {
                        io.github.sherazi5110.cloudstream.ui.LiveChannelList(list, listOf("All", "★ Favourites", "United States"),
                            mapOf("All" to list.size, "★ Favourites" to 1, "United States" to 6), "All", {}, setOf("k4"),
                            { it.number }, System.currentTimeMillis(), 0, { androidx.compose.material3.Text("  [search row]") }, {}, {}, phone = true)
                    }
                }
            }
        } finally { io.github.sherazi5110.cloudstream.ui.tvForTests = null }
    }
}

/** The donation pop-up shown at every start, on a TV and on a phone. */
class DonateBannerTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 1920, screenHeight = 1080,
        density = com.android.resources.Density.XHIGH, orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Test fun tv() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        paparazzi.snapshot("donate-tv") {
            CloudStreamTheme {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xCC000000)),
                    contentAlignment = androidx.compose.ui.Alignment.Center) {
                    io.github.sherazi5110.cloudstream.ui.DonateCard(true, {}, {})
                }
            }
        }
    }
}

class DonateBannerPhoneTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Test fun phone() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        paparazzi.snapshot("donate-phone") {
            CloudStreamTheme {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xCC000000)),
                    contentAlignment = androidx.compose.ui.Alignment.Center) {
                    io.github.sherazi5110.cloudstream.ui.DonateCard(false, {}, {})
                }
            }
        }
    }
}

class PodcastsTabTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 2360, screenHeight = 1490,
        density = com.android.resources.Density.XHIGH, orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Test fun tablet() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        // As the app does at start (Yt.init): the YouTube row's request fails here, with no network.
        io.reactivex.rxjava3.plugins.RxJavaPlugins.setErrorHandler { }
        io.github.sherazi5110.cloudstream.ui.tvForTests = false
        try {
            paparazzi.snapshot("podcasts-tablet") {
                CloudStreamTheme {
                    androidx.compose.runtime.CompositionLocalProvider(io.github.sherazi5110.cloudstream.ui.LocalWide provides true) {
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(io.github.sherazi5110.cloudstream.ui.Palette.background)) {
                            io.github.sherazi5110.cloudstream.ui.PodcastsScreen()
                        }
                    }
                }
            }
        } finally { io.github.sherazi5110.cloudstream.ui.tvForTests = null }
    }
}

/** The phone podcast player open on half the screen (a phone-sized window): tabs, room for subtitles, every control. */
class PodcastsPhoneTest {
    // A small phone-sized window (a tablet's floating window, about 280 × 560 dp): everything must still fit.
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 560, screenHeight = 1120,
        density = com.android.resources.Density.XHIGH), maxPercentDifference = 0.1)

    @Suppress("UNCHECKED_CAST")
    private fun setState(owner: Any, name: String, value: Any?) {
        val f = owner.javaClass.getDeclaredField("$name\$delegate").apply { isAccessible = true }
        (f.get(owner) as androidx.compose.runtime.MutableState<Any?>).value = value
    }

    @Test fun phonePlayer() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        io.reactivex.rxjava3.plugins.RxJavaPlugins.setErrorHandler { }
        io.github.sherazi5110.cloudstream.ui.tvForTests = false
        val show = Podcasts.Show(1, "Casefile True Crime", "Casefile Presents", null, null, "True Crime")
        setState(PodcastPlayer, "show", show)
        setState(PodcastPlayer, "episode", Podcasts.Episode("g", "Case 360: Lieth Von Stein", "Notes", 0, 4843, "https://example.invalid/a.mp3", null, null))
        val ui = Class.forName("io.github.sherazi5110.cloudstream.ui.PodcastUi").getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)!!
        setState(ui, "sheet", true)
        try {
            paparazzi.snapshot("podcasts-phone-player") {
                CloudStreamTheme {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(io.github.sherazi5110.cloudstream.ui.Palette.background)) {
                        io.github.sherazi5110.cloudstream.ui.PodcastsScreen()
                    }
                }
            }
        } finally { io.github.sherazi5110.cloudstream.ui.tvForTests = null; setState(PodcastPlayer, "episode", null); setState(ui, "sheet", false) }
    }
}
