package io.github.sherazi5110.cloudstream.yt

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Manual check against YouTube (network): run with -Dyt.live=1. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class YtLiveProbe {
    /** The engine hands results to Android's main thread: keep it running while waiting. */
    private fun <T> await(block: suspend () -> T): T {
        var out: Result<T>? = null
        Thread { out = runCatching { runBlocking { kotlinx.coroutines.withTimeout(60_000) { block() } } } }.start()
        while (out == null) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(50) }
        return out!!.getOrThrow()
    }

    @Test fun search() {
        Assume.assumeTrue(System.getProperty("yt.live") == "1")
        Yt.init(RuntimeEnvironment.getApplication())
        val rows = await { Yt.search("lofi").first() }
        println("ROWS " + rows.size + " " + rows.firstOrNull()?.items?.take(3)?.map { it.title + " | " + it.videoId })
        val home = await { Yt.home().first() }
        println("HOME " + home.map { it.title + ":" + it.items.size })
        val music = await { kotlinx.coroutines.withTimeoutOrNull(15_000) { var last = emptyList<Yt.Row>(); Yt.music().collect { last = it }; last } ?: emptyList() }
        for ((n, f) in listOf("TRENDING" to { Yt.trending() }, "LIVE" to { Yt.live() }, "NEWS" to { Yt.news() }, "GAMING" to { Yt.gaming() }, "SPORTS" to { Yt.sports() })) {
            val r = await { kotlinx.coroutines.withTimeoutOrNull(15_000) { var last = emptyList<Yt.Row>(); f().collect { last = it }; last } ?: emptyList() }
            println("$n " + r.sumOf { it.items.count { i -> i.isVideo } })
        }
        println("MUSIC " + music.map { it.title + ":" + it.items.count { i -> i.isVideo } })
    }

    @Test fun liveManifest() {
        Assume.assumeTrue(System.getProperty("yt.live") == "1")
        Yt.init(RuntimeEnvironment.getApplication())
        val live = await { kotlinx.coroutines.withTimeoutOrNull(20_000) { var last = emptyList<Yt.Row>(); Yt.live().collect { last = it }; last } ?: emptyList() }
            .flatMap { it.items }.firstOrNull { it.live && it.videoId != null } ?: error("no live video")
        println("LIVEVID " + live.videoId + " " + live.title)
        org.schabi.newpipe.extractor.NewPipe.init(com.lagradost.cloudstream3.DownloaderTestImpl.getInstance())
        val info = org.schabi.newpipe.extractor.stream.StreamInfo.getInfo(org.schabi.newpipe.extractor.ServiceList.YouTube, "https://www.youtube.com/watch?v=" + live.videoId)
        println("ISLIVE ${info.streamType} dash=${info.dashMpdUrl?.take(150)} hls=${info.hlsUrl?.take(150)}")
        for (u in listOfNotNull(info.dashMpdUrl?.takeIf { it.isNotBlank() }, info.hlsUrl?.takeIf { it.isNotBlank() })) {
            val r = runCatching { java.net.URL(u).openConnection().apply { setRequestProperty("User-Agent", YouTubeApi.MEDIA_USER_AGENT) }.getInputStream().bufferedReader().readText() }
            r.onFailure { println("FETCH FAIL $it") }
            r.getOrNull()?.let { t -> println("MANIFEST len=${t.length}\n" + t.take(1800)) }
        }
    }
}
