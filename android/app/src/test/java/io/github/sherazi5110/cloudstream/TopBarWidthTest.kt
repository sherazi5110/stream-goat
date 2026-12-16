package io.github.sherazi5110.cloudstream

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import io.github.sherazi5110.cloudstream.ui.CloudStreamTheme
import io.github.sherazi5110.cloudstream.ui.ThemeState
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background

/** The TV top bar keeps Settings and the profile picture on a 1280-wide TV and a narrow tablet window. */
class TopBarWidthTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 1920, screenHeight = 300,
        density = com.android.resources.Density.HIGH, orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    private fun bar(name: String, w: Int) {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        paparazzi.snapshot(name) { CloudStreamTheme {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.width(w.dp)
                .background(io.github.sherazi5110.cloudstream.ui.Palette.background)) { io.github.sherazi5110.cloudstream.ui.TopNav() }
        } }
    }
    @Test fun tv1280() = bar("bar-1280", 1280)
    @Test fun window1000() = bar("bar-1000", 1000)
    @Test fun tv960() = bar("bar-960", 960)
    @Test fun tablet800() = bar("bar-800", 800)
}
