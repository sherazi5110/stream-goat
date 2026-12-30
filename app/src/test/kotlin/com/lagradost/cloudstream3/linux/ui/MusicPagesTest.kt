package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.FakeYouTube
import com.lagradost.cloudstream3.linux.Lyrics
import com.lagradost.cloudstream3.linux.LyricsMotion
import com.lagradost.cloudstream3.linux.Music
import com.lagradost.cloudstream3.linux.MusicLibrary
import com.lagradost.cloudstream3.linux.Platform
import com.lagradost.cloudstream3.linux.Settings
import com.lagradost.cloudstream3.linux.TestScreen
import com.lagradost.cloudstream3.linux.yt.YtMusic
import javafx.scene.Node
import javafx.scene.Scene
import javafx.scene.control.Label
import javafx.scene.layout.VBox
import javafx.scene.control.TextField
import javafx.stage.Stage
import org.junit.jupiter.api.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The Music tab in the real window, with a pretend YouTube: its pages, a song really playing (sound only) while other
 * pages show, the queue, the full-screen player and its lyrics. Needs a screen (skipped without one); with YT_PICTURES
 * set to a folder, pictures of each step are saved there.
 */
class MusicPagesTest {
    private val pictures = System.getenv("YT_PICTURES")?.takeIf { it.isNotBlank() }?.let { File(it).apply { mkdirs() } }
    private lateinit var window: AppWindow

    private fun <T> fx(block: () -> T): T {
        var out: Result<T>? = null
        val done = CountDownLatch(1)
        javafx.application.Platform.runLater { out = runCatching(block); done.countDown() }
        assertTrue(done.await(30, TimeUnit.SECONDS), "the UI thread is stuck")
        return out!!.getOrThrow()
    }

    private fun until(what: String, seconds: Int = 15, test: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000
        while (System.currentTimeMillis() < end) { if (fx(test)) return; Thread.sleep(50) }
        error("never happened: $what (${Music.current?.title}, playing ${Music.playing}, loading ${Music.loading}, at ${Music.position} of ${Music.length}, ${Music.error})")
    }

