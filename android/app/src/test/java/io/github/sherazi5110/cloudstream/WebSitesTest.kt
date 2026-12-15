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
}
