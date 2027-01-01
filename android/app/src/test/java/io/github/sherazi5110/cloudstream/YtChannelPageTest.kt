package io.github.sherazi5110.cloudstream

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.liskovsoft.mediaserviceinterfaces.data.CommunityPost
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem
import io.github.sherazi5110.cloudstream.ui.CloudStreamTheme
import io.github.sherazi5110.cloudstream.ui.GlassBackdrop
import io.github.sherazi5110.cloudstream.ui.LocalWide
import io.github.sherazi5110.cloudstream.ui.ThemeMode
import io.github.sherazi5110.cloudstream.ui.ThemeState
import io.github.sherazi5110.cloudstream.ui.YouTubeScreen
import io.github.sherazi5110.cloudstream.ui.YtChannelPage
import io.github.sherazi5110.cloudstream.ui.tvForTests
import io.github.sherazi5110.cloudstream.ui.ytChannelForTests
import io.github.sherazi5110.cloudstream.ui.ytOfflineForTests
import io.github.sherazi5110.cloudstream.yt.Yt
import io.github.sherazi5110.cloudstream.yt.YtChannel
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

private fun item(id: String, title: String, short: Boolean = false) = Yt.Item(id, title, "TDP Fyp • 85K views • 2 hours ago", null, 2_600_000L, false, short,
    "UCtdp", null, MediaItem.TYPE_VIDEO, null, 0, YouTubeMediaItem())

/** A channel's page as YouTube sends it: 30 videos, 12 Shorts and two playlists, with posts. */
internal fun testYtChannel(posts: Boolean = true) = YtChannelPage(item("v0", "").copy(videoId = null, title = "TDP Fyp", type = MediaItem.TYPE_CHANNEL)).apply {
    head = YtChannel.Head("TDP Fyp", "@TDPFyp", listOf("666K subscribers", "8.3K videos"),
        "Clips and full episodes of the podcast, new ones every day at 6 pm. For business, write to the address on the channel's website. ".repeat(3), null, "https://example.invalid/banner.jpg", posts)
    use(listOf(
        Yt.Row("Videos", (0 until 30).map { item("v$it", "Video number $it of the channel, with a title that takes two lines on most cards") }, null),
        Yt.Row("Shorts", (0 until 12).map { item("s$it", "Short number $it", short = true) }, null),
        Yt.Row("Podcast season 2", (0 until 4).map { item("p$it", "Episode $it") }, null),
        Yt.Row("Politics", (0 until 3).map { item("q$it", "Politics $it") }, null)))
    done = true
    if (posts) this.posts += (1..3).map { n -> CommunityPost("post$n", "TDP Fyp", "UCtdp", null, "$n days ago", listOf(CommunityPost.TextRun("Post number $n: which guest should come back?", null, null, null)), "${n}K", null,
        when (n) {
            1 -> CommunityPost.Attachment(null, null, CommunityPost.Poll(listOf("The first one", "The second one"), "4K votes"))
            2 -> CommunityPost.Attachment(null, CommunityPost.AttachedVideo("v2", "The video of the post", null, "10:00", "TDP Fyp"), null)
            else -> null
        }, null, false, null, null) }
}

@Composable
private fun Page(wide: Boolean, page: YtChannelPage) = CompositionLocalProvider(LocalWide provides wide) { CloudStreamTheme { Box(Modifier.fillMaxSize()) {
    GlassBackdrop(Modifier.fillMaxSize())
    ytChannelForTests(page)
    YouTubeScreen()
} } }

/** A channel's page on a tablet: banner, photo, numbers, Subscribe, tabs and videos. */
class YtChannelPageTest {
    init { io.github.sherazi5110.cloudstream.Extras.openForTests(true) }
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Before fun setUp() { App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context); ThemeState.load(); setMode(ThemeMode.GLASS); ytOfflineForTests = true; tvForTests = false; Music.showForTests(null, emptyList(), 0, emptyList(), emptyList()) }
    @After fun tearDown() { setMode(ThemeMode.DARK); ytOfflineForTests = false; tvForTests = null }

    @Test fun videos() = paparazzi.snapshot("yt-channel") { Page(true, testYtChannel()) }
    @Test fun posts() = paparazzi.snapshot("yt-channel-posts") { Page(true, testYtChannel().apply { postsOpen = true }) }
}

class YtChannelPhoneTest {
    init { io.github.sherazi5110.cloudstream.Extras.openForTests(true) }
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Before fun setUp() { App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context); ThemeState.load(); setMode(ThemeMode.GLASS); ytOfflineForTests = true; tvForTests = false; Music.showForTests(null, emptyList(), 0, emptyList(), emptyList()) }
    @After fun tearDown() { setMode(ThemeMode.DARK); ytOfflineForTests = false; tvForTests = null }

    @Test fun shorts() = paparazzi.snapshot("yt-channel-phone-shorts") { Page(false, testYtChannel().apply { show(tabs[1]) }) }
}
