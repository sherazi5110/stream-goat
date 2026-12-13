package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A playlist's own guide (#EXTM3U url-tvg="…"), used when no guide was typed. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [35], application = android.app.Application::class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class PlaylistGuideTest {
    @Test fun readsGuideFromFirstLine() {
        assertEquals("https://i.mjh.nz/PlutoTV/us.xml.gz",
            LiveTv.playlistGuide("#EXTM3U url-tvg=\"https://i.mjh.nz/PlutoTV/us.xml.gz\"\n#EXTINF:-1,A\nhttp://a/1.m3u8"))
        assertEquals("https://a/1.xml,https://b/2.xml.gz", LiveTv.playlistGuide("#EXTM3U x-tvg-url=\"https://a/1.xml, https://b/2.xml.gz\""))
        assertNull(LiveTv.playlistGuide("#EXTM3U\n#EXTINF:-1,A\nhttp://a/1.m3u8"))
        assertNull(LiveTv.playlistGuide("<html>"))
    }

    /** LIVE_GUIDE=/path/playlist.m3u:/path/guide.xml.gz checks a real playlist's channels find programmes in its guide. */
    @Test fun realPlaylistMatchesItsGuide() {
        val paths = System.getenv("LIVE_GUIDE")?.split(':') ?: return
        val channels = LiveTv.parseM3u("s", java.io.File(paths[0]).readText())
        val guide = LiveTv.parseXmltv(java.io.File(paths[1]).inputStream())
        val matched = channels.count { c -> c.epgId != null && guide[c.epgId]?.isNotEmpty() == true }
        println("channels=${channels.size} guideChannels=${guide.size} matched=$matched")
        assertTrue(matched > channels.size / 2)
    }
}
