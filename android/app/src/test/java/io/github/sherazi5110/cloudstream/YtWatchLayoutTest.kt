package io.github.sherazi5110.cloudstream

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import io.github.sherazi5110.cloudstream.ui.CloudStreamTheme
import io.github.sherazi5110.cloudstream.ui.GlassBackdrop
import io.github.sherazi5110.cloudstream.ui.ThemeMode
import io.github.sherazi5110.cloudstream.ui.ThemeState
import io.github.sherazi5110.cloudstream.ui.YtComments
import io.github.sherazi5110.cloudstream.ui.YtSide
import io.github.sherazi5110.cloudstream.ui.YtWatchLayout
import io.github.sherazi5110.cloudstream.ui.repliesLabel
import io.github.sherazi5110.cloudstream.yt.Yt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

private class FakeComment(private val who: String, private val text: String, private val likes: String?, private val replies: String?, private val pinned: String? = null) : CommentItem {
    override fun getId() = who
    override fun getMessage() = text
    override fun getAuthorName() = "@$who"
    override fun getAuthorPhoto(): String? = null
    override fun getPublishedDate() = "2 weeks ago"
    override fun getNestedCommentsKey() = replies?.let { "replies-$who" }
    override fun isLiked() = false
    override fun getLikeCount() = likes
    override fun getReplyCount() = replies
    override fun isEmpty() = replies == null
    override fun getPinnedLabel() = pinned
}

private fun video(i: Int, title: String) = Yt.Item("video$i", title, "Some channel • ${i + 1}M views • $i days ago", null, 185_000L + i * 61_000, false, false,
    "UC$i", null, MediaItem.TYPE_VIDEO, null, if (i == 0) 40 else 0, com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem())

private val own = listOf(video(0, "The first video of the same channel, with a long title that takes two lines"), video(1, "Second video"), video(2, "Third video"))
private val fresh = listOf(video(3, "Something new"), video(4, "Another new one"), video(5, "A mix of songs"))
internal val testYtSide = YtSide(loaded = true, failed = false, hasComments = true, commentCount = "26K", canSort = true,
    groups = listOf("From the channel" to own, "New to you" to fresh), next = own + fresh)

internal fun testYtComments() = YtComments().apply {
    list += FakeComment("first", "This one is pinned by the channel.", "4.1K", "12 replies", "Pinned by @channel")
    list += FakeComment("longwriter", "A comment that goes on for a while. ".repeat(12), "210", null)
    list += FakeComment("third", "Short and sweet.", null, "View 1 reply")
    list += FakeComment("fourth", "Another short one with a few more words than the last.", "3", null)
    replies["replies-first"] = listOf(FakeComment("someone", "A reply to the pinned comment.", "5", null))
}

private class FakeGroup(private val list: List<CommentItem>, private val next: String?) : com.liskovsoft.mediaserviceinterfaces.data.CommentGroup {
    override fun getComments() = list
    override fun getNextCommentsKey() = next
}

/** 60 comments in parts of 20: every third with replies (one thread in two parts, one that doesn't say how many), number 4 very tall. */
internal fun manyYtComments() = YtComments().apply {
    ask = { key ->
        when {
            key.startsWith("part") -> { val n = key.removePrefix("part").toInt(); FakeGroup((n * 20 until n * 20 + 20).map { i ->
                val c = FakeComment("user$i", "Comment number $i", null, if (i % 3 == 0) "4 replies" else null)
                when (i) {
                    3 -> object : CommentItem by c { override fun getReplyCount(): String? = null }
                    4 -> object : CommentItem by c { override fun getImageUrl() = "https://example.invalid/tall.jpg"; override fun getImageAspectRatio() = 0.21f }
                    else -> c
                } },
                if (n < 2) "part${n + 1}" else null) }
            key == "replies-user0" -> FakeGroup((0 until 4).map { FakeComment("answer$it", "Answer number $it", null, null) }, "replies-user0-2")
            key == "replies-user0-2" -> FakeGroup((4 until 7).map { FakeComment("answer$it", "Answer number $it", null, null) }, null)
            else -> FakeGroup((0 until 2).map { FakeComment("$key-$it", "Answer $it to $key", null, null) }, null)
        }
    }
}

@Composable
private fun Page(wide: Boolean, open: Boolean) = CloudStreamTheme {
    Box(Modifier.fillMaxSize()) {
        GlassBackdrop(Modifier.fillMaxSize())
        YtWatchLayout(wide, Modifier, { m -> Box(m.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF26323A))) }, { Text("BOYFRIEND (Music video)", color = Color.White) },
            testYtSide, testYtComments(), open, {}, {})
    }
}

/** The YouTube watch page on a tablet: Up next beside the video, or the comments there and Up next as a row under it. */
class YtWatchLayoutTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Before fun setUp() { App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context); ThemeState.load(); setMode(ThemeMode.GLASS) }
    @After fun tearDown() = setMode(ThemeMode.DARK)

    @Test fun upNext() = paparazzi.snapshot("yt-watch-upnext") { Page(wide = true, open = false) }
    @Test fun comments() = paparazzi.snapshot("yt-watch-comments") { Page(wide = true, open = true) }

    /** YouTube words the count in several ways. */
    @Test fun replies() {
        assertEquals("12 replies", repliesLabel("View 12 replies"))
        assertEquals("1 reply", repliesLabel("1"))
        assertEquals("1.2K replies", repliesLabel("1.2K replies"))
        assertEquals(null, repliesLabel(null))
        assertEquals(null, repliesLabel("Reply"))
    }
}

class YtWatchPhoneTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Before fun setUp() { App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context); ThemeState.load(); setMode(ThemeMode.GLASS) }
    @After fun tearDown() = setMode(ThemeMode.DARK)

    @Test fun comments() = paparazzi.snapshot("yt-watch-phone-comments") { Page(wide = false, open = true) }
}
