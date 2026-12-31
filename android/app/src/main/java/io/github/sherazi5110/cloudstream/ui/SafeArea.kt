package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

// What pages keep clear of on phones and tablets: the camera (in the middle of the top edge, in a corner, or at the
// side of a phone held sideways), the system's bars and buttons, a floating window's handle, and the keyboard.
// All of these are zero on a TV.

private val topInsets @Composable get() = WindowInsets.statusBars.union(WindowInsets.displayCutout).union(WindowInsets.captionBar)

/** Below the status bar, the camera and a floating window's handle, whichever reaches lowest. */
@Composable
fun Modifier.topSafe(): Modifier = windowInsetsPadding(topInsets.only(WindowInsetsSides.Top))

/** For what's under something that already keeps the top free: it doesn't leave that room a second time. */
@Composable
internal fun Modifier.topTaken(): Modifier = consumeWindowInsets(topInsets.only(WindowInsetsSides.Top))

/** The height [topSafe] keeps free. */
@Composable
fun topSafeHeight(): Dp = topInsets.asPaddingValues().calculateTopPadding()

/** Clear of a camera or navigation buttons at the left or right edge (a phone held sideways). */
@Composable
fun Modifier.sideSafe(): Modifier = windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal))

/** Above the three navigation buttons, for pages without the bottom bar (under the thin gesture line pages scroll on). */
@Composable
fun Modifier.buttonsSafe(): Modifier = windowInsetsPadding(WindowInsets.tappableElement.only(WindowInsetsSides.Bottom))

/** The players' controls: clear of the camera on every side, also while the system's bars are hidden. The video isn't. */
@Composable
fun Modifier.playerSafe(sides: WindowInsetsSides = WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical): Modifier =
    windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(sides))

/** The contents of a player's panel at the right edge. */
@Composable
internal fun Modifier.panelSafe(): Modifier = playerSafe(WindowInsetsSides.End + WindowInsetsSides.Vertical)

/** Whether the on-screen keyboard is open. */
@Composable
internal fun keyboardOpen(): Boolean {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val open by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    return open
}

/** A page showing a video over the whole screen (YouTube's full screen): the app's own margins make way for it. */
internal var fillsScreen by androidx.compose.runtime.mutableStateOf(false)

/** A phone (or a floating window) under 360 dp wide, or one with large text: about as little room as there is. */
internal val smallPhone: Boolean @Composable get() = !isTv && androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp < 360 || it.screenWidthDp < 400 && it.fontScale > 1.15f }

/** Text here grows with the phone's text size only up to [max] times: for switches whose names must stay on one line. */
@Composable
internal fun CappedText(max: Float = 1.1f, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale.coerceAtMost(max)), content = content)
}

/** Reaches [by] past the page's margins on both sides: a sideways-scrolling row runs to the screen's edges, not to a cut. */
internal fun Modifier.bleed(by: Dp): Modifier = layout { m, c ->
    val px = by.roundToPx()
    val p = m.measure(c.copy(minWidth = 0, maxWidth = c.maxWidth + 2 * px))
    layout(c.maxWidth, p.height) { p.place(-px, 0) }
}

/** A phone held sideways: the wide layout, but only 320 to 450 dp high. */
internal val lowScreen: Boolean @Composable get() = !isTv && isWide && androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
