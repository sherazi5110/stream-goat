package io.github.sherazi5110.cloudstream

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import io.github.sherazi5110.cloudstream.ui.AppRoot
import io.github.sherazi5110.cloudstream.ui.CloudStreamTheme
import io.github.sherazi5110.cloudstream.ui.GlassBackdrop
import io.github.sherazi5110.cloudstream.ui.Nav
import io.github.sherazi5110.cloudstream.ui.Tab
import io.github.sherazi5110.cloudstream.ui.ThemeMode
import io.github.sherazi5110.cloudstream.ui.ThemeState
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The theme without saving it (the test's settings store can't write). */
internal fun setMode(m: ThemeMode) {
    @Suppress("UNCHECKED_CAST")
    (ThemeState::class.java.getDeclaredField("mode\$delegate").apply { isAccessible = true }.get(ThemeState) as androidx.compose.runtime.MutableState<ThemeMode>).value = m
}

/** The accent without saving it. */
internal fun setAccent(hex: String) {
    @Suppress("UNCHECKED_CAST")
    (ThemeState::class.java.getDeclaredField("accentHex\$delegate").apply { isAccessible = true }.get(ThemeState) as androidx.compose.runtime.MutableState<String>).value = hex
}

/** The liquid glass theme: panels must stay dark glass with readable text (they used to turn white). */
class GlassThemeTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.NEXUS_10.copy(orientation = com.android.resources.ScreenOrientation.LANDSCAPE), maxPercentDifference = 0.1)

    @Before
    fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        setMode(ThemeMode.GLASS)
        Nav.stack.clear()
    }

    @After
    fun tearDown() { setMode(ThemeMode.DARK); setAccent(io.github.sherazi5110.cloudstream.ui.Accent.GOLD.hex) }

    /** Every dark tone comes from the chosen colour: a red theme has no blue cast, a green one no purple. */
    @Test fun toneFollowsAccent() {
        val p = io.github.sherazi5110.cloudstream.ui.Palette
        setAccent("#e8194f")
        for (c in listOf(p.background, p.pane(1f), p.panel, p.card)) org.junit.Assert.assertTrue("$c", c.red > c.blue && c.red > c.green)
        setAccent("#22c55e")
        for (c in listOf(p.background, p.pane(1f), p.panel, p.card)) org.junit.Assert.assertTrue("$c", c.green > c.red && c.green > c.blue)
    }

    /** Whatever the colour: white, grey and coloured text stay readable where the glass background is brightest. */
    @Test fun textReadsOnEveryColour() {
        val p = io.github.sherazi5110.cloudstream.ui.Palette
        fun contrast(a: Float, b: Float) = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
        for (hex in io.github.sherazi5110.cloudstream.ui.Accent.entries.map { it.hex } + listOf("#22b8f0", "#22c55e", "#ffffff", "#ffff00", "#000000", "#2563eb")) {
            setAccent(hex)
            val lit = androidx.compose.ui.graphics.lerp(androidx.compose.ui.graphics.lerp(p.ink(0.27f), p.glow(p.accent), 0.46f), p.glow(p.accent), 0.10f).luminance()
            for ((what, c, least) in listOf(Triple("white", p.text, 6.5f), Triple("grey", p.muted, 3.2f), Triple("accent", p.accentText, 3.2f)))
                if (hex != "#000000" || what != "accent") org.junit.Assert.assertTrue("$what on $hex: ${contrast(c.luminance(), lit)}", contrast(c.luminance(), lit) >= least)
        }
    }

    @Test fun tabletHome() = paparazzi.snapshot("glass-tablet-home") { CloudStreamTheme { AppRoot() } }

    @Test fun sourcesPanel() {
        val links = kotlinx.coroutines.runBlocking {
            listOf("HubDrive HubCloud [FSLv2] 1080p WEB-DL x264 2.1 GB", "Hblinks HubCloud [Pixeldrain] 1080p 10bit HEVC 1.4 GB",
                "HubDrive HubCloud [FSL Server] 720p WEB-DL 900 MB").mapIndexed { i, name ->
                com.lagradost.cloudstream3.utils.newExtractorLink("HDHub4U", name, "https://example.com/$i.mkv") { quality = if (i == 2) 720 else 1080 }
            }
        }
        paparazzi.snapshot("glass-sources-panel") {
            CloudStreamTheme {
                Box(Modifier.fillMaxSize()) {
                    GlassBackdrop(Modifier.fillMaxSize())
                    io.github.sherazi5110.cloudstream.ui.SourcesPanel(links, links[0].url, searching = true, onPick = {}, onClose = {}, onExternal = {})
                }
            }
        }
    }

    @Test fun styleSidePanel() = paparazzi.snapshot("glass-subtitle-style") {
        CloudStreamTheme { Box(Modifier.fillMaxSize()) { GlassBackdrop(Modifier.fillMaxSize()); io.github.sherazi5110.cloudstream.ui.SubtitleStylePanel(onApply = {}, onClose = {}) } }
    }
}

/** Liquid glass on a phone: the floating tab bar over the page. */
class GlassPhoneTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Before
    fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
        setMode(ThemeMode.GLASS)
        Nav.stack.clear(); Nav.tab = Tab.MORE
    }

    @After
    fun tearDown() { setMode(ThemeMode.DARK); Nav.tab = Tab.HOME }

    @Test fun settings() = paparazzi.snapshot("glass-phone-settings") { CloudStreamTheme { AppRoot() } }
}
