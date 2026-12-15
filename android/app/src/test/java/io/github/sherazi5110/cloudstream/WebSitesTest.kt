package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.utils.ExtractorLinkType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Your websites": addresses as typed, what counts as the same site, and which requests are videos. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class WebSitesTest {
    @Test fun addressesAsTyped() {
        assertEquals("https://example.com", WebSites.normalize(" example.com "))
        assertEquals("http://example.com/anime", WebSites.normalize("http://example.com/anime"))
        assertNull(WebSites.normalize("not a site"))
        assertNull(WebSites.normalize("localhost"))
    }

    @Test fun theSameSiteAcrossItsSubdomainsButNotOthers() {
        assertTrue(WebSites.sameSite("https://www.example.com/a", "https://example.com"))
        assertTrue(WebSites.sameSite("https://watch.example.co.uk/x", "https://example.co.uk"))
        assertFalse(WebSites.sameSite("https://ads.other.com/pop", "https://example.com"))
        assertFalse(WebSites.sameSite("https://example.co.uk", "https://other.co.uk"))
    }

    @Test fun videosAreRecognised() {
        assertEquals(ExtractorLinkType.M3U8, WebSites.mediaKind("https://cdn.x/v/master.m3u8?token=1"))
        assertEquals(ExtractorLinkType.DASH, WebSites.mediaKind("https://cdn.x/v/manifest.mpd"))
        assertEquals(ExtractorLinkType.VIDEO, WebSites.mediaKind("https://cdn.x/v/ep1.mp4"))
        assertEquals(ExtractorLinkType.VIDEO, WebSites.mediaKind("https://cdn.x/stream", "video/mp4"))
        assertNull(WebSites.mediaKind("https://cdn.x/v/seg-1.ts"))
        assertNull(WebSites.mediaKind("https://cdn.x/app.js"))
    }

    @Test fun adsAndPreviewsAreLeftOut() {
        assertTrue(Sniffer.isAd("https://pubads.g.doubleclick.net/gampad/ads?x=1"))
        assertTrue(Sniffer.isAd("https://cdn.site.com/vast/preroll.mp4"))
        assertFalse(Sniffer.isAd("https://cdn.site.com/videos/ep1.mp4"))
        assertEquals(0, Sniffer.baseScore("https://imasdk.googleapis.com/x.mp4", ExtractorLinkType.VIDEO))
        assertTrue(Sniffer.baseScore("https://cdn.x/trailer.mp4", ExtractorLinkType.VIDEO) < Sniffer.baseScore("https://cdn.x/ep.mp4", ExtractorLinkType.VIDEO))
    }

    @Test fun subtitlesWithTheirLanguageButNotThumbnails() {
        assertEquals("en", Sniffer.subtitleOf("https://cdn.x/subs/movie_en.vtt")?.lang)
        assertEquals("hin", Sniffer.subtitleOf("https://cdn.x/s/ep1.hin.srt?t=1")?.lang)
        assertEquals(null, Sniffer.subtitleOf("https://cdn.x/thumbs/sprite.vtt"))
        assertEquals(null, Sniffer.subtitleOf("https://cdn.x/app.js"))
    }

    private val master = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Hindi",LANGUAGE="hi",URI="audio/hi.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="English",LANGUAGE="en",URI="audio/en.m3u8"
        #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="s",NAME="English",LANGUAGE="en",URI="subs/en.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080,AUDIO="a",SUBTITLES="s"
        1080/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720,AUDIO="a",SUBTITLES="s"
        720/index.m3u8
    """.trimIndent()

    @Test fun aMasterPlaylistIsReadAndItsPartsHidden() {
        val h = Sniffer.readHls(master, "https://cdn.x/show/master.m3u8")
        assertTrue(h.master); assertFalse(h.live)
        assertEquals(listOf(1080, 720), h.heights)
        assertEquals(listOf("Hindi", "English"), h.audios)
        assertEquals(1, h.subs.size)
        assertTrue("https://cdn.x/show/720/index.m3u8" in h.parts)
        assertTrue("https://cdn.x/show/audio/hi.m3u8" in h.parts)
        assertEquals("1080p · HLS · 1080p · 2 audio · subtitles".substringAfter("1080p · "), Sniffer.describe(ExtractorLinkType.M3U8, h, 0, null))
        val f = WebSites.Found("https://cdn.x/show/master.m3u8", ExtractorLinkType.M3U8, "https://site.x", "Ep")
        assertEquals(100, Sniffer.scoreAfter(f, h, 0, false))
        assertEquals(0, Sniffer.scoreAfter(f, h, 0, true))
    }

    @Test fun aLiveStreamAndFileSizes() {
        val live = Sniffer.readHls("#EXTM3U\n#EXTINF:6,\nseg1.ts\n#EXTINF:6,\nseg2.ts\n", "https://e.x/live.m3u8")
        assertTrue(live.live)
        val small = WebSites.Found("https://cdn.x/ad.mp4", ExtractorLinkType.VIDEO, "https://site.x", "Ep")
        assertEquals(5, Sniffer.scoreAfter(small, null, 900_000, false))
        assertEquals(75, Sniffer.scoreAfter(small, null, 800L * 1024 * 1024, false))
        assertEquals("File · 800 MB", Sniffer.describe(ExtractorLinkType.VIDEO, null, 800L * 1024 * 1024, null))
    }
}
