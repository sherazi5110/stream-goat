package io.github.sherazi5110.cloudstream.ui

import android.os.Looper
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * Measures TV scrolling: a Home-like page (rows of posters in a column, the real TvRowScroll and card), moved with
 * the D-pad. For each scrolling rule it counts how often the page moves up/down while you only move sideways along a
 * row (it shouldn't), and how often the row itself slides (only near its edges). Prints a table; the asserts are the
 * targets the plan sets.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-mdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
@OptIn(ExperimentalTestApi::class, ExperimentalFoundationApi::class)
class TvScrollMeasureTest {
    @get:Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Before fun setUp() { FocusKeeper.reset(); FocusKeeper.settle = 0; tvForTests = true }
    @After fun tearDown() { FocusKeeper.reset(); FocusKeeper.settle = 150; tvForTests = null }

    private fun settle() { repeat(3) { rule.waitForIdle(); shadowOf(Looper.getMainLooper()).idle() }; rule.waitForIdle() }
    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; settle() }

    data class Result(val pageMoves: Int, val pagePx: Int, val rowMoves: Int)

    /** The rule the page used before today (always aims the row at 44% from the top). */
    private val oldLower = object : BringIntoViewSpec {
        override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
            if (size >= containerSize * 0.55f) offset else offset - containerSize * 0.44f
    }

    /** The proposed row rule: the selected poster keeps a card's space from the edges; in between, nothing moves. */
    private val edgeReveal = object : BringIntoViewSpec {
        override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
            val margin = size
            return when {
                offset >= margin && offset + size <= containerSize - margin -> 0f
                offset + size > containerSize - margin -> offset + size - (containerSize - margin)
                else -> offset - margin
            }
        }
    }

    private fun measure(page: BringIntoViewSpec, row: BringIntoViewSpec?): Result {
        var pageState: LazyListState? = null
        var rowState: LazyListState? = null
        var pageMoves = 0; var pagePx = 0; var rowMoves = 0
        var counting = false
        rule.setContent {
            val list = rememberLazyListState().also { pageState = it }
            LaunchedEffect(list) {
                var last = list.firstVisibleItemIndex * 100000 + list.firstVisibleItemScrollOffset
                snapshotFlow { list.firstVisibleItemIndex * 100000 + list.firstVisibleItemScrollOffset }.collect { v ->
                    if (counting && v != last) { pageMoves++; pagePx += kotlin.math.abs(v - last) % 100000 }
                    last = v
                }
            }
            FocusKeeperRoot { keeper ->
                CompositionLocalProvider(LocalBringIntoViewSpec provides page) {
                    LazyColumn(keeper.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 96.dp)) {
                        item { Box(Modifier.height(300.dp)) }     // the banner
                        items(6) { r ->
                            TvRowScroll { state ->
                                if (r == 0) rowState = state
                                val body = @androidx.compose.runtime.Composable {
                                    LazyRow(state = state, contentPadding = PaddingValues(horizontal = 40.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        items((0 until 20).toList(), key = { it }) { i ->
                                            Column(Modifier.width(140.dp)) {
                                                Box(Modifier.size(140.dp, 210.dp).card { }.testTag("r$r-$i"))
                                            }
                                        }
                                    }
                                }
                                if (row != null) CompositionLocalProvider(LocalBringIntoViewSpec provides row) { body() } else body()
                            }
                        }
                    }
                }
            }
        }
        settle()
        rule.onNodeWithTag("r0-0").requestFocus(); settle()
        var lastRow = rowState!!.firstVisibleItemIndex * 100000 + rowState!!.firstVisibleItemScrollOffset
        counting = true
        repeat(10) {
            press(Key.DirectionRight)
            val now = rowState!!.firstVisibleItemIndex * 100000 + rowState!!.firstVisibleItemScrollOffset
            if (now != lastRow) rowMoves++
            lastRow = now
        }
        counting = false
        return Result(pageMoves, pagePx, rowMoves)
    }

    @Test fun `before - the page jumped while moving along a row`() {
        val r = measure(oldLower, null).also { report("old page rule + app's row rule", it) }
        org.junit.Assert.assertTrue("the old rule should show the jumps it's kept as a record of", r.pageMoves > 0)
    }

    /** The targets: moving along a row never moves the page, and the row only slides near its edges. */
    @Test fun `now - the page stays still and the row slides only near its edges`() {
        val r = measure(LowerScroll, null).also { report("app's page rule + app's row rule", it) }
        org.junit.Assert.assertEquals("page moves while moving along a row", 0, r.pageMoves)
        org.junit.Assert.assertTrue("row slid on ${r.rowMoves} of 10 presses", r.rowMoves <= 7)
    }

    private fun report(name: String, r: Result) {
        println("MEASURE | $name | page moved ${r.pageMoves} times (${r.pagePx} px) | row slid ${r.rowMoves} of 10 presses")
    }
}
