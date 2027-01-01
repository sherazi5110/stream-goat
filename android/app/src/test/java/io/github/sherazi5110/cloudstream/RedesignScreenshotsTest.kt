package io.github.sherazi5110.cloudstream

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import io.github.sherazi5110.cloudstream.ui.AppRoot
import io.github.sherazi5110.cloudstream.ui.CloudStreamTheme
import io.github.sherazi5110.cloudstream.ui.MusicUi
import io.github.sherazi5110.cloudstream.ui.Nav
import io.github.sherazi5110.cloudstream.ui.Screen
import io.github.sherazi5110.cloudstream.ui.Tab
import io.github.sherazi5110.cloudstream.ui.ThemeState
import io.github.sherazi5110.cloudstream.yt.Yt
import io.github.sherazi5110.cloudstream.yt.YtMusic
import coil3.asImage
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The YouTube and Music screens on a TV, a tablet and a phone, with sample songs and videos (no internet): pictures
 * from ART_DIR when it's set (file names in the addresses below), grey boxes otherwise.
 * ./gradlew :app:recordPaparazziDebug --tests '*RedesignScreenshotsTest*'
 */
abstract class RedesignShots(device: DeviceConfig, private val tv: Boolean) {
    init { io.github.sherazi5110.cloudstream.Extras.openForTests(true) }
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = device, maxPercentDifference = 0.1)

    private val art = System.getenv("ART_DIR")?.let { java.io.File(it) }?.takeIf { it.isDirectory }

    private val grey by lazy { android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3A3A48.toInt()) } }

    @OptIn(coil3.annotation.ExperimentalCoilApi::class)
    private val pictures = coil3.compose.AsyncImagePreviewHandler { request ->
        val name = Regex("(song\\d+|vid\\d+|hero|weeknd)").find(request.data.toString())?.value
        val file = art?.let { java.io.File(it, "$name.jpg") }?.takeIf { it.exists() }
        (file?.let { bitmapOf(it) } ?: grey).asImage()
    }

    @Before
    fun setUp() {
        // The YouTube engine looks for an account on its own thread, which these drawings don't have: not the page's fault.
        io.reactivex.rxjava3.plugins.RxJavaPlugins.setErrorHandler { }
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        // The look in the screenshots you sent: glass, rose accent.
        look("mode", if (System.getenv("AMOLED") != null) io.github.sherazi5110.cloudstream.ui.ThemeMode.AMOLED else io.github.sherazi5110.cloudstream.ui.ThemeMode.GLASS)
        look("accentHex", "#F43F5E")
        Nav.stack.clear()
        io.github.sherazi5110.cloudstream.ui.tvForTests = tv
        io.github.sherazi5110.cloudstream.ui.ytOfflineForTests = true
    }

    /** A JPEG as a Bitmap, read with the JVM's own decoder (layoutlib's gave nothing). */
    private fun bitmapOf(f: java.io.File): android.graphics.Bitmap? = runCatching {
        // Through reflection: the Android classpath the test compiles against hides javax.imageio.
        val img = Class.forName("javax.imageio.ImageIO").getMethod("read", java.io.File::class.java).invoke(null, f)
        val c = img.javaClass
        val w = c.getMethod("getWidth").invoke(img) as Int
        val h = c.getMethod("getHeight").invoke(img) as Int
        val px = c.getMethod("getRGB", Int::class.java, Int::class.java, Int::class.java, Int::class.java, IntArray::class.java, Int::class.java, Int::class.java)
            .invoke(img, 0, 0, w, h, null, 0, w) as IntArray
        android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888)
    }.getOrNull()

    /** Sets a theme value without saving it (the test has no settings storage). */
    @Suppress("UNCHECKED_CAST")
    private fun look(name: String, value: Any) {
        val f = ThemeState::class.java.getDeclaredField("$name\$delegate").apply { isAccessible = true }
        (f.get(ThemeState) as androidx.compose.runtime.MutableState<Any>).value = value
    }

    @After
    fun tearDown() {
        io.github.sherazi5110.cloudstream.ui.tvForTests = null
        Music.showForTests(null, emptyList(), 0, emptyList(), emptyList()); MusicUi.playerOpen = false; MusicUi.lyricsFull = false; MusicUi.lyricsFor = null
        PhoneLink.testAddress = null; PhoneLink.fixedCode = null
    }

    protected fun addLyrics() {
        PhoneLink.testAddress = java.net.InetAddress.getByName("127.0.0.1"); PhoneLink.fixedCode = "4821"
        MusicUi.lyricsFor = Music.current
    }

    @OptIn(coil3.annotation.ExperimentalCoilApi::class)
    protected fun shot(name: String) = paparazzi.snapshot(name) {
        androidx.compose.runtime.CompositionLocalProvider(coil3.compose.LocalAsyncImagePreviewHandler provides pictures,
            androidx.compose.ui.platform.LocalInspectionMode provides true) {
            io.github.sherazi5110.cloudstream.ui.TvScale { WithActivityResults { CloudStreamTheme { AppRoot() } } }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun set(owner: Any, name: String, value: Any?) {
        val f = owner.javaClass.getDeclaredField("$name\$delegate").apply { isAccessible = true }
        (f.get(owner) as androidx.compose.runtime.MutableState<Any?>).value = value
    }

    protected fun setupPodcast(open: Boolean) {
        Nav.tab = Tab.PODCASTS
        set(PodcastPlayer, "show", Podcasts.Show(1, "The Daily Tech", "Tech Media", "song3", null, null))
        set(PodcastPlayer, "episode", Podcasts.Episode("e1", "Why everyone is building AI glasses this year", "What changed, who is making them and what they cost.",
            0L, 3125, "", null, "song3"))
        set(PodcastPlayer, "position", 1_240_000L); set(PodcastPlayer, "duration", 3_125_000L)
        io.github.sherazi5110.cloudstream.ui.podcastForTests(open)
    }

    /** The next test class would find the video still playing. */
    @org.junit.After fun forgetVideo() = set(io.github.sherazi5110.cloudstream.ui.YtSession, "item", null)

    protected fun setupYoutubePill() {
        setupYoutube()
        val yt = io.github.sherazi5110.cloudstream.ui.YtSession
        set(yt, "item", video("vid4", "Shakira - Soltera (Official Video)", "Shakira • 40M views", 205_000))
        set(yt, "position", 80_000L); set(yt, "duration", 205_000L)
    }

    protected fun setupSports(query: String = "") {
        Nav.tab = Tab.SPORTS
        val now = System.currentTimeMillis()
        fun side(n: String, s: String?, w: Boolean = false) = Sports.Side(n, n.take(3).uppercase(), null, s, w)
        fun m(id: String, league: String, lid: String, a: String, b: String, state: String, at: Long, sa: String? = null, sb: String? = null, min: Int? = null, group: String = "Football") =
            Sports.Match(id, group, league, "$a at $b", state, if (state == "in") "$min'" else if (state == "post") "FT" else "", at, null, null,
                listOf(side(a, sa, (sa ?: "0") > (sb ?: "0")), side(b, sb)), emptyList(), minute = min, leagueId = lid)
        val h = 3600_000L
        io.github.sherazi5110.cloudstream.ui.sportsForTests(listOf(
            m("1", "Premier League", "eng.1", "Arsenal", "Chelsea", "in", now - h, "2", "1", 67),
            m("2", "LaLiga", "esp.1", "Real Madrid", "Barcelona", "in", now - h / 2, "0", "0", 31),
            m("3", "Serie A", "ita.1", "Inter Milan", "Juventus", "in", now - h, "1", "1", 72),
            m("4", "Premier League", "eng.1", "Liverpool", "Manchester City", "pre", now + 2 * h),
            m("5", "Premier League", "eng.1", "Tottenham", "Newcastle", "post", now - 4 * h, "3", "2"),
            m("6", "Bundesliga", "ger.1", "Bayern Munich", "Dortmund", "pre", now + 3 * h),
            m("7", "Saudi Pro League", "ksa.1", "Al Nassr", "Al Hilal", "pre", now + 4 * h),
            m("8", "MLS", "usa.1", "Inter Miami", "LA Galaxy", "pre", now + 5 * h),
            m("9", "Champions League", "uefa.champions", "PSG", "Manchester City", "post", now - 5 * h, "1", "2"),
            m("10", "NBA", "nba", "Lakers", "Celtics", "pre", now + 6 * h, group = "Basketball"),
        ), query)
        io.github.sherazi5110.cloudstream.ui.SportsFavourites.setForTests(setOf("eng.1", "esp.1"), setOf("Arsenal", "Real Madrid"))
    }

    private fun video(id: String, title: String, sub: String, ms: Long = 0, live: Boolean = false) =
        Yt.videoItem(id, title, sub, null, ms).copy(live = live)

    protected fun setupYoutube() {
        Nav.tab = Tab.YOUTUBE
        io.github.sherazi5110.cloudstream.ui.ytHomeForTests(listOf(
            Yt.Row("Live now: News", listOf(
                video("vid0", "Watch ABC NEWS Australia live | ABC NEWS", "ABC News (Australia) • 1.6K watching", live = true),
                video("vid1", "7NEWS LIVE | Australian News, Headlines & Top Stories 24/7", "7NEWS Australia • 197 watching", live = true),
                video("vid5", "Shahbaz Qalandar", "Fanna fi Allah • 18M views • 11 years ago", 530_000)), null),
            Yt.Row("Top 20 music videos in your region", listOf(
                video("vid2", "Mariah Carey - All I Want for Christmas Is You", "Mariah Carey • 1.2B views", 241_000),
                video("vid3", "Wham! - Last Christmas (4K)", "Wham! • 900M views", 268_000),
                video("vid4", "Shakira - Soltera (Official Video)", "Shakira • 40M views • 2 weeks ago", 205_000),
                video("vid5", "Shahbaz Qalandar (Live)", "Fanna fi Allah • 2M views", 610_000)), null),
            Yt.Row("", listOf(
                video("vid4", "Inside the London tailor's shop that dressed Jinnah", "Pakistan TV Digital • 117K views • 2 days ago", 246_000),
                video("vid0", "An Indian kid and a Japanese kid swap lives for one day", "Map vs Globe • 944K views • 2 days ago", 382_000),
                video("vid1", "Monsoon Songs Hindi 24/7 Station", "Sony Music India • 50 watching", live = true),
                video("vid2", "Best of Bollywood & Indie Pop Music Videos", "Universal Music India • 80 watching", live = true)), null),
        ))
    }

    private fun song(i: Int, title: String, artist: String, art: String = "song$i") =
        Music.Track("https://www.youtube.com/watch?v=song$i", title, artist, "https://art.test/$art.jpg", 218)

    protected fun setupMusic(playing: Boolean = true) {
        Nav.tab = Tab.MUSIC
        MusicUi.page = "home"; MusicUi.searching = false; MusicUi.mood = null; MusicUi.openList = null
        val names = listOf("Rock on the Road" to "AC/DC, Tom Petty, Bruce Springsteen", "Classic Rock Summer" to "John Mellencamp, Bruce Springsteen",
            "Campfire Classics" to "Jack Johnson, Pink Floyd", "Feel-Good Hip Hop" to "Drake, Tyla, Bad Bunny", "All-Time Summer Jams" to "Post Malone, Sabrina Carpenter",
            "'90s Summer Sounds" to "The Notorious B.I.G., Ace of Base", "'80s Summer Grooves" to "Michael Jackson, Prince", "'10s Party" to "Calvin Harris, Rihanna",
            "Summer Party" to "Dua Lipa, Katy Perry", "The Happiest Pop" to "Dua Lipa, Ed Sheeran", "Classic Easy Rock" to "Crosby, Stills & Nash",
            "It's a Beautiful Day" to "George Ezra, The Fray", "Mellow Pop Classics" to "Avril Lavigne, Ed Sheeran", "Relaxing 80s Rock" to "The Police, Huey Lewis",
            "Blissful Indie" to "Beach House, The xx", "Chill R&B" to "Summer Walker, SZA", "Kick-Back Country" to "Luke Combs, Zach Bryan",
            "Gentle Piano" to "Chad Lawson, The Chillest", "deep chill" to "Kasbo, Ben Böhmer", "Lofi Loft" to "Evil Needle, Brenk Sinatra")
        val songs = names.mapIndexed { i, (t, a) -> song(i, t, a) }
        val shelves = listOf(
            YtMusic.Shelf("Summer Rhythms", emptyList(), songs.take(10).mapIndexed { i, t -> YtMusic.Card(t.title, t.artist, t.thumbnail, if (i == 0) "VLhero" else "VL$i", null) }
                .let { listOf(YtMusic.Card("Rock on the Road", "AC/DC, Tom Petty And The Heartbreakers, Bruce Springsteen, Foo Fighters", "https://art.test/hero.jpg", "VLhero", null)) + it.drop(1) }),
            YtMusic.Shelf("Take it easy", songs.drop(10), emptyList()),
        )
        val now = song(99, "Can't Feel My Face (Official Video)", "The Weeknd", "weeknd")
        Lyrics.putForTests(now.url, listOf("And I know she'll be the death of me", "At least we'll both be numb", "And she'll always get the best of me",
            "The worst is yet to come", "But at least we'll both be beautiful and stay forever young", "This I know, yeah, this I know",
            "She told me, \"Don't worry about it\"", "She told me, \"Don't worry no more\"", "We both know we can't go without it",
            "She told me, \"You'll never be alone\", oh, oh, woo", "I can't feel my face when I'm with you", "But I love it, but I love it, oh",
            "I can't feel my face when I'm with you", "But I love it, but I love it, oh").mapIndexed { i, l -> Lyrics.Line(i * 4000L, l) })
        Music.showForTests(now.takeIf { playing }, listOf(now) + songs.drop(10), 21_600, songs.take(8), shelves)
    }

    /** A song with lyrics someone added: Urdu, two rows a line, starting at the right. */
    protected fun setupUrdu(big: Boolean = false, lyrics: String = """
            2
            00:00:49,000 --> 00:01:30,000
            جے پیدا نہ ہوندے علی کعبے اندر
            تے اللہ دے گھر وچ عبادت نہ ہوندی

            3
            00:01:34,000 --> 00:02:16,000
            [غیر واضح تلاوت]

            7
            00:06:30,000 --> 00:06:51,000
            امیر بھی ہے اور دستگیر بھی ہے
            نبی کا بازو بھی ہے، وزیر بھی ہے

            8
            00:06:52,000 --> 00:07:35,000
            علی تو کعبے میں پیدا ہوئے، کیا کہنا
            علی علی مولا علی

            9
            00:07:36,000 --> 00:08:07,000
            اُس خدا کی قسم جسے علی نہیں ملتے، خدا نہیں ملتا""".trimIndent()) {
        setupMusic()
        val song = Music.Track("https://www.youtube.com/watch?v=song98", "MANQABAT MAULA ALI A.S (Ali Kabey Andar)", "Visaal e Yaar", "https://art.test/song4.jpg", 1776)
        Lyrics.putForTests(song.url, Lyrics.read(lyrics))
        Music.showForTests(song, listOf(song), 405_000, emptyList(), emptyList())
        MusicUi.playerOpen = true; MusicUi.playerTab = "lyrics"; MusicUi.lyricsFull = big
    }
}

private val TV = DeviceConfig.NEXUS_10.copy(screenWidth = 1920, screenHeight = 1080,
    density = com.android.resources.Density.XHIGH, orientation = com.android.resources.ScreenOrientation.LANDSCAPE)
private val TABLET = DeviceConfig.NEXUS_10.copy(orientation = com.android.resources.ScreenOrientation.LANDSCAPE)

class RedesignTvTest : RedesignShots(TV, tv = true) {
    @Test fun youtube() { setupYoutube(); shot("tv-youtube") }
    @Test fun musicHome() { setupMusic(); shot("tv-music-home") }
    @Test fun musicPlayer() { setupMusic(); MusicUi.playerOpen = true; MusicUi.playerTab = "lyrics"; shot("tv-music-player") }
    @Test fun musicLyrics() { setupMusic(); MusicUi.playerOpen = true; MusicUi.lyricsFull = true; shot("tv-music-lyrics") }
    @Test fun musicSettings() { setupMusic(false); Nav.tab = Tab.MORE; Nav.stack.add(Screen.SettingsPage("MUSIC")); shot("tv-music-settings") }
    @Test fun musicUrdu() { setupUrdu(big = true); shot("tv-music-urdu") }
    @Test fun musicLyricsAdd() { setupUrdu(lyrics = ""); addLyrics(); shot("tv-music-lyrics-add") }
    @Test fun sports() { setupSports(); shot("tv-sports") }
    @Test fun podcastPill() { setupPodcast(false); shot("tv-podcast-pill") }
    @Test fun podcastPlayer() { setupPodcast(true); shot("tv-podcast-player") }
    @Test fun youtubePill() { setupYoutubePill(); shot("tv-youtube-pill") }
    @Test fun sportsSearch() { setupSports("man"); shot("tv-sports-search") }
}

class RedesignTabletTest : RedesignShots(TABLET, tv = false) {
    @Test fun youtube() { setupYoutube(); shot("tablet-youtube") }
    @Test fun musicHome() { setupMusic(); shot("tablet-music-home") }
    @Test fun musicPlayer() { setupMusic(); MusicUi.playerOpen = true; MusicUi.playerTab = "next"; shot("tablet-music-player") }
    @Test fun musicUrdu() { setupUrdu(); shot("tablet-music-urdu") }
    /** Each way the lyrics can come to life, at two moments of a line. */
    @Test fun musicMotions() = paparazzi.snapshot("tablet-music-motions") {
        CloudStreamTheme { androidx.compose.foundation.layout.Row(androidx.compose.ui.Modifier.background(io.github.sherazi5110.cloudstream.ui.Palette.background)) {
            listOf(500L, 1_500L).flatMap { at -> LyricsMotion.entries.chunked(5).map { at to it } }.forEach { (at, some) -> androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.weight(1f).padding(8.dp)) {
                some.forEach { m -> io.github.sherazi5110.cloudstream.ui.Text("${m.title} · $at ms"); io.github.sherazi5110.cloudstream.ui.LyricsSample(m) { at } }
            } }
        } }
    }
    @Test fun musicNoLyrics() { setupUrdu(lyrics = ""); shot("tablet-music-no-lyrics") }
    @Test fun musicLyricsAdd() { setupUrdu(lyrics = ""); addLyrics(); shot("tablet-music-lyrics-add") }
}

class RedesignPhoneTest : RedesignShots(DeviceConfig.PIXEL_5, tv = false) {
    @Test fun youtube() { setupYoutube(); shot("phone-youtube") }
    @Test fun musicHome() { setupMusic(); shot("phone-music-home") }
    @Test fun musicPlayer() { setupMusic(); MusicUi.playerOpen = true; shot("phone-music-player") }
    @Test fun musicUrdu() { setupUrdu(big = true); shot("phone-music-urdu") }
    @Test fun musicLyricsAdd() { setupUrdu(lyrics = ""); addLyrics(); shot("phone-music-lyrics-add") }
    @Test fun musicSettings() { setupMusic(false); Nav.tab = Tab.MORE; Nav.stack.add(Screen.SettingsPage("MUSIC")); shot("phone-music-settings") }
    @Test fun sports() { setupSports(); shot("phone-sports") }
    @Test fun podcastPill() { setupPodcast(false); shot("phone-podcast-pill") }
    @Test fun podcastPlayer() { setupPodcast(true); shot("phone-podcast-player") }
}
