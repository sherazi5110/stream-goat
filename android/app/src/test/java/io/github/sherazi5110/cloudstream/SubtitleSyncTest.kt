package io.github.sherazi5110.cloudstream

import androidx.media3.common.Format
import androidx.media3.exoplayer.BaseRenderer
import androidx.media3.exoplayer.RendererCapabilities
import io.github.sherazi5110.cloudstream.player.OffsetTextRenderer
import io.github.sherazi5110.cloudstream.player.SubtitleOffset
import org.junit.Assert.assertEquals
import org.junit.Test

/** Sync subtitles with ExoPlayer (#133): its subtitle renderer is given the time moved by the chosen amount. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SubtitleSyncTest {
    private class Seen : BaseRenderer(androidx.media3.common.C.TRACK_TYPE_TEXT) {
        var last = -1L
        override fun getName() = "seen"
        override fun supportsFormat(format: Format) = RendererCapabilities.create(androidx.media3.common.C.FORMAT_HANDLED)
        override fun render(positionUs: Long, elapsedRealtimeUs: Long) { last = positionUs }
        override fun isReady() = true
        override fun isEnded() = false
    }

    @Test fun subtitlesLaterAndEarlier() {
        val inner = Seen(); val offset = SubtitleOffset()
        val r = OffsetTextRenderer(inner, offset)
        r.render(10_000_000, 0); assertEquals(10_000_000, inner.last)
        offset.us = 2_000_000          // 2 s later: the subtitles see 8 s at 10 s
        r.render(10_000_000, 0); assertEquals(8_000_000, inner.last)
        offset.us = -1_500_000         // 1.5 s earlier: they see 11.5 s
        r.render(10_000_000, 0); assertEquals(11_500_000, inner.last)
    }
}
