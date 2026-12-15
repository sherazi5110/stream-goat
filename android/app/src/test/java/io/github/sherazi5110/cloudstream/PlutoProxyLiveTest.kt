package io.github.sherazi5110.cloudstream

import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** LIVE_PLUTO=1: a Pluto TV channel (through jmp2.uk) fetched through the stream proxy, as the player does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
class PlutoProxyLiveTest {
    @Before fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, RuntimeEnvironment.getApplication())
    }

    @Test fun throughProxy() {
        if (System.getenv("LIVE_PLUTO") != "1") return
        val client = okhttp3.OkHttpClient()
        fun get(u: String): Pair<Int, ByteArray> = client.newCall(okhttp3.Request.Builder().url(u).build()).execute().use { it.code to it.body.bytes() }
        val master = StreamProxy.wrap(System.getenv("LIVE_URL") ?: "https://jmp2.uk/plu-62ba60f059624e000781c436.m3u8", emptyMap())
        val (c1, b1) = get(master); val t1 = b1.decodeToString()
        println("master $c1\n" + t1.take(600))
        val variant = t1.lineSequence().first { it.isNotBlank() && !it.startsWith("#") }
        val (c2, b2) = get(variant); val t2 = b2.decodeToString()
        println("variant $c2\n" + t2.take(900))
        Regex("URI=\"([^\"]+)\"").find(t2)?.let { val (c, b) = get(it.groupValues[1]); println("key $c ${b.size} bytes") }
        val seg = t2.lineSequence().first { it.isNotBlank() && !it.startsWith("#") }
        val (c3, b3) = get(seg); println("segment $c3 ${b3.size} bytes")
    }

    /** LIVE_PLUTO=1 and LIVE_M3U=/path/playlist.m3u: the channel check on its first 5 channels (down to a piece of video). */
    @Test fun checkFollowsToVideo() {
        if (System.getenv("LIVE_PLUTO") != "1") return
        val list = LiveTv.parseM3u("t", java.io.File(System.getenv("LIVE_M3U") ?: return).readText()).take(5)
        val ok = kotlinx.coroutines.runBlocking { LiveTv.check(list) }
        println("check: $ok of ${list.size} work; " + list.joinToString { "${it.name}=${LiveTv.health(it)?.why ?: "ok"}" })
        org.junit.Assert.assertEquals(list.size, ok)
    }

    @Test fun traceCheck() {
        if (System.getenv("LIVE_PLUTO") != "1") return
        for ((label, client) in listOf("base" to com.lagradost.cloudstream3.app.baseClient, "plain" to okhttp3.OkHttpClient())) {
            var url = "https://jmp2.uk/plu-62ba60f059624e000781c436.m3u8"
            repeat(3) { step ->
                client.newCall(okhttp3.Request.Builder().url(url).header("User-Agent", com.lagradost.cloudstream3.USER_AGENT).build()).execute().use { r ->
                    val text = r.body.string()
                    println("$label step$step ${r.code} ${r.request.url.host} redirects=${generateSequence(r.priorResponse) { it.priorResponse }.count()}")
                    val next = text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") } ?: return@repeat
                    url = r.request.url.resolve(next).toString()
                }
            }
        }
    }
}
