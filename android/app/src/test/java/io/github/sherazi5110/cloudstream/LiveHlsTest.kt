package io.github.sherazi5110.cloudstream

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** TV addresses with no ending (Samsung TV Plus, Plex) that redirect to a live playlist are recognised as one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class LiveHlsTest {
    @Before fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, RuntimeEnvironment.getApplication())
    }

    @Test fun findsPlaylistsWithoutAnEnding(): Unit = runBlocking {
        // path -> (status line, extra headers, body)
        val routes = mapOf(
            "/stvp-US1" to Triple("302 Found", "Location: /live/sc-1.m3u8\r\n", ""),
            "/live/sc-1.m3u8" to Triple("200 OK", "", "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow.m3u8\n"),
            "/parts/abc/" to Triple("200 OK", "", "\uFEFF#EXTM3U\n#EXTINF:6,\nseg.ts\n"),
            "/video" to Triple("200 OK", "", "G" + "\u0000".repeat(2000)),
        )
        val server = java.net.ServerSocket(0, 16, java.net.InetAddress.getByName("127.0.0.1"))
        Thread {
            while (!server.isClosed) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                s.use { c ->
                    val path = c.getInputStream().bufferedReader().readLine().orEmpty().split(' ').getOrNull(1).orEmpty().substringBefore('?')
                    val (status, extra, body) = routes[path] ?: Triple("404 Not Found", "", "")
                    val b = body.toByteArray()
                    c.getOutputStream().apply { write("HTTP/1.1 $status\r\n${extra}Content-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(b); flush() }
                }
            }
        }.apply { isDaemon = true }.start()
        try {
            val base = "http://127.0.0.1:${server.localPort}"
            assertTrue(LiveTv.isHls("$base/stvp-US1", emptyMap()))
            assertTrue(LiveTv.isHls("$base/parts/abc/?X-Plex-Token=t", emptyMap()))
            assertFalse(LiveTv.isHls("$base/video", emptyMap()))
            assertTrue(LiveTv.isHls("https://example.invalid/a.m3u8?x=1", emptyMap()))
            assertFalse(LiveTv.isHls("https://example.invalid/a.ts", emptyMap()))
        } finally { server.close() }
    }
}
