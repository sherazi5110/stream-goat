package io.github.sherazi5110.cloudstream.ui

import android.graphics.Rect
import android.view.DisplayCutout
import android.view.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Phones: pages stay clear of the camera (in the middle, in a corner, at the side) and of the buttons at the side. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-mdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class SafeAreaTest {
    init { io.github.sherazi5110.cloudstream.Extras.openForTests(true) }
    @get:Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private var left = 0f
    private var top = 0f
    private var right = 0f
    private var width = 0f

    private fun page(insets: WindowInsets, under: Boolean = false) {
        rule.runOnUiThread { androidx.core.view.WindowCompat.setDecorFitsSystemWindows(rule.activity.window, false) }
        rule.setContent {
            Box(Modifier.fillMaxSize().onGloballyPositioned { width = it.boundsInRoot().width }) {
                Box(Modifier.fillMaxSize().sideSafe().then(if (under) Modifier.topTaken() else Modifier).topSafe()) {
                    Box(Modifier.fillMaxSize().onGloballyPositioned { val b = it.boundsInRoot(); left = b.left; top = b.top; right = b.right })
                }
            }
        }
        rule.waitForIdle()
        rule.runOnUiThread { rule.activity.window.decorView.dispatchApplyWindowInsets(insets) }
        rule.waitForIdle()
    }

    private fun insets(bar: Int, cutout: DisplayCutout, buttons: Int = 0) = WindowInsets.Builder()
        .setInsets(WindowInsets.Type.statusBars(), android.graphics.Insets.of(0, bar, 0, 0))
        .setInsets(WindowInsets.Type.navigationBars(), android.graphics.Insets.of(0, 0, buttons, 0))
        .setDisplayCutout(cutout).build()

    private fun cutout(left: Int, top: Int, hole: Rect) = DisplayCutout(android.graphics.Insets.of(left, top, 0, 0),
        if (left > 0) hole else null, if (top > 0) hole else null, null, null)

    @Test fun `a camera lower than the status bar`() {
        page(insets(24, cutout(0, 44, Rect(166, 10, 194, 38))))
        assertEquals(44f, top, 0.5f)
    }

    @Test fun `sideways, the camera at the left and the buttons at the right`() {
        page(insets(24, cutout(44, 0, Rect(10, 166, 38, 194)), buttons = 48))
        assertEquals(44f, left, 0.5f)
        assertEquals(48f, width - right, 0.5f)
        assertEquals(24f, top, 0.5f)
    }

    @Test fun `under the section chips the room at the top isn't left twice`() {
        page(insets(24, cutout(0, 44, Rect(166, 10, 194, 38))), under = true)
        assertEquals(0f, top, 0.5f)
    }

    @Test fun `the keyboard is noticed when it opens and when it closes`() {
        var open: Boolean? = null
        rule.runOnUiThread { androidx.core.view.WindowCompat.setDecorFitsSystemWindows(rule.activity.window, false) }
        rule.setContent { open = keyboardOpen() }
        fun keyboard(height: Int) {
            val i = WindowInsets.Builder().setInsets(WindowInsets.Type.ime(), android.graphics.Insets.of(0, 0, 0, height)).build()
            rule.runOnUiThread { rule.activity.window.decorView.dispatchApplyWindowInsets(i) }
            rule.waitForIdle()
        }
        keyboard(0); assertEquals(false, open)
        keyboard(300); assertEquals(true, open)
        keyboard(0); assertEquals(false, open)
    }

    @Test @Config(qualifiers = "w760dp-h360dp-land-mdpi")
    fun `sideways, the open tab is scrolled into view`() {
        tvForTests = false; Nav.stack.clear(); Nav.tab = Tab.YOUTUBE
        try {
            rule.setContent { CloudStreamTheme { TopNav() } }
            rule.waitForIdle()
            // Cut off by the bar it would be narrower than its whole self.
            val tab = rule.onNodeWithText("YouTube", useUnmergedTree = true).fetchSemanticsNode()
            assertEquals(tab.size.width.toFloat(), tab.boundsInRoot.width, 1f)
        } finally { tvForTests = null; Nav.tab = Tab.HOME }
    }
}