    private fun picture(name: String) {
        pictures ?: return
        Thread.sleep(700)
        fx {
            val img = window.scene.snapshot(null); val w = img.width.toInt(); val h = img.height.toInt(); val px = IntArray(w * h)
            img.pixelReader.getPixels(0, 0, w, h, javafx.scene.image.PixelFormat.getIntArgbInstance(), px, 0, w)
            ImageIO.write(BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).apply { setRGB(0, 0, w, h, px, 0, w) }, "png", File(pictures, "$name.png"))
        }
    }

    private fun texts(root: Node) = root.lookupAll(".label").filterIsInstance<Label>().filter { l -> generateSequence(l as Node) { it.parent }.all { it.isVisible } }.map { it.text }
    private fun click(n: Node) = javafx.event.Event.fireEvent(n, javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_CLICKED, 0.0, 0.0, 0.0, 0.0,
        javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, false, null))
    private fun clickText(text: String) = fx { click(window.lookupAll(".label").filterIsInstance<Label>().first { l -> l.text == text && generateSequence(l as Node) { it.parent }.all { it.isVisible } }.let { l -> generateSequence(l as Node) { it.parent }.first { "clickable" in it.styleClass } }) }

    private val urdu = """
        1
        00:00:20,000 --> 00:00:35,000
        حیدریَم قلندر مست
        [غیر واضح تلاوت]

        2
        00:00:49,000 --> 00:01:10,000
        جے پیدا نہ ہوندے علی کعبے اندر
        تے اللہ دے گھر وچ عبادت نہ ہوندی

        3
        00:01:11,000 --> 00:01:30,000
        امیر بھی ہے اور دستگیر بھی ہے، نبی کا بازو بھی ہے، وزیر بھی ہے

        4
        00:01:31,000 --> 00:01:50,000
        علی علی مولا علی

        5
        00:01:50,000 --> 00:02:10,000
        And one line in English
    """.trimIndent()

    private val names = listOf("Tere Sang Yaara" to "Atif Aslam", "Winning Speech" to "Karan Aujla", "Pasoori" to "Ali Sethi, Shae Gill", "Softly" to "Karan Aujla, Ikky", "Kahani Suno 2.0" to "Kaifi Khalil",
        "Excuses" to "AP Dhillon, Gurinder Gill", "Raataan Lambiyan (from the film Shershaah), the long version" to "Jubin Nautiyal, Asees Kaur", "Blinding Lights" to "The Weeknd", "Baaghi" to "Ali Zafar", "Jhol" to "Maanu, Annural Khalid", "Espresso" to "Sabrina Carpenter", "Let It Happen" to "Tame Impala")
    private fun song(i: Int) = names[i % names.size].let { (t, a) -> Music.Track("https://www.youtube.com/watch?v=song%07d".format(i), t, a, "https://music.test/$i.jpg", 118L + i * 7 % 160) }

    private fun paint(urls: List<String>) {
        val dir = File(Platform.context.getCacheDir(), "images").apply { mkdirs() }
        urls.forEachIndexed { i, url ->
            val img = BufferedImage(400, 400, BufferedImage.TYPE_INT_RGB)
            img.createGraphics().apply {
                paint = java.awt.GradientPaint(0f, 0f, Color.getHSBColor(i * 0.137f, 0.65f, 0.8f), 400f, 400f, Color.getHSBColor(i * 0.137f + 0.2f, 0.7f, 0.25f)); fillRect(0, 0, 400, 400)
                color = Color(255, 255, 255, 60); fillOval(40 + i * 37 % 160, 90, 200, 200)
                dispose()
            }
            val name = java.security.MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
            ImageIO.write(img, "jpg", File(dir, name))
        }
    }

    @Test fun `Music's pages, a song playing, the queue and the player`() {
        if (!TestScreen.available) { println("no screen; skipping"); return }
        if (!Mpv.available || !FakeYouTube.possible) { println("no player or ffmpeg; skipping"); return }
        Platform.init()
        javafx.application.Platform.setImplicitExit(false)
        val quick = (0 until 12).map(::song)
        val cards = (20 until 30).map { YtMusic.Card(listOf("Bollywood Hits", "Karan Aujla Mix", "Punjabi Bangers", "Late Night Drive")[it % 4], "Playlist • YouTube Music", "https://music.test/$it.jpg", "VL$it", null) }
        val rows = listOf(YtMusic.Shelf("Your daily discover", emptyList(), cards), YtMusic.Shelf("Trending songs for you", (30 until 42).map(::song), emptyList()))
        paint((0 until 60).map { "https://music.test/$it.jpg" })
        val find = Music.find; val lookUp = Music.lookUp; val player = Settings.playerEngine
        Settings.playerEngine = "AUTO"
        val web = FakeYouTube()
        Music.find = { web.streams() }
        Music.lookUp = { q -> (40 until 52).map(::song).also { assertTrue(q.isNotBlank()) } }
        MusicFeed.offlineForTests = true
        (0 until 60).map(::song).forEach { t -> Lyrics.putForTests(t.url, (0 until 30).map { Lyrics.Line(it * 4_000L, "Line $it of the song, sung by ${t.artist.substringBefore(',')}") }) }
        try {
            fx {
                Platform.context.getSharedPreferences("music_place", 0).edit().clear().apply()
                MusicLibrary.favourites.clear(); MusicLibrary.songs.clear()
                (5..9).map(::song).forEach { MusicLibrary.played(it) }
                Settings.musicSetupDone = true
                Music.showForTests(null, emptyList(), 0, quick, rows)
                val stage = Stage()
                window = AppWindow(stage)
                stage.scene = Scene(window, 1366.0, 820.0).apply { stylesheets += DesktopApp::class.java.getResource("/ui/theme.css")!!.toExternalForm() }
                stage.show()
                window.hideSplash()
                window.show(Tab.MUSIC)
            }
            until("Home") { "Quick picks" in texts(window) && "Your daily discover" in texts(window) && "Jump back in" in texts(window) }
            // The last song waits in the pill, not playing.
            assertEquals(song(9).url, Music.current?.url); assertFalse(Music.playing)
            picture("music-home")

            fx { click(window.lookupAll(".music-row-song").first()) }
            until("the first song playing") { Music.playing && !Music.loading && Music.position > 0 && Music.current == quick[0] }
            assertEquals(quick.drop(1), fx { Music.upNext })
            assertTrue(web.asked.all { "a.m4a" in it }, "more than the sound was asked for: ${web.asked.take(5)}")
            assertTrue(fx { MusicLibrary.songs.items.first().id == quick[0].url })

            // It goes on elsewhere in the app, in the pill at the bottom right.
            fx { window.show(Tab.LIBRARY) }
            until("the small player") { window.lookupAll(".music-pill").any { p -> generateSequence(p as Node) { it.parent }.any { it is MusicMini && it.isVisible } } }
            val before = Music.position
            until("the song going on") { Music.position > before + 500 }
            picture("music-mini")
            fx { window.show(Tab.MUSIC) }

            clickText("Explore"); until("Explore") { "Moods & genres" in texts(window) }; picture("music-explore")
            clickText("Library"); until("Library") { "Liked songs" in texts(window) }
            fx { MusicLibrary.toggleFavourite(quick[2]); MusicLibrary.createPlaylist("Road trip"); MusicLibrary.addToPlaylist("Road trip", quick[3]) }
            until("the new playlist") { "Road trip" in texts(window) && "Auto playlist · 1 song" in texts(window) }
            picture("music-library")
            clickText("Road trip"); until("its song") { quick[3].title in texts(window) }
            fx { window.back() }; until("the library again") { "Liked songs" in texts(window) }
            fx { window.back() }; until("Home again") { "Quick picks" in texts(window) }
            clickText("Search"); until("Search") { window.lookup(".yt-search") != null }
            fx { (window.lookup(".yt-search") as TextField).apply { text = "karan aujla"; fireEvent(javafx.event.ActionEvent()) } }
            until("the results") { window.lookup(".music-top-result") != null && window.lookupAll(".music-row").size == 11 }
            picture("music-search")
            fx { window.back() }

            // The song's menu, and the queue.
            fx { SongMenu.open(quick[6]) }; until("the menu") { "Start mix" in texts(window) }; picture("music-menu")
            clickText("Add to queue"); until("no menu") { "Start mix" !in texts(window) }
            assertEquals(quick[6], fx { Music.upNext.last() })
            fx { Music.playNext(quick[8]); Music.next() }
            until("the song put next") { Music.current == quick[8] && Music.playing }

            fx { MusicPlayer.open() }
            until("the player with its lyrics") { window.lookup(".music-player") != null && window.lookupAll(".music-line").size == 30 }
            fx { Music.seekTo(41_000) }
            until("the sung line") { window.lookupAll(".music-line.sung").singleOrNull()?.let { (it as LyricLine).text.startsWith("Line 10 ") } == true }
            // The arm is on the record where the song is, goes off it on pause, and back on it on play.
            val deck = fx { window.lookup(".music-deck").let { generateSequence(it) { n -> n.parent }.first { n -> n is Turntable } as Turntable } }
            fun songAngle() = Deck.angle(Music.position / Music.length.toDouble())
            until("the needle where the song is") { kotlin.math.abs(deck.angle.value - songAngle()) < 1 }
            picture("music-player")
            fx { Music.toggle() }; until("the arm on its rest") { !Music.playing && deck.angle.value == 0.0 }
            assertTrue(Deck.out(0.0) > Deck.PLATTER && Deck.out(songAngle()) < Deck.RECORD && Deck.out(Deck.angle(1.0)) > Deck.RECORD * Deck.LABEL)
            Thread.sleep(400); picture("music-player-paused")
            fx { Music.toggle() }; until("the arm on the record again") { Music.playing && kotlin.math.abs(deck.angle.value - songAngle()) < 1 }
            // Your own lyrics, pasted: Urdu ones, that start at the right; then away again.
            fx { (window.lookup(".music-player").lookupAll(".music-tab").last().parent.childrenUnmodifiable.last() as javafx.scene.control.Button).fire() }
            until("Add lyrics") { "Add lyrics" in texts(window) }; picture("music-lyrics-add")
            fun box() = window.lookup(".music-lyrics-box") as javafx.scene.control.TextArea
            fun press(name: String) = fx { window.lookupAll(".btn").filterIsInstance<javafx.scene.control.Button>().last { it.text == name }.fire() }
            press("Save"); assertTrue(fx { texts(window).any { "Choose a file or paste" in it } })
            fx { box().text = "nothing 12"; window.lookupAll(".check-box").filterIsInstance<javafx.scene.control.CheckBox>().last().isSelected = false }
            assertTrue(fx { texts(window).any { "1 line without times" in it } })
            fx { box().text = urdu }; until("what's in it") { texts(window).any { it == "✓ 5 lines with times, 0:20 to 2:10" } }; picture("music-lyrics-pasted")
            press("Save")
            until("the added lyrics") { window.lookup(".music-lyrics-box") == null && window.lookupAll(".music-line").size == 6 }
            fx { Music.seekTo(62_000) }
            until("its sung line") { window.lookupAll(".music-line.sung").singleOrNull()?.let { (it as LyricLine).rows.size == 2 && it.rows[0].nodeOrientation == javafx.geometry.NodeOrientation.RIGHT_TO_LEFT } == true }
            // The word being sung fills from its right side; the ones before it have the colour, the ones after don't.
            fun sungWords() = (window.lookup(".music-line.sung") as LyricLine).rows.flatMap { it.children }.filter { "music-sung-word" in it.styleClass }.map { it as javafx.scene.text.Text }
            assertTrue(fx { sungWords().mapNotNull { it.fill as? javafx.scene.paint.LinearGradient }.let { it.size <= 1 && it.all { g -> g.startX == 1.0 && g.endX == 0.0 } } }, "Urdu fills from the right")
            assertTrue(fx { sungWords().take(3).all { it.fill == javafx.scene.paint.Color.web(Theme.accentText) } && sungWords().last().fill != sungWords()[0].fill })
            // Each row stands at the right, from its first word on.
            assertTrue(fx { (window.lookup(".music-line.sung") as LyricLine).let { l -> l.rows.all { r -> r.children.maxOf { it.boundsInParent.maxX } > l.width - 3 } } }, "the sung line at the right")
            assertTrue(fx { sungWords().let { it[0].boundsInParent.minX > it[1].boundsInParent.minX } })
            picture("music-lyrics-urdu")
            fx { (window.lookup(".music-player") as MusicPlayer).showLyrics(true) }
            until("big Urdu lyrics") { window.lookup(".music-lyrics-big .music-line.sung") != null }; picture("music-lyrics-urdu-big")
            fx { window.back(); LyricsSheet.open(Music.current!!) }; until("Your lyrics") { "Your lyrics" in texts(window) }
            press("Remove"); until("the ones found before") { window.lookupAll(".music-line").size == 30 }
            clickText("UP NEXT"); until("the queue") { window.lookup(".music-player").lookupAll(".music-row").size == Music.upNext.size }; picture("music-next")
            fx { (window.lookup(".music-player") as MusicPlayer).showLyrics(true) }
            until("big lyrics") { window.lookup(".music-lyrics-big .music-line.sung") != null }
            picture("music-lyrics")
            fx { window.back() }; until("the whole player again") { window.lookup(".music-lyrics-big") == null && window.lookup(".music-player") != null }
            fx { window.back() }; until("the page again") { window.lookup(".music-player") == null && "Quick picks" in texts(window) }

            // Its end plays the next one; a link that stops working is asked for again, from the same place.
            val next = fx { Music.upNext.first() }
            fx { Music.seekTo(Music.length - 1_500) }
            until("the next song by itself", 25) { Music.current == next && Music.playing && Music.position > 0 }
            web.good = web.sets
            fx { Music.seekTo(80_000) }
            until("the song going on after its link stopped", 25) { Music.playing && Music.position in 80_500..100_000 }

            // A film pauses it.
            fx { Music.pauseForVideo() }; until("paused") { !Music.playing }
            Settings.showYouTube.let { fx { window.openSettings("music") } }; until("Settings") { "Equalizer" in texts(window) }; picture("music-settings")
            // Each way the lyrics can come to life, half way through a line.
            fx {
                val all = javafx.scene.layout.FlowPane(16.0, 6.0)
                listOf(700L, 1_500L).forEach { at -> LyricsMotion.entries.forEach { m -> all.children += VBox(0.0, label("${m.title} · $at ms", "muted"), LyricsPreview(m).apply { prefWidth = 300.0; still = at }) } }
                (window.lookup(".music-lyrics-sample").parent.parent.parent as VBox).children.setAll(all)
            }
            picture("music-motions")
            fx { window.openSettings("youtube") }; until("YouTube's settings") { "YouTube tab" in texts(window) }; picture("youtube-settings")

            // Glass, and a narrow window.
            fx { Theme.apply(ThemePreset.entries.first { it.mode == ThemeMode.GLASS }); window.stage.width = 1000.0; window.stage.height = 700.0; window.show(Tab.MUSIC) }
            until("Music in Glass") { "Quick picks" in texts(window) }; picture("music-glass")
            fx { Music.toggle(); MusicPlayer.open() }; until("the player in Glass") { window.lookupAll(".music-line").size == 30 }; picture("music-player-glass")
            fx { window.back(); Theme.mode = ThemeMode.LIGHT; window.stage.width = 1366.0; window.stage.height = 820.0; MusicPlayer.open() }
            until("the player in Light") { window.lookupAll(".music-line").size == 30 }; picture("music-player-light")
            fx { window.back() }; picture("music-light")
        } finally {
            fx { Theme.apply(ThemePreset.entries.first()); Music.stop(); MusicLibrary.favourites.clear(); MusicLibrary.songs.clear(); MusicLibrary.deletePlaylist("Road trip"); Lyrics.clearForTests(); window.stage.hide() }
            Music.find = find; Music.lookUp = lookUp; Settings.playerEngine = player; MusicFeed.offlineForTests = false; web.close()
        }
    }
}
