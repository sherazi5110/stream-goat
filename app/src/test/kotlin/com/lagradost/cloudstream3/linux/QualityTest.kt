package com.lagradost.cloudstream3.linux

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The player's Quality menu: what a stream offers and what the player is given. */
class QualityTest {
    private val master = "#EXTM3U\n" +
        "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"hi\",NAME=\"Hindi\",URI=\"hi/192.m3u8\"\n" +
        "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"lo\",NAME=\"Hindi\",URI=\"hi/64.m3u8\"\n" +
        "#EXT-X-STREAM-INF:BANDWIDTH=5000000,AUDIO=\"hi\",RESOLUTION=1920x1080\n1080.m3u8\n" +
        "#EXT-X-STREAM-INF:BANDWIDTH=2500000,AUDIO=\"hi\",RESOLUTION=1280x720\n720.m3u8\n" +
        "#EXT-X-STREAM-INF:BANDWIDTH=900000,AUDIO=\"lo\",RESOLUTION=854x480\n480.m3u8\n"

    @Test
    fun `Settings' quality is a limit, and the lowest there is when everything is above it`() {
        val m = HlsVariants.parse(master, "https://s.example/x/master.m3u8")!!
        assertEquals(listOf(1080, 720, 480), m.variants.map { it.height })
        assertEquals(1080, HlsVariants.pick(m, 0).height)
        assertEquals(720, HlsVariants.pick(m, 720).height)
        assertEquals(720, HlsVariants.pick(m, 1000).height)
        assertEquals(480, HlsVariants.pick(m, 360).height)
    }

    @Test
    fun `the player gets one quality with its own sound`() {
        val m = HlsVariants.parse(master, "https://s.example/x/master.m3u8")!!
        val text = HlsVariants.single(m, HlsVariants.pick(m, 720))
        assertTrue("https://s.example/x/720.m3u8" in text && "https://s.example/x/hi/192.m3u8" in text, text)
        assertFalse("1080" in text || "480" in text || "64.m3u8" in text, text)
    }

    /** NetMirror hands over its playlist inline (a data: address), so its qualities never showed. */
    @Test
    fun `an inline playlist has its qualities too`() {
        var offered = emptyList<Int?>()
        val data = "data:application/vnd.apple.mpegurl;base64," + java.util.Base64.getEncoder().encodeToString(master.toByteArray())
        val url = StreamProxy.wrap(data, mapOf("Referer" to "http://127.0.0.1:9/")) { m -> offered = m.variants.map { it.height }; HlsVariants.pick(m, 480) }
        assertEquals(listOf(1080, 720, 480), offered)
        val served = java.net.URL(url).readText()
        assertEquals(1, served.lines().count { it.startsWith("#EXT-X-STREAM-INF") }, served)
        assertTrue("854x480" in served)
    }
}
