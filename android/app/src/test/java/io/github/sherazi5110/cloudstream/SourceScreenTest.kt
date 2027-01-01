package io.github.sherazi5110.cloudstream

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import coil3.asImage
import com.android.resources.ScreenOrientation
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import io.github.sherazi5110.cloudstream.player.PlayerController.Place
import io.github.sherazi5110.cloudstream.player.PlayerController.PlaceState
import io.github.sherazi5110.cloudstream.ui.CloudStreamTheme
import io.github.sherazi5110.cloudstream.ui.SourceScreen
import io.github.sherazi5110.cloudstream.ui.SourceState
import io.github.sherazi5110.cloudstream.ui.ThemeState
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Made-up sources for the screen Play opens (its pictures, and the remote's test). */
internal object SampleSources {
    private val api = object : com.lagradost.cloudstream3.MainAPI() { override var name = "MovieBox"; override var mainUrl = "https://example.com" }
    private fun link(source: String, name: String, q: Int, i: Int) = kotlinx.coroutines.runBlocking {
        com.lagradost.cloudstream3.utils.newExtractorLink(source, name, "https://example.com/$source/$i.mp4", com.lagradost.cloudstream3.utils.ExtractorLinkType.VIDEO) { quality = q }
    }
    private val own = (listOf("MovieBox 4K [Hindi + English]" to 2160, "MovieBox 1080p English" to 1080, "FastServer 1080p" to 1080, "FastServer 720p Hindi" to 720) +
        (5..12).map { "Mirror $it" to 720 }).mapIndexed { i, (n, q) -> link("MovieBox", n, q, i) }
    private val addon = listOf(
        "CloudStreams 4K DV | HDR10+ · Silent.Peak.S01E01.The.Long.Way.Up.2160p.WEB-DL.DDP5.1.DV.HDR10Plus.H.265.mkv 👤 6 💾 9.74 GB" to 2160,
        "CloudStreams 1080p · Silent Peak S01E01 The Long Way Up 1080p WEB-DL AAC2.0 H.264 👤 84 💾 2.02 GB 🇬🇧 / 🇮🇹" to 1080).mapIndexed { i, (n, q) -> link("CloudStreams", n, q, i) }

    fun state(searching: Boolean = false, others: Boolean = true) = kotlinx.coroutines.runBlocking {
        val r = api.newTvSeriesLoadResponse("Silent Peak", "https://example.com/1", com.lagradost.cloudstream3.TvType.TvSeries, emptyList()) { backgroundPosterUrl = "https://example.com/hero.jpg" }
        SourceState(r, Playable("S1E1 · The Long Way Up", "1", 1, 1, "The Long Way Up"), true, "MovieBox", if (others) own + addon else own, { it.source }, searching, null,
            listOf("Eclipsia", "AnimePark", "NetStar", "CineHub", "ToonBox").map { Place(it, Place.Kind.EXTENSION) } + listOf("CloudStreams", "OpenAddon").map { Place(it, Place.Kind.ADDON) } + Place("Nuvio plugins", Place.Kind.PLUGINS),
            if (others) mapOf("CloudStreams" to PlaceState.DONE, "Eclipsia" to PlaceState.SEARCHING, "NetStar" to PlaceState.DONE) else emptyMap(), own[1])
    }
}

/** The sources screen in its three shapes, and on a TV. */
abstract class SourceScreenShots(device: DeviceConfig, private val tv: Boolean = false) {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = device, maxPercentDifference = 0.1)

    private val art by lazy {
        android.graphics.Bitmap.createBitmap(320, 180, android.graphics.Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until height) for (x in 0 until width) {
                val hill = 110 - kotlin.math.abs((x % 150) - 75) * 2 / 3 + x / 20
                setPixel(x, y, if (y > hill) android.graphics.Color.rgb(18, 44, 52) else android.graphics.Color.rgb(60 + y, 90 + y / 2, 140 - y / 3))
            }
        }
    }

    @Before fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        io.github.sherazi5110.cloudstream.ui.tvForTests = tv
    }
    @After fun tearDown() { io.github.sherazi5110.cloudstream.ui.tvForTests = null }

    @OptIn(coil3.annotation.ExperimentalCoilApi::class)
    @Test fun sources() = paparazzi.snapshot("sources") {
        androidx.compose.runtime.CompositionLocalProvider(coil3.compose.LocalAsyncImagePreviewHandler provides coil3.compose.AsyncImagePreviewHandler { art.asImage() },
            androidx.compose.ui.platform.LocalInspectionMode provides true) {
            CloudStreamTheme { SourceScreen(SampleSources.state(), {}, {}, {}, {}) }
        }
    }
}

class SourceScreenPhoneTest : SourceScreenShots(DeviceConfig.PIXEL_5)
class SourceScreenPortraitTest : SourceScreenShots(DeviceConfig.NEXUS_10.copy(orientation = ScreenOrientation.PORTRAIT))
class SourceScreenTabletTest : SourceScreenShots(DeviceConfig.NEXUS_10.copy(orientation = ScreenOrientation.LANDSCAPE))
class SourceScreenTvTest : SourceScreenShots(DeviceConfig.NEXUS_10.copy(screenWidth = 1920, screenHeight = 1080, density = com.android.resources.Density.HIGH, orientation = ScreenOrientation.LANDSCAPE), tv = true)
