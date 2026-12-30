package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.linux.yt.YtStreams
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.assertTrue

/**
 * A server with a two-minute video as YouTube has them: the picture in two qualities and the sound in files of their
 * own, given out only in pieces, behind links that can stop working ([good]).
 */
class FakeYouTube : AutoCloseable {
    private val dir = kotlin.io.path.createTempDirectory("yt-play").toFile()
    val asked = ConcurrentLinkedQueue<String>()
    /** The links that work: from this set on (each [streams] gives a new one). */
    @Volatile var good = 0
    @Volatile var sets = 0
        private set
    private val server: HttpServer
    private val base: String

    init {
        for ((name, size) in listOf("360" to "640x360", "144" to "256x144"))
            assertTrue(ffmpeg("-f", "lavfi", "-i", "testsrc=size=$size:rate=24", "-t", "120", "-c:v", "libx264", "-g", "48", "-preset", "ultrafast", "-an", "-movflags", "+dash", "$dir/$name.mp4"))
        assertTrue(ffmpeg("-f", "lavfi", "-i", "sine", "-t", "120", "-c:a", "aac", "-b:a", "64k", "-movflags", "+dash", "$dir/a.m4a"))
        File(dir, "s.vtt").writeText("WEBVTT\n\n00:00:01.000 --> 00:01:50.000\nHello there\n")
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = java.util.concurrent.Executors.newCachedThreadPool()
        base = "http://127.0.0.1:${server.address.port}"
        server.createContext("/") { ex ->
            val (_, set, name) = ex.requestURI.path.split('/')
            val range = ex.requestHeaders.getFirst("Range")
            asked += "$set/$name $range"
            val file = File(dir, name)
            runCatching {
                val m = range?.let { Regex("bytes=(\\d+)-(\\d+)").matchEntire(it) }
                when {
                    name.endsWith(".vtt") -> { ex.sendResponseHeaders(200, file.length()); ex.responseBody.write(file.readBytes()) }
                    set.toInt() < good || m == null -> ex.sendResponseHeaders(403, -1)
                    else -> {
                        val from = m.groupValues[1].toLong(); val to = minOf(m.groupValues[2].toLong(), file.length() - 1)
                        ex.responseHeaders.add("Content-Range", "bytes $from-$to/${file.length()}")
                        ex.sendResponseHeaders(206, to - from + 1)
                        java.io.RandomAccessFile(file, "r").use { f -> f.seek(from); val b = ByteArray((to - from + 1).toInt()); f.readFully(b); ex.responseBody.write(b) }
                    }
                }
            }
            ex.close()
        }
        server.start()
    }

    fun streams(): YtStreams {
        val n = sets++
        return YtStreams("Test", false, listOf(360, 144).map { YtStreams.Video(it, 24, "avc1", "$base/$n/$it.mp4", it * 1000L) },
            listOf(YtStreams.Audio(null, true, "$base/$n/a.m4a?dur=120.023", 64000)), emptyList(), listOf(YtStreams.Caption("English", "en", "$base/$n/s.vtt", false)))
    }

    override fun close() { server.stop(0); dir.deleteRecursively() }

    companion object {
        private fun ffmpeg(vararg args: String) =
            ProcessBuilder(listOf("ffmpeg", "-loglevel", "error", "-y") + args).redirectErrorStream(true).start().waitFor() == 0
        /** Whether ffmpeg is here to make the video. */
        val possible: Boolean by lazy { runCatching { ffmpeg("-version") }.getOrDefault(false) }
    }
}
