package io.github.sherazi5110.cloudstream

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import io.github.sherazi5110.cloudstream.ui.CloudStreamTheme
import io.github.sherazi5110.cloudstream.ui.Deck
import io.github.sherazi5110.cloudstream.ui.GlassBackdrop
import io.github.sherazi5110.cloudstream.ui.Palette
import io.github.sherazi5110.cloudstream.ui.ThemeMode
import io.github.sherazi5110.cloudstream.ui.ThemeState
import io.github.sherazi5110.cloudstream.ui.Turntable
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.math.hypot

/** The full music player's record player: the arm on the record while it plays, on its rest when it doesn't. */
class TurntableTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Before fun setUp() { App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context); ThemeState.load() }
    @After fun tearDown() { setMode(ThemeMode.DARK); Music.showForTests(null, emptyList(), 0, emptyList(), emptyList()) }

    private fun picture(name: String, mode: ThemeMode, playing: Boolean, played: Float = 0f) {
        setMode(mode); Music.showForTests(Music.Track("song", "A song", "Someone", null, 200), emptyList(), (played * 200_000).toLong(), emptyList(), emptyList(), on = playing)
        paparazzi.snapshot(name) { CloudStreamTheme { Box(Modifier.fillMaxSize().background(Palette.background), contentAlignment = Alignment.Center) {
            if (mode == ThemeMode.GLASS) GlassBackdrop(Modifier.fillMaxSize())
            Turntable(null, Modifier.fillMaxWidth(0.94f))
        } } }
    }

    @Test fun playing() = picture("turntable-playing", ThemeMode.GLASS, playing = true, played = 0.4f)
    @Test fun paused() = picture("turntable-paused", ThemeMode.GLASS, playing = false)
    @Test fun amoled() = picture("turntable-amoled", ThemeMode.AMOLED, playing = true)

    /** The needle is on the record's grooves from the first second to the last, and off the platter on its rest. */
    @Test fun needle() {
        fun out(angle: Float) = Deck.needle(angle).let { hypot(it.x - Deck.centre.x, it.y - Deck.centre.y) }
        assertTrue(out(Deck.angle(0f)) in Deck.RECORD * 0.9f..Deck.RECORD)
        assertTrue(out(Deck.angle(1f)) in Deck.RECORD * Deck.LABEL..Deck.RECORD * 0.6f)
        assertTrue(out(0f) > Deck.PLATTER)
        for (i in 1..20) assertTrue(out(Deck.angle(i / 20f)) < out(Deck.angle((i - 1) / 20f)))
    }
}
