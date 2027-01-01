package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.FakeYouTube
import com.lagradost.cloudstream3.linux.Platform
import com.lagradost.cloudstream3.linux.TestScreen
import com.lagradost.cloudstream3.linux.yt.Yt
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata
import com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem
import javafx.scene.Node
import javafx.scene.Scene
import javafx.scene.control.Label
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
 * The YouTube tab in the real window, with a pretend YouTube: its Home, the watch page, the comments (Up next moves
 * under the title as a row), Back, and the small player. Needs a screen (skipped without one); with YT_PICTURES set to
 * a folder, pictures of each step are saved there.
 */
class YtPagesTest {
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
        picture("failed")
        error("never happened: $what; cards: ${fx { window.lookupAll(".yt-card").size }}")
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

    /** An answer of the engine's with only [values] in it. */
    private inline fun <reified T> fake(vararg values: Pair<String, Any?>): T {
        val map = values.toMap()
        return java.lang.reflect.Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { self, m, args ->
            when {
                m.name in map -> map[m.name]
                m.name == "equals" -> self === args[0]
                m.name == "hashCode" -> System.identityHashCode(self)
                m.name == "toString" -> "fake ${T::class.java.simpleName}"
                m.returnType == Boolean::class.javaPrimitiveType -> false
                m.returnType == Int::class.javaPrimitiveType -> 0
                m.returnType == Long::class.javaPrimitiveType -> 0L
                m.returnType == Float::class.javaPrimitiveType -> 0f
                else -> null
            }
        } as T
    }

    private val titles = listOf("P-POP CULTURE - Full Album | Karan Aujla | Latest Punjabi Songs", "Boyfriend (Official Video) Karan Aujla | Sunanda Sharma", "Mix – Karan Aujla & Ikky",
        "ETHE KUN: Karan Aujla (Official Video) Ikky | Signature By SB", "Building a tiny house in the mountains, start to finish, alone, in one winter", "Every goal of the weekend", "Lahore street food at 3 am",
        "Why this bridge took 90 years to build", "Lo-fi beats to study to")
    private val channels = listOf("Karan Aujla", "Rehaan Records", "Majid Goraya", "PakWheels.com", "Mark Wiens", "Veritasium")

    private fun video(i: Int, live: Boolean = false, watched: Int = 0) = YouTubeMediaItem().apply {
        videoId = "video%06d".format(i); title = titles[i % titles.size]
        secondTitle = "${channels[i % channels.size]} • ${i + 2}.4M views • ${i % 9 + 1} days ago"; channelId = "UC${i % channels.size}"
        percentWatched = watched
    }.let { Yt.item(it).copy(durationMs = 60_000L * (i % 12 + 3) + 7_000L * (i % 8), live = live, watched = watched, type = com.liskovsoft.mediaserviceinterfaces.data.MediaItem.TYPE_VIDEO) }

    /** Pictures for the cards, 4:3 with black bars as YouTube's are, straight into the app's picture cache. */
    private fun paint(items: List<Yt.Item>) {
        val dir = File(Platform.context.getCacheDir(), "images").apply { mkdirs() }
        items.forEachIndexed { i, v ->
            val img = BufferedImage(480, 360, BufferedImage.TYPE_INT_RGB)
            img.createGraphics().apply {
                paint = java.awt.GradientPaint(0f, 45f, Color.getHSBColor(i * 0.137f, 0.6f, 0.75f), 480f, 315f, Color.getHSBColor(i * 0.137f + 0.15f, 0.7f, 0.3f)); fillRect(0, 45, 480, 270)
                color = Color(255, 255, 255, 70); fillOval(60 + i * 37 % 260, 110, 150, 150)
                dispose()
            }
            val name = java.security.MessageDigest.getInstance("SHA-1").digest(ytThumbnail(v)!!.toByteArray()).joinToString("") { "%02x".format(it) }
            ImageIO.write(img, "jpg", File(dir, name))
        }
    }

    private fun texts(root: Node) = root.lookupAll(".label").filterIsInstance<Label>().filter { l -> generateSequence(l as Node) { it.parent }.all { it.isVisible } }.map { it.text }

