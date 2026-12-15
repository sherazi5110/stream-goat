package io.github.sherazi5110.cloudstream

import android.net.Uri
import io.github.sherazi5110.cloudstream.yt.LiveDashParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** YouTube live manifests: the first one counted from zero, refreshes only add their new segments. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
class LiveDashParserTest {
    // A YouTube-shaped live manifest: segments [first, first + count), 2 s each (timescale 1000).
    private fun mpd(first: Int, count: Int, publish: String): String {
        val t = (0 until count).joinToString("") { "<S t=\"${(first + it) * 2000L}\" d=\"2000\"/>" }
        val urls = (0 until count).joinToString("") { "<SegmentURL media=\"sq/${first + it}\"/>" }
        fun rep(id: String, mime: String) = """<AdaptationSet mimeType="$mime"><Representation id="$id" bandwidth="100000" codecs="avc1.4d401f">
            <BaseURL>https://example.invalid/$id/</BaseURL><SegmentList presentationTimeOffset="${first * 2000L}" startNumber="$first" timescale="1000">
            <SegmentTimeline>$t</SegmentTimeline>$urls</SegmentList></Representation></AdaptationSet>"""
        return """<?xml version="1.0"?><MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="dynamic" availabilityStartTime="2026-12-15T00:00:00Z"
            publishTime="$publish" minimumUpdatePeriod="PT2S" timeShiftBufferDepth="PT20S"><Period start="PT${first * 2}S">
            ${rep("v", "video/mp4")}${rep("a", "audio/mp4")}</Period></MPD>"""
    }

    @Test fun refreshesGrowOneWindowFromZero() {
        val p = LiveDashParser(); val uri = Uri.parse("https://example.invalid/live.mpd")
        val first = p.parse(uri, mpd(100, 10, "2026-12-15T01:00:00Z").byteInputStream())
        val idx = first.getPeriod(0).adaptationSets[0].representations[0].index!!
        assertEquals(0L, first.getPeriod(0).startMs)
        assertEquals(0L, idx.firstSegmentNum); assertEquals(10L, idx.getSegmentCount(androidx.media3.common.C.TIME_UNSET))
        // Next refresh: the window slid 3 segments; only those 3 are added at the end.
        val second = p.parse(uri, mpd(103, 10, "2026-12-15T01:00:06Z").byteInputStream())
        assertSame(first, second)
        val idx2 = second.getPeriod(0).adaptationSets[0].representations[0].index!!
        assertEquals(13L, idx2.getSegmentCount(androidx.media3.common.C.TIME_UNSET))
        assertEquals("https://example.invalid/v/sq/112", idx2.getSegmentUrl(12).resolveUriString("https://example.invalid/v/"))
        assertEquals(second.publishTimeMs, androidx.media3.common.util.Util.parseXsDateTime("2026-12-15T01:00:06Z"))
    }
}
