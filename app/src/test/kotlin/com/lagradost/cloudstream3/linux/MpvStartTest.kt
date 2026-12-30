package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.linux.ui.EngineEvents
import com.lagradost.cloudstream3.linux.ui.Mpv
import com.lagradost.cloudstream3.linux.ui.MpvEngine
import com.lagradost.cloudstream3.linux.ui.VideoView
import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Test
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * How long a stream like NetMirror's takes to start on a server that answers in 250 ms: three qualities, twelve audio
 * languages and ten subtitle languages in one master playlist. FFmpeg reads the playlist and the first piece of every
 * one of them, one after another, before the first picture; the proxy fetches them side by side and leaves out the
 * qualities that aren't played. Needs libmpv and ffmpeg (skipped without them).
 */
class MpvStartTest {
    private fun ffmpeg(vararg args: String) =
        ProcessBuilder(listOf("ffmpeg", "-loglevel", "error", "-y") + args).redirectErrorStream(true).start().waitFor() == 0

    @Test
    fun `a stream with many audio languages starts quickly`() {
        if (!Mpv.available || runCatching { ffmpeg("-version") }.getOrDefault(false).not()) {
            println("libmpv or ffmpeg not installed; skipping")
            return
        }
        val dir = kotlin.io.path.createTempDirectory("mpv-start").toFile()
        File(dir, "v").mkdirs(); File(dir, "a").mkdirs()
        assertTrue(ffmpeg("-f", "lavfi", "-i", "testsrc=size=320x180:rate=10", "-t", "120", "-c:v", "libx264", "-g", "60", "-preset", "ultrafast",
            "-an", "-f", "hls", "-hls_time", "6", "-hls_playlist_type", "vod", "-hls_segment_filename", "$dir/v/s%03d.ts", "$dir/v/index.m3u8"))
        assertTrue(ffmpeg("-f", "lavfi", "-i", "sine", "-t", "120", "-c:a", "aac", "-b:a", "64k",
            "-f", "hls", "-hls_time", "6", "-hls_playlist_type", "vod", "-hls_segment_filename", "$dir/a/s%03d.ts", "$dir/a/index.m3u8"))
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = java.util.concurrent.Executors.newCachedThreadPool()
        val base = "http://127.0.0.1:${server.address.port}"
        val asked = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val languages = listOf("eng", "hin", "tam", "tel", "spa", "fra", "deu", "ita", "por", "jpn", "kor", "tur")
        val master = "#EXTM3U\n" +
            (0 until 10).joinToString("") { "#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"subs\",NAME=\"Sub $it\",LANGUAGE=\"s$it\",URI=\"$base/subs/$it.m3u8\"\n" } +
            languages.withIndex().joinToString("") { (i, l) -> "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aac\",LANGUAGE=\"$l\",NAME=\"$l\",DEFAULT=${if (i == 0) "YES" else "NO"},URI=\"$base/a$i/index.m3u8\"\n" } +
            listOf(1080 to 5_000_000, 720 to 2_500_000, 480 to 1_000_000).joinToString("") { (h, b) ->
                "#EXT-X-STREAM-INF:BANDWIDTH=$b,AUDIO=\"aac\",SUBTITLES=\"subs\",RESOLUTION=${h * 16 / 9}x$h\n$base/v$h/index.m3u8\n" }
        server.createContext("/") { ex ->
            val path = ex.requestURI.path
            asked += path
            Thread.sleep(250)
            val kind = path.trimStart('/').take(1)
            val body = when {
                path == "/master.m3u8" -> master.toByteArray()
                kind == "v" || kind == "a" -> File(dir, kind + "/" + path.substringAfterLast('/')).readBytes()
                else -> ByteArray(0)
            }
            ex.responseHeaders.add("Content-Type", if (path.endsWith(".m3u8")) "application/vnd.apple.mpegurl" else "video/mp2t")
            ex.sendResponseHeaders(if (body.isEmpty()) 404 else 200, if (body.isEmpty()) -1 else body.size.toLong())
            if (body.isNotEmpty()) ex.responseBody.use { it.write(body) } else ex.close()
        }
        server.start()
        runCatching { javafx.application.Platform.startup {} }
        val playing = CountDownLatch(1)
        val video = VideoView()
        val engine = MpvEngine(video, object : EngineEvents {
            override fun playing() = playing.countDown()
            override fun paused() = Unit
            override fun buffering(cache: Float) = Unit
            override fun timeChanged(ms: Long) = Unit
            override fun lengthChanged(ms: Long) = Unit
            override fun seekableChanged(seekable: Boolean) = Unit
            override fun streamAdded(audio: Boolean) = Unit
            override fun finished() = Unit
            override fun error() = Unit
        })
        try {
            val started = System.nanoTime()
            val url = open("$base/master.m3u8")
            assertTrue(engine.open(url, emptyList(), null))
            assertTrue(playing.await(60, TimeUnit.SECONDS), "never started playing")
            val seconds = (System.nanoTime() - started) / 1e9
            println("START %.1f s, %d requests: %s".format(seconds, asked.size, asked.joinToString(" ")))
            assertTrue(asked.none { "v720" in it || "v480" in it }, "only the chosen quality is read: $asked")
            // One after another it took 13.6 s on this server; side by side about 2.
            assertTrue(seconds < 8, "started after $seconds s")
            val audio = engine.audioTracks().filter { it.id() >= 0 }
            assertEquals(12, audio.size, "every language stays in the audio menu")
        } finally {
            engine.release()
            server.stop(0)
            dir.deleteRecursively()
        }
    }

    private fun open(url: String): String = StreamProxy.wrap(url, mapOf("User-Agent" to "test"), pick = { HlsVariants.pick(it, 0) }).substringBeforeLast('/') + "/playlist.m3u8"
}