    @Test fun `home, the watch page, comments, back and the small player`() {
        if (!TestScreen.available) { println("no screen; skipping"); return }
        Platform.init()
        javafx.application.Platform.setImplicitExit(false)
        val home = (0 until 40).map { video(it, live = it == 5, watched = if (it % 7 == 2) 60 else 0) }
        val nextUp = (100 until 124).map { video(it, watched = if (it == 101) 45 else 0) }
        paint(home + nextUp)
        val comments = (1..8).map { n -> fake<CommentItem>("getId" to "c$n", "getAuthorName" to "@viewer$n", "getPublishedDate" to "$n days ago", "getLikeCount" to "${n * 12}", "getReplyCount" to if (n == 3) null else "4", "getNestedCommentsKey" to "replies$n",
            "getMessage" to if (n == 2) (1..12).joinToString("\n") { "Track $it: this one goes on for a while so that it needs its own line" } else "This album is on repeat since the day it came out, number $n in the list for me") }
        val meta = fake<MediaItemMetadata>("getTitle" to "P-POP CULTURE - Full Album | Karan Aujla | Latest Punjabi Songs", "getAuthor" to "Karan Aujla", "getChannelId" to "UC0", "getViewCount" to "121,482,114 views",
            "getPublishedDate" to "Aug 22, 2025", "getSubscriberCount" to "9.42M subscribers", "getLikeCount" to "867K", "getCommentsKey" to "comments", "getNewestCommentsKey" to "newest", "getCommentsCount" to "26K",
            "getDescription" to "Karan Aujla presents P-POP Culture, the album.\nMusic: Ikky\nLabel: Rehaan Records\n\nStream it everywhere.",
            "getSuggestions" to listOf(fake<MediaGroup>("getTitle" to " ", "getMediaItems" to nextUp.map { it.raw })))
        val find = YtSession.find; val details = YtSession.details; val read = YtComments.read
        // With a player and ffmpeg here, a video really plays through all of it.
        val web = if (Mpv.available && FakeYouTube.possible) FakeYouTube() else null
        YtSession.find = { web?.streams() ?: kotlinx.coroutines.awaitCancellation() }
        fun plays(where: String) { if (web != null) until("the video going on $where") { YtSession.playing && !YtSession.loading && YtSession.position > 0 } }
        YtSession.details = { meta }
        YtFeed.offlineForTests = true
        YtComments.read = { key -> when { key == "more-answers" -> listOf(fake<CommentItem>("getId" to "last", "getAuthorName" to "@other", "getMessage" to "Me too")) to null
            key.startsWith("replies") -> listOf(fake<CommentItem>("getId" to "r$key", "getAuthorName" to "@other", "getMessage" to "Same here!")) to "more-answers"; else -> comments to "more" } }
        try {
            fx {
                val stage = Stage()
                window = AppWindow(stage)
                stage.scene = Scene(window, 1366.0, 820.0).apply { stylesheets += DesktopApp::class.java.getResource("/ui/theme.css")!!.toExternalForm() }
                stage.show()
                window.hideSplash()
                window.show(Tab.YOUTUBE)
                (generateSequence(window.lookup(".yt-find")) { it.parent }.first { it is YouTubePage } as YouTubePage).homeForTests(listOf(Yt.Row("", home.take(6), null), Yt.Row("Live now", home.drop(5).take(8), null), Yt.Row("Top music videos", home.drop(13).take(8), null),
                    Yt.Row("", home.drop(21), null)), listOf("Majid Goraya", "PakWheels.com"))
            }
            until("Home's cards") { window.lookupAll(".yt-card").size == 40 }
            picture("home")
            assertTrue(fx { texts(window) }.containsAll(listOf("For you", "Following", "History", "Playlists", "Channels you watch")))
            // Searching: the box takes the top row, its results have a page of their own, and the cross leads back.
            fx { click(window.lookup(".yt-find")) }
            fx { (window.lookup(".yt-search") as TextField).apply { text = "karan aujla"; fireEvent(javafx.event.ActionEvent()) } }
            until("the results' page") { (window.lookup(".yt-search") as? TextField)?.text == "karan aujla" && window.lookup("#nav-back").isVisible }
            fx { (generateSequence(window.lookup(".yt-search")) { it.parent }.first { it is YouTubeListPage } as YouTubeListPage).resultsForTests(home) }
            until("the results") { window.lookupAll(".yt-result").size == 40 && "Results in YouTube" in texts(window) }
            picture("search")
            fx { click(window.lookup("#nav-back")) }
            until("Home after the search") { window.lookup(".yt-search") == null && window.lookupAll(".yt-card").size == 40 && !window.lookup("#nav-back").isVisible }
            fx { openYt(home[0]) }
            until("the watch page") { window.lookupAll(".yt-card").size == 24 && "26K" in texts(window) }
            val names = fx { texts(window) }
            assertTrue(listOf("Subscribe", "Like  •  867K", "Share", "Save", "From Karan Aujla", "Continue watching", "Up next").all { it in names }, "missing: $names")
            plays("on its page")
            fx { YtSession.seek(30_000) }
            picture("watch")

            val page = fx { window.lookupAll(".yt-pane").first().let { n -> generateSequence(n) { it.parent }.first { it is YtWatchPage } } as YtWatchPage }
            fx { click(window.lookup(".yt-comments-card")) }
            until("the comments") { window.lookupAll(".yt-comment-row").size == 8 }
            // Up next is a row on the left now.
            assertEquals(24, fx { window.lookupAll(".yt-card").count { it.localToScene(it.layoutBounds).minY > 500 } }, "Up next isn't under the video")
            picture("comments")
            fx { click(window.lookupAll(".yt-replies").first()) }
            until("the replies") { window.lookupAll(".yt-comment-row").size == 9 && "Hide replies" in texts(window) }
            // A long thread comes in parts, and one that doesn't say how many replies it has opens too.
            fx { click(window.lookupAll(".yt-chip").first { (it as Label).text == "More replies" }) }
            until("the rest of the replies") { window.lookupAll(".yt-comment-row").size == 10 && "More replies" !in texts(window) }
            fx { click(window.lookupAll(".yt-replies").first { (it as Label).text == "Replies ›" }) }
            until("the third one's replies") { window.lookupAll(".yt-comment-row").size == 11 }

            // Back closes the comments first, then the page; the video goes on in the small player.
            fx { window.back() }
            until("Up next beside the video again") { window.lookupAll(".yt-comment-row").isEmpty() && window.lookupAll(".yt-card").size == 24 }
            fx { click(window.lookupAll(".yt-chip").first { (it as Label).text == "Continue watching" }) }
            until("only the ones started") { window.lookupAll(".yt-card").size == 1 }
            fx { page.play(nextUp[3]) }
            assertEquals(nextUp[3].videoId, fx { YtSession.item?.videoId })
            assertFalse(fx { window.lookup(".yt-mini").isVisible })
            fx { window.back() }
            until("the small player") { window.lookup(".yt-mini").isVisible && isInside(YtSession.screen, window.lookup(".yt-mini")) }
            plays("in the small player")
            picture("mini")
            fx { window.watchYt(YtSession.item!!) }
            until("its page, with Hide") { window.lookup(".yt-hide") != null && !window.lookup(".yt-mini").isVisible }
            fx { (window.lookup(".yt-hide") as javafx.scene.control.Button).fire() }
            until("hidden, playing on in the corner") { window.lookup(".yt-mini").isVisible && window.lookup(".yt-hide") == null }
            // A mouse's Back button does as Escape.
            fx { window.watchYt(YtSession.item!!) }
            fx { window.fireEvent(javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_PRESSED, 5.0, 5.0, 5.0, 5.0, javafx.scene.input.MouseButton.BACK, 1, false, false, false, false, false, false, false, true, false, false, null)) }
            until("back with the mouse") { window.lookup(".yt-mini").isVisible && window.lookup(".yt-hide") == null }
            fx { window.watchYt(YtSession.item!!) }
            until("its page again") { !window.lookup(".yt-mini").isVisible && !isInside(YtSession.screen, window.lookup(".yt-mini")) }
            fx { YtFullscreen().enter() }
            until("full screen") { isInside(YtSession.screen, window.lookup(".builtin-player")) }
            plays("in full screen")
            picture("full")
            fx { (window.lookup(".builtin-player") as YtFullscreen).exit() }
            until("back on its page") { window.lookup(".builtin-player") == null && isInside(YtSession.screen, window.lookup(".yt-screen")) }

            // Glass, and a narrow window.
            fx { Theme.apply(ThemePreset.ROSE_GLASS); window.stage.width = 1000.0; window.stage.height = 700.0 }
            picture("watch-glass")
            fx { window.back() }
            until("Home again") { window.lookupAll(".yt-card").size == 40 }
            picture("home-glass")
        } finally {
            fx { Theme.apply(ThemePreset.entries.first()); YtSession.close(); window.stage.hide() }
            YtSession.find = find; YtSession.details = details; YtComments.read = read; YtFeed.offlineForTests = false; web?.close()
        }
    }

    private fun chips(text: String) = window.lookupAll(".yt-chip").filterIsInstance<Label>().filter { it.text == text && it.isVisible }

    @Test fun `a channel's page - banner, tabs, Shorts and posts`() {
        if (!TestScreen.available) { println("no screen; skipping"); return }
        Platform.init()
        javafx.application.Platform.setImplicitExit(false)
        fun of(range: IntRange, short: Boolean = false) = range.map { i -> video(i).let { it.copy(subtitle = "TDP Fyp • ${it.subtitle.substringAfter(" • ")}", shorts = short, thumbnail = if (short) ytThumbnail(it) else null, channelId = "UCtdp") } }
        val videos = of(0..29); val shorts = of(40..57, short = true); val list = of(60..64)
        paint(videos + shorts + list)
        // The channel's pictures: any would do.
        val head = com.lagradost.cloudstream3.linux.yt.YtChannel.Head("TDP Fyp", "@tdpfyp", listOf("666K subscribers", "8.3K videos"),
            "Clips and full episodes of the podcast, new ones every day at 6 pm. For business: write to the address on the channel's website. Follow the show on every platform, the links are all in the videos' descriptions, thank you for watching and see you in the next one.",
            ytThumbnail(videos[3]), ytThumbnail(videos[7]), hasPosts = true)
        val posts = (1..3).map { n -> com.liskovsoft.mediaserviceinterfaces.data.CommunityPost("post$n", "TDP Fyp", "UCtdp", null, "$n days ago",
            listOf(com.liskovsoft.mediaserviceinterfaces.data.CommunityPost.TextRun("Post number $n: which guest should come back?", null, null, null)), "${n}K", null,
            if (n == 1) com.liskovsoft.mediaserviceinterfaces.data.CommunityPost.Attachment(null, null, com.liskovsoft.mediaserviceinterfaces.data.CommunityPost.Poll(listOf("The first one", "The second one"), "4K votes"))
            else if (n == 2) com.liskovsoft.mediaserviceinterfaces.data.CommunityPost.Attachment(null, com.liskovsoft.mediaserviceinterfaces.data.CommunityPost.AttachedVideo(videos[2].videoId!!, videos[2].title, null, "10:00", "TDP Fyp"), null) else null,
            null, false, null, null) }
        YtFeed.offlineForTests = true
        try {
            fx {
                val stage = Stage()
                window = AppWindow(stage)
                stage.scene = Scene(window, 1366.0, 820.0).apply { stylesheets += DesktopApp::class.java.getResource("/ui/theme.css")!!.toExternalForm() }
                stage.show()
                window.hideSplash()
                window.show(Tab.YOUTUBE)
                // As a card of a video opens it: the channel, with the video's own record.
                openYt(videos[0].channel()!!)
            }
            fun page() = generateSequence(window.lookup(".yt-channel-name")) { it.parent }.first { it is YtChannelPage } as YtChannelPage
            until("the page") { window.lookup(".yt-channel-name") != null }
            assertTrue(fx { "Nothing here" !in texts(window) })
            fx { page().forTests(head, listOf(Yt.Row("Videos", videos, null), Yt.Row("Shorts", shorts, null), Yt.Row("Podcast clips, season 2", list, null)), posts) }
            until("its videos") { window.lookupAll(".yt-card").size == 30 }
            val said = fx { texts(window) }
            for (w in listOf("@tdpfyp", "666K subscribers • 8.3K videos", "Subscribe", "Videos", "Shorts", "Podcast clips, season 2", "Posts", "Sort")) assertTrue(w in said, "$w isn't on the page: $said")
            assertTrue(said.none { it.startsWith("TDP Fyp •") }, "the channel's name is on its own cards")
            picture("channel")
            fx { click(chips("Shorts").single()) }
            until("its Shorts") { window.lookupAll(".yt-card").let { c -> c.size == 18 && c.first().let { it.layoutBounds.height > it.layoutBounds.width } } }
            picture("channel-shorts")
            fx { click(chips("Podcast clips, season 2").single()) }
            until("the playlist") { window.lookupAll(".yt-card").size == 5 }
            assertTrue(fx { chips("Sort").isEmpty() }, "a playlist can't be sorted")
            fx { click(chips("Posts").single()) }
            until("its posts") { "Post number 1: which guest should come back?" in texts(window) && window.lookupAll(".yt-card").isEmpty() }
            picture("channel-posts")
            fx { click(chips("Videos").single()) }
            until("the videos again") { window.lookupAll(".yt-card").size == 30 }
            // YouTube sends the rest of the page later: what's open stays.
            fx { page().use(listOf(Yt.Row("Videos", videos, null), Yt.Row("Shorts", shorts, null), Yt.Row("Podcast clips, season 2", list, null), Yt.Row("Live", list, null))) }
            until("the new tab") { chips("Live").size == 1 }
            assertEquals(30, fx { window.lookupAll(".yt-card").size })
            fx { window.back() }
            until("the page closed") { window.lookup(".yt-channel-name") == null }
        } finally {
            fx { window.stage.hide() }
            YtFeed.offlineForTests = false
        }
    }

    private fun click(n: Node) = javafx.event.Event.fireEvent(n, javafx.scene.input.MouseEvent(javafx.scene.input.MouseEvent.MOUSE_CLICKED, 0.0, 0.0, 0.0, 0.0,
        javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, false, null))
}
