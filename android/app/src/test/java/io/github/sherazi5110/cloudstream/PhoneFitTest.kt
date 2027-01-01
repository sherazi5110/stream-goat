package io.github.sherazi5110.cloudstream

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import io.github.sherazi5110.cloudstream.ui.AppRoot
import io.github.sherazi5110.cloudstream.ui.CloudStreamTheme
import io.github.sherazi5110.cloudstream.ui.FloatingBar
import io.github.sherazi5110.cloudstream.ui.KindSwitch
import io.github.sherazi5110.cloudstream.ui.Nav
import io.github.sherazi5110.cloudstream.ui.Palette
import io.github.sherazi5110.cloudstream.ui.Tab
import io.github.sherazi5110.cloudstream.ui.ThemeState
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The phone's pages on a narrow phone (360 dp) and on a small one with large text (320 dp, 1.3×): nothing may wrap
 * letter by letter or be squeezed out of the bottom bar, as Extensions' tabs and the Settings button were in 14.0.6.
 */
class PhoneFitTest {
    init { io.github.sherazi5110.cloudstream.Extras.openForTests(true) }
    private val narrow = DeviceConfig.PIXEL_5.copy(screenWidth = 1080, screenHeight = 2220, xdpi = 480, ydpi = 480, density = com.android.resources.Density.XXHIGH)
    private val small = narrow.copy(screenWidth = 960, screenHeight = 1920, fontScale = 1.3f)

    @get:Rule val paparazzi = Paparazzi(deviceConfig = narrow, maxPercentDifference = 0.1)

    @Before fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        Nav.stack.clear()
        io.github.sherazi5110.cloudstream.ui.tvForTests = false
    }
    @After fun tearDown() { Nav.tab = Tab.HOME; io.github.sherazi5110.cloudstream.ui.tvForTests = null }

    private fun picture(tab: Tab, name: String, device: DeviceConfig = narrow) {
        Nav.tab = tab
        paparazzi.unsafeUpdateConfig(device)
        paparazzi.snapshot(name) { WithActivityResults { CloudStreamTheme { AppRoot() } } }
    }

    @Test fun extensions() = picture(Tab.EXTENSIONS, "fit-extensions")
    @Test fun extensionsSmall() = picture(Tab.EXTENSIONS, "fit-extensions-small", small)
    @Test fun settings() = picture(Tab.MORE, "fit-settings")
    @Test fun settingsSmall() = picture(Tab.MORE, "fit-settings-small", small)
    @Test fun library() = picture(Tab.LIBRARY, "fit-library")
    @Test fun librarySmall() = picture(Tab.LIBRARY, "fit-library-small", small)
    @Test fun search() = picture(Tab.SEARCH, "fit-search")
    @Test fun searchSmall() = picture(Tab.SEARCH, "fit-search-small", small)
    @Test fun home() = picture(Tab.HOME, "fit-home")
    @Test fun homeSmall() = picture(Tab.HOME, "fit-home-small", small)

    /** The bottom bar with each button open, and Extensions' switch on each kind. */
    private fun bars(name: String, device: DeviceConfig) {
        paparazzi.unsafeUpdateConfig(device)
        paparazzi.snapshot(name) { CloudStreamTheme { Column(Modifier.fillMaxSize().background(Palette.background)) {
            listOf(Tab.HOME, Tab.LIVE, Tab.PODCASTS, Tab.YOUTUBE, Tab.LIBRARY).forEach { FloatingBar(it) }
            repeat(3) { KindSwitch(it) {}; Spacer(Modifier.height(10.dp)) }
        } } }
    }
    @Test fun bars() = bars("fit-bars", narrow)
    @Test fun barsSmall() = bars("fit-bars-small", small)

    private fun tab(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        paparazzi.unsafeUpdateConfig(small)
        paparazzi.snapshot(name) { WithActivityResults { CloudStreamTheme { Column(Modifier.fillMaxSize().background(Palette.background)) { content() } } } }
    }
    @Test fun stremioSmall() = tab("fit-stremio-small") { io.github.sherazi5110.cloudstream.ui.StremioTab() }
    @Test fun nuvioSmall() = tab("fit-nuvio-small") { io.github.sherazi5110.cloudstream.ui.NuvioTab() }
}
