package io.github.sherazi5110.cloudstream

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import io.github.sherazi5110.cloudstream.ui.CloudStreamTheme
import io.github.sherazi5110.cloudstream.ui.NuvioTab
import io.github.sherazi5110.cloudstream.ui.Palette
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Extensions → Nuvio plugins on a phone and a TV. */
class NuvioPageTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Before fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        fun plugin(n: String, on: Boolean, about: String, vararg types: String) = NuvioPlugins.Plugin("https://r.example/manifest.json#$n", n, "1.2.0", about, "$n.js", types.toList(), listOf("en"), null, true, on)
        val list = listOf(plugin("Alpha", true, "Films in up to 4K", "movie"), plugin("Beta", true, "Films and series", "movie", "tv"), plugin("Gamma", false, "Series", "tv"))
        NuvioPlugins.forTests = listOf(NuvioPlugins.Repo("https://r.example/manifest.json", "Example plugins", "A few plugins to try", true, list))
        NuvioPlugins.lastRuns[list[0].id] = NuvioPlugins.LastRun(3, 2140, null)
        NuvioPlugins.lastRuns[list[1].id] = NuvioPlugins.LastRun(0, 900, "HTTP 503")
    }
    @After fun tearDown() { NuvioPlugins.forTests = null; NuvioPlugins.lastRuns.clear() }

    private fun picture(name: String) = paparazzi.snapshot(name) { CloudStreamTheme { Box(Modifier.fillMaxSize().background(Palette.background)) { NuvioTab() } } }

    @Test fun phone() = picture("nuvio-phone")
    @Test fun tv() { paparazzi.unsafeUpdateConfig(DeviceConfig(screenWidth = 1920, screenHeight = 1080, xdpi = 320, ydpi = 320,
        orientation = com.android.resources.ScreenOrientation.LANDSCAPE, density = com.android.resources.Density.XHIGH)); picture("nuvio-tv") }
}
