package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Continue Watching: what was just watched is the first card on screen, not hidden to the left of the ones before. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1280dp-h720dp-land")
@ConscryptMode(ConscryptMode.Mode.OFF)
class NewestFirstTest {
    @get:Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private var titles by mutableStateOf((1..12).map { "t$it" })
    private var onScreen by mutableStateOf(true)
    private lateinit var row: LazyListState

    private fun show(newestFirst: Boolean) = rule.setContent {
        val holder = rememberSaveableStateHolder()
        if (onScreen) holder.SaveableStateProvider("home") {
            row = rememberLazyListState()
            if (newestFirst) NewestFirst(row, titles.first())
            LazyRow(Modifier.width(600.dp), state = row) { items(titles, key = { it }) { Box(Modifier.size(200.dp)) } }
        }
    }

    private fun firstCard(): String { rule.waitForIdle(); return titles[row.firstVisibleItemIndex] }

    @Test fun `a new title shows at once`() {
        show(newestFirst = true)
        assertEquals("t1", firstCard())
        titles = listOf("new") + titles
        assertEquals("new", firstCard())
    }

    @Test fun `also when the row was scrolled and off screen`() {
        show(newestFirst = true)
        rule.waitForIdle(); rule.runOnUiThread { runBlocking { row.scrollToItem(5) } }
        assertEquals("t6", firstCard())
        // Leaving and coming back without watching anything keeps the place.
        onScreen = false; rule.waitForIdle(); onScreen = true
        assertEquals("t6", firstCard())
        // t6 was watched: it's the newest now.
        onScreen = false; rule.waitForIdle()
        titles = listOf("t6") + (titles - "t6"); onScreen = true
        assertEquals("t6", firstCard())
        assertEquals(0, row.firstVisibleItemIndex)
    }

    /** What a row does by itself (why [NewestFirst] is there). */
    @Test fun `without it the new one is hidden`() {
        show(newestFirst = false)
        rule.waitForIdle()
        titles = listOf("new") + titles
        assertEquals("t1", firstCard())
    }
}
