package io.github.sherazi5110.cloudstream

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class PodcastsTest {
    private val rss = """<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd" xmlns:content="http://purl.org/rss/1.0/modules/content/">
<channel><title>Show</title><description><![CDATA[<p>A <b>show</b> about things.</p>]]></description>
<item><title>Episode two</title><guid>ep-2</guid><pubDate>Tue, 15 Dec 2026 10:00:00 +0000</pubDate>
<itunes:duration>1:02:03</itunes:duration><description><![CDATA[<p>Second</p>]]></description>
<enclosure url="https://example.com/2.mp3" type="audio/mpeg" length="123"/><itunes:image href="https://example.com/2.jpg"/></item>
<item><title>Episode one</title><guid>ep-1</guid><pubDate>Mon, 14 Dec 2026 10:00:00 +0000</pubDate>
<itunes:duration>754</itunes:duration><enclosure url="https://example.com/1.mp3" type="audio/mpeg"/></item>
<item><title>No audio</title><guid>ep-0</guid></item>
</channel></rss>"""

    @Test fun `episodes, their audio, times and lengths come from the feed`() {
        var about = ""
        val eps = Podcasts.parseFeed(rss, "https://example.com/show.jpg") { about = it }
        assertEquals(listOf("ep-2", "ep-1"), eps.map { it.guid })
        assertEquals(3723L, eps[0].durationSec)
        assertEquals(754L, eps[1].durationSec)
        assertEquals("https://example.com/2.jpg", eps[0].image)
        assertEquals("https://example.com/show.jpg", eps[1].image)
        assertTrue(eps[0].date > 0)
        assertTrue(about.contains("show"))
    }

    @Test fun `live probe of Apple's directory`() {
        Assume.assumeTrue(System.getProperty("yt.live") == "1")
        runBlocking {
            val found = Podcasts.search("news")
            println("SEARCH ${found.size} ${found.firstOrNull()}")
            val top = Podcasts.top("1303", 5)
            println("TOP ${top.map { it.title }}")
            assertTrue(found.isNotEmpty() && top.isNotEmpty())
        }
    }
}
