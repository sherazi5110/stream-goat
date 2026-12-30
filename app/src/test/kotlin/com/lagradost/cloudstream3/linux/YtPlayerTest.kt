package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.linux.ui.EngineKind
import com.lagradost.cloudstream3.linux.ui.Mpv
import com.lagradost.cloudstream3.linux.ui.Vlc
import com.lagradost.cloudstream3.linux.ui.YtSession
import com.lagradost.cloudstream3.linux.yt.Yt
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The YouTube tab's player with a pretend YouTube: the picture and the sound in files of their own, links that stop
 * working in the middle of a video. Needs libmpv, ffmpeg and a screen (skipped without them).
 */
class YtPlayerTest {
    private fun <T> fx(block: () -> T): T {
        var out: Result<T>? = null
        val done = CountDownLatch(1)
        javafx.application.Platform.runLater { out = runCatching(block); done.countDown() }
        assertTrue(done.await(20, TimeUnit.SECONDS), "the UI thread is stuck")
        return out!!.getOrThrow()
    }

    private fun until(what: String, seconds: Int = 25, test: () -> Boolean) {
        val end = System.currentTimeMillis() + seconds * 1000
        while (System.currentTimeMillis() < end) { if (fx(test)) return; Thread.sleep(50) }
        error("never happened: $what (at ${YtSession.position}, ${YtSession.height}p, playing ${YtSession.playing}, error ${YtSession.error})")
    }

    @Test fun `a video with its sound in another file plays, changes quality and survives refused links`() {
        if (!TestScreen.available || !Mpv.available || !FakeYouTube.possible) { println("no screen, libmpv or ffmpeg; skipping"); return }
        Platform.init()
        val web = FakeYouTube()
        val asked = web.asked
        val find = YtSession.find; val details = YtSession.details
        YtSession.find = { web.streams() }; YtSession.details = { null }
        try {
            fx { YtSession.open(Yt.videoItem("abcdefghijk", "Test", "Channel", null, 120_000)) }
            until("playing") { YtSession.playing && YtSession.position > 300 }
            assertEquals(360, fx { YtSession.height })
            assertEquals(listOf(360, 144), fx { YtSession.qualities.map { it.first } })
            assertTrue(fx { YtSession.duration } in 119_000..121_000, "length ${YtSession.duration}")
            assertEquals(1, fx { YtSession.player!!.audioTracks().count { it.id() >= 0 } }, "the sound's file isn't playing")
            assertTrue(asked.none { it.endsWith("null") }, "asked for a whole file: $asked")

            fx { YtSession.pickCaption(YtSession.captions.first()) }
            until("captions") { YtSession.player!!.subtitleTrack() > 0 }

            fx { YtSession.seek(60_000) }
            until("seeking") { YtSession.position in 60_300..70_000 }
            fx { YtSession.changeQuality(144) }
            until("144p, from where it was") { YtSession.height == 144 && YtSession.playing && YtSession.position in 60_300..80_000 }
            until("captions after a quality change") { YtSession.player!!.subtitleTrack() > 0 }

            // YouTube refuses the links now: fresh ones, from the same place.
            web.good = 1
            fx { YtSession.seek(100_000) }
            fx { YtSession.changeQuality(360) }
            until("fresh links") { web.sets == 2 && YtSession.playing && YtSession.height == 360 && YtSession.position in 100_300..112_000 }

            fx { YtSession.changeAudioOnly(true) }
            until("the sound alone") { YtSession.playing && YtSession.height == 0 && YtSession.player!!.audioTracks().count { it.id() >= 0 } == 1 }
            assertEquals(null, fx { YtSession.error })
        } finally {
            fx { YtSession.close() }
            YtSession.find = find; YtSession.details = details
            web.close()
        }
    }

    /** VLC plays where mpv isn't there: YouTube's files don't say how long they are, and it ignored every jump in them. */
    @Test fun `VLC jumps in a video and a song too, and one paused while it opens stays paused`() {
        if (!TestScreen.available || !FakeYouTube.possible || !Mpv.available || Vlc.factory == null) { println("no screen, VLC or ffmpeg; skipping"); return }
        Platform.init()
        val web = FakeYouTube()
        val find = YtSession.find; val details = YtSession.details; val sound = Music.find; val player = Settings.playerEngine
        YtSession.find = { web.streams() }; YtSession.details = { null }; Music.find = { web.streams() }; Settings.playerEngine = "VLC"
        try {
            fx { YtSession.open(Yt.videoItem("abcdefghijk", "Test", "Channel", null, 120_000)) }
            until("playing") { YtSession.playing && YtSession.position > 300 }
            assertEquals(EngineKind.VLC, fx { YtSession.player!!.kind })
            fx { YtSession.seek(60_000) }
            until("the jump") { YtSession.position in 60_300..70_000 }
            fx { YtSession.changeQuality(144); YtSession.pause() }
            until("opened, and paused") { !YtSession.playing && !YtSession.loading && YtSession.position >= 59_000 }
            fx { YtSession.toggle() }
            until("on from there") { YtSession.playing && YtSession.position in 60_300..80_000 }

            // A song: the video waits, jumps work, and its end plays the next one.
            val songs = (0..1).map { Music.Track("https://www.youtube.com/watch?v=songsong%03d".format(it), "Song $it", "Artist", null, 0) }
            fx { Music.play(songs[0], songs) }
            until("the song instead of the video") { Music.playing && Music.position > 300 && !YtSession.playing }
            fx { Music.seekTo(60_000) }
            until("the song's jump") { Music.position in 60_300..70_000 }
        } finally {
            fx { YtSession.close(); Music.stop() }
            YtSession.find = find; YtSession.details = details; Music.find = sound; Settings.playerEngine = player
            web.close()
        }
    }

    @Test fun `the length goes into a file's head where it's missing`() {
        fun head(version: Int, length: Long) = java.nio.ByteBuffer.allocate(200).apply {
            position(40); put("mvhd".toByteArray()); put(version.toByte()); put(ByteArray(3))
            if (version == 0) { putInt(1); putInt(2); putInt(1000); putInt(length.toInt()) } else { putLong(1); putLong(2); putInt(90_000); putLong(length) }
        }
        val short = head(0, 0); StreamProxy.sayLength(short.array(), 200, 212_345); assertEquals(212_345, short.getInt(60))
        val long = head(1, 0); StreamProxy.sayLength(long.array(), 200, 2_000); assertEquals(180_000, long.getLong(68))
        val told = head(0, 5_000); StreamProxy.sayLength(told.array(), 200, 212_345); assertEquals(5_000, told.getInt(60))
        StreamProxy.sayLength(ByteArray(10), 10, 5)
    }
}
