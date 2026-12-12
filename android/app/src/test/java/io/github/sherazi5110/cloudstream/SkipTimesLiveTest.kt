package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Live check (needs the network): the whole chain an extension title goes through to get skip times. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@org.robolectric.annotation.SQLiteMode(org.robolectric.annotation.SQLiteMode.Mode.LEGACY)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.LEGACY)
class SkipTimesLiveTest {
    @Before fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, RuntimeEnvironment.getApplication())
    }

    @Test fun showAndMovieWithoutIds() = runBlocking {
        if (System.getenv("LIVE_SKIP") != "1") return@runBlocking
        val api = object : com.lagradost.cloudstream3.MainAPI() { override var name = "Ext"; override var mainUrl = "https://ext.example" }
        val show = api.newTvSeriesLoadResponse("Game of Thrones", "https://ext.example/got", TvType.TvSeries,
            listOf(api.newEpisode("ep1") { season = 1; episode = 1 })) { year = 2011 }
        println("LIVE-SKIP show: " + SkipTimes.forEpisode(show, 1, 1, 3_720_000))
        val movie = api.newMovieLoadResponse("The Matrix", "https://ext.example/matrix", TvType.Movie, "m") { year = 1999 }
        println("LIVE-SKIP movie: " + SkipTimes.forEpisode(movie, null, null, 8_160_000))
    }
}
