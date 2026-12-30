package com.lagradost.cloudstream3.linux.yt

import org.json.JSONObject
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The head of a channel's page, read from YouTube's answers of 2026 and of 2023. */
class YtChannelTest {
    private fun sources(vararg widths: Int) = widths.joinToString(",", "[", "]") { """{"url":"//yt3.example/w$it","width":$it,"height":10}""" }

    @Test fun `today's page header`() {
        val h = assertNotNull(YtChannel.parse(JSONObject("""{
            "header":{"pageHeaderRenderer":{"pageTitle":"TDP Fyp","content":{"pageHeaderViewModel":{
              "image":{"decoratedAvatarViewModel":{"avatar":{"avatarViewModel":{"image":{"sources":${sources(72, 120, 160)}}}}}},
              "metadata":{"contentMetadataViewModel":{"metadataRows":[
                {"metadataParts":[{"text":{"content":"\u200e@tdpfyp\u200e"}}]},
                {"metadataParts":[{"text":{"content":"666K subscribers"}},{"text":{"content":"8.3K videos"}}]}]}},
              "description":{"descriptionPreviewViewModel":{"description":{"content":"Short one"}}},
              "banner":{"imageBannerViewModel":{"image":{"sources":${sources(1060, 1707, 2560)}}}}}}}},
            "metadata":{"channelMetadataRenderer":{"title":"TDP Fyp","description":"The whole description\nin two lines"}},
            "contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"title":"Beiträge","endpoint":{"browseEndpoint":{"params":"Egljb21tdW5pdHnyBgQKAkoA"}}}},{"expandableTabRenderer":{}}]}}}""")))
        assertEquals("TDP Fyp", h.name); assertEquals("@tdpfyp", h.handle)
        assertEquals(listOf("666K subscribers", "8.3K videos"), h.numbers)
        assertEquals("The whole description\nin two lines", h.about)
        assertEquals("https://yt3.example/w160", h.photo); assertEquals("https://yt3.example/w1707", h.banner)
        assertTrue(h.hasPosts)
    }

    @Test fun `the header YouTube had before, and pages without one`() {
        val h = assertNotNull(YtChannel.parse(JSONObject("""{"header":{"c4TabbedHeaderRenderer":{"title":"Old","avatar":{"thumbnails":${sources(48, 176)}},"banner":{"thumbnails":${sources(1060)}},
            "channelHandleText":{"runs":[{"text":"@old"}]},"subscriberCountText":{"simpleText":"1M subscribers"},"videosCountText":{"runs":[{"text":"20"},{"text":" videos"}]}}}}""")))
        assertEquals("@old", h.handle); assertEquals(listOf("1M subscribers", "20 videos"), h.numbers); assertEquals("https://yt3.example/w1060", h.banner)
        assertNull(YtChannel.parse(JSONObject("{}")))
        assertNull(YtChannel.parse(JSONObject("""{"header":{"feedTabbedHeaderRenderer":{}}}""")))
    }

    /** Whole answers YouTube really sent, when the engine's sources are here. */
    @Test fun `real answers`() {
        val dir = File("../upstream/MediaServiceCore/youtubeapi/src/test/resources/browse")
        fun read(name: String) = File(dir, name).takeIf { it.isFile }?.let { assertNotNull(YtChannel.parse(JSONObject(it.readText())), name) }.also { println("$name: $it") }
        read("tv/2026.02.21_channel_sorting_options.json")?.let {
            assertEquals("Captain Jack Official", it.name); assertEquals("@captainjackofficial", it.handle)
            assertEquals(listOf("147K subscribers", "55 videos"), it.numbers); assertTrue(it.hasPosts); assertNotNull(it.photo); assertTrue(it.about!!.length > 40)
        }
        read("tv/2026.02.21_channel_search.json")?.let { assertNotNull(it.banner); assertEquals(2, it.numbers.size) }
        read("chrome/2023.12.3_channel_home.json")?.let { assertNotNull(it.photo); assertTrue(it.numbers.isNotEmpty()) }
    }
}
