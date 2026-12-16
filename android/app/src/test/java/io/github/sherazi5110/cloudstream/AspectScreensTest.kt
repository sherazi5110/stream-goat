package io.github.sherazi5110.cloudstream

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import io.github.sherazi5110.cloudstream.ui.AppRoot
import io.github.sherazi5110.cloudstream.ui.CloudStreamTheme
import io.github.sherazi5110.cloudstream.ui.Nav
import io.github.sherazi5110.cloudstream.ui.Tab
import io.github.sherazi5110.cloudstream.ui.ThemeState
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The main screens on other screen shapes than the 960×540 TV: nothing may be cut off at the edges. */
abstract class AspectBase(config: DeviceConfig, private val prefix: String) {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = config, maxPercentDifference = 0.1)

    @Before
    fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        Nav.stack.clear()
    }

    @org.junit.After fun tearDown() { io.github.sherazi5110.cloudstream.ui.tvForTests = null }

    private fun shot(tab: Tab, name: String) {
        Nav.tab = tab
        paparazzi.snapshot("$prefix-$name") { WithActivityResults { CloudStreamTheme { AppRoot() } } }
    }

    @Test fun home() = shot(Tab.HOME, "home")
    @Test fun search() = shot(Tab.SEARCH, "search")
    @Test fun library() = shot(Tab.LIBRARY, "library")
    @Test fun extensions() = shot(Tab.EXTENSIONS, "extensions")
    @Test fun settings() = shot(Tab.MORE, "settings")
}

/** A 1080p TV at 1.5× (TCL and other Google TVs): 1280×720. */
class Tv1280Test : AspectBase(DeviceConfig.NEXUS_10.copy(screenWidth = 1920, screenHeight = 1080, density = Density.HIGH,
    orientation = ScreenOrientation.LANDSCAPE), "tv1280")

/** A 4:3 tablet in landscape: 1024×768. */
class Tablet43Test : AspectBase(DeviceConfig.NEXUS_10.copy(screenWidth = 2048, screenHeight = 1536, density = Density.XHIGH,
    orientation = ScreenOrientation.LANDSCAPE), "tab43")

/** A tablet in portrait, or a tall floating window: 900×1200. */
class TabletTallTest : AspectBase(DeviceConfig.NEXUS_10.copy(screenWidth = 1800, screenHeight = 2400, density = Density.XHIGH,
    orientation = ScreenOrientation.PORTRAIT), "tall")
