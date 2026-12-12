package io.github.sherazi5110.cloudstream

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import io.github.sherazi5110.cloudstream.ui.CloudStreamTheme
import io.github.sherazi5110.cloudstream.ui.Palette
import io.github.sherazi5110.cloudstream.ui.RankedPoster
import io.github.sherazi5110.cloudstream.ui.ThemeState
import io.github.sherazi5110.cloudstream.ui.isRankedRow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Top 10 / Trending rows: which rows are ranked, and how the numbers look next to the posters. */
class RankedRowTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, maxPercentDifference = 0.1)

    @Before
    fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, paparazzi.context)
        ThemeState.load()
    }

    @Test fun names() {
        listOf("Top 10 Today", "Top 10 Movies in India", "Trending", "Trending Now", "Most Popular", "Most watched this week", "Top Picks")
            .forEach { assertTrue(it, isRankedRow(it)) }
        listOf("Action", "Latest Movies", "Popular Series", "Desktop", "Stop and go", "Recently added")
            .forEach { assertFalse(it, isRankedRow(it)) }
    }

    @Test fun look() = paparazzi.snapshot("ranked-row") {
        CloudStreamTheme {
            Box(Modifier.fillMaxSize().background(Palette.background).padding(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(1, 2, 10).forEach { n ->
                        RankedPoster(n, 110.dp) { Box(Modifier.width(110.dp).height(165.dp).background(Color(0xFF6A4C93), RoundedCornerShape(10.dp))) }
                    }
                }
            }
        }
    }
}
