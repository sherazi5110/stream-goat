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
}
