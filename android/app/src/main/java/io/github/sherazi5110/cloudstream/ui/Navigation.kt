package io.github.sherazi5110.cloudstream.ui

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The space the floating top bar takes on TV and tablets (pages other than Home start below it). */
val TopNavHeight = 84.dp

/** Home hides the top bar while its rows are scrolled up under it. */
object TopNavState {
    var hiddenOnHome by mutableStateOf(false)
}

/** The tabs in the top bar's pill (TV, tablet) and the phone's section chips, as this profile sees them. */
internal fun sectionTabs(): List<Tab> = visibleTabs(listOf(Tab.HOME, Tab.LIVE, Tab.SPORTS, Tab.MUSIC, Tab.PODCASTS, Tab.YOUTUBE))

/** Tabs this profile sees: no Live TV for kids unless allowed, no Extensions for kids; the Settings switches. */
internal fun visibleTabs(tabs: List<Tab>): List<Tab> = tabs.filter { t ->
    when (t) {
        Tab.LIVE -> io.github.sherazi5110.cloudstream.LiveTv.availableToProfile && io.github.sherazi5110.cloudstream.Settings.showLiveTv
        Tab.MUSIC -> io.github.sherazi5110.cloudstream.Settings.showMusic
        Tab.PODCASTS -> io.github.sherazi5110.cloudstream.Settings.showPodcasts
        Tab.SPORTS -> io.github.sherazi5110.cloudstream.Settings.showSports
        Tab.EXTENSIONS, Tab.MORE -> !ProfileUi.current.kids
        Tab.YOUTUBE -> !ProfileUi.current.kids && io.github.sherazi5110.cloudstream.Settings.showYouTube
        else -> true
    }
}

// ---------------------------------------------------------------- TV and tablet

/**
 * The TV and tablet top bar (instead of the side rail): one pill with the logo and the tabs (Home · Live TV · Sports ·
 * My list · Music · YouTube), then the date, Search, Extensions, Settings and the profile picture. ↑ from a page
 * reaches it; it floats over Home's artwork and hides while Home's rows scroll under it.
 */
@Composable
fun TopNav(modifier: Modifier = Modifier) {
    val visible = !(Nav.tab == Tab.HOME && TopNavState.hiddenOnHome)
    AnimatedVisibility(visible, modifier, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it }) {
        NavArea("top bar", listOf(androidx.compose.ui.focus.FocusDirection.Up)) { nav ->
            androidx.compose.foundation.layout.BoxWithConstraints(nav.fillMaxWidth().onPreviewKeyEvent { e ->
                e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.key == androidx.compose.ui.input.key.Key.DirectionDown && FocusKeeper.enterPage()
            }) {
            val roomy = maxWidth > 1150.dp
            val dated = maxWidth > 1500.dp
            Row(Modifier.fillMaxWidth().topSafe().padding(horizontal = 28.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                // The buttons on the right (Search, Extensions, Settings, profile) always keep their room: on a
                // narrower TV the tabs scroll sideways instead of pushing Settings off the edge.
                Box(Modifier.weight(1f)) {
                Row(
                    Modifier.barGlass(RoundedCornerShape(50)).horizontalScroll(rememberScrollState()).padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Just the app's logo: as a button it only went Home (the tab next to it does), so on Home it seemed to
                    // do nothing and the remote stopped on it on the way to the tabs.
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Logo(44.dp, round = true) }
                    if (roomy) Wordmark(Modifier.padding(start = 12.dp, end = 14.dp)) else Spacer(Modifier.width(8.dp))
                    Row(Modifier.background(Color.Black.copy(alpha = 0.25f), RoundedCornerShape(50)).padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        visibleTabs(listOf(Tab.HOME, Tab.LIVE, Tab.SPORTS, Tab.LIBRARY, Tab.MUSIC, Tab.PODCASTS, Tab.YOUTUBE)).forEach { TopTab(it) }
                    }
                }
                }
                Spacer(Modifier.width(12.dp))
                // The date only where there is room for it beside every tab (a 1280-wide TV has room for the time).
                if (roomy) Clock(Modifier.padding(end = 14.dp), withDate = dated)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(Icons.Filled.Search, "Search", selected = Nav.tab == Tab.SEARCH && Nav.stack.isEmpty()) { Nav.select(Tab.SEARCH) }
                    if (Tab.EXTENSIONS in visibleTabs(listOf(Tab.EXTENSIONS)))
                        RoundButton(Icons.Filled.Extension, "Extensions", selected = Nav.tab == Tab.EXTENSIONS && Nav.stack.isEmpty()) { Nav.select(Tab.EXTENSIONS) }
                    if (Tab.MORE in visibleTabs(listOf(Tab.MORE)))
                        RoundButton(Icons.Filled.Settings, "Settings", selected = Nav.tab == Tab.MORE && Nav.stack.isEmpty()) { Nav.select(Tab.MORE) }
                    ProfileButton(46.dp)
                }
            }
            }
        }
    }
}

/** "Stream Goat" with the goat word in the accent. */
@Composable
private fun Wordmark(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text("Stream", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.text, fontFamily = Inter)
        Text("Goat", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.accentText, fontFamily = Inter, modifier = Modifier.padding(start = 4.dp))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TopTab(tab: Tab) {
    val selected = Nav.tab == tab && Nav.stack.isEmpty()
    val shape = RoundedCornerShape(50)
    // A phone held sideways: the tabs scroll, and the open one is brought into view (the last ones were out of sight).
    val shown = androidx.compose.runtime.remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    if (!isTv) androidx.compose.runtime.LaunchedEffect(selected) { if (selected) { androidx.compose.runtime.withFrameNanos { }; shown.bringIntoView() } }
    Text(tab.label, style = MaterialTheme.typography.labelLarge, color = if (selected) Palette.onAccent else Palette.text.copy(alpha = 0.82f),
        maxLines = 1, modifier = Modifier.bringIntoViewRequester(shown).card(shape, focusScale = 1.06f) { Nav.select(tab) }
            .then(if (selected) Modifier.background(Palette.accentBrush, shape) else Modifier)
            .padding(horizontal = 18.dp, vertical = 10.dp))
}

/** "Thursday, December 3 · 12:28" (TV: the clock is the only one on screen). */
@Composable
private fun Clock(modifier: Modifier = Modifier, withDate: Boolean = true) {
    val text by produceState("", withDate) {
        val day = java.text.SimpleDateFormat("EEEE, MMMM d", java.util.Locale.getDefault())
        val time = android.text.format.DateFormat.getTimeFormat(io.github.sherazi5110.cloudstream.App.context)
        while (true) {
            val now = java.util.Date()
            value = if (withDate) day.format(now) + "  ·  " + time.format(now) else time.format(now)
            kotlinx.coroutines.delay(20_000)
        }
    }
    Text(text, style = MaterialTheme.typography.titleMedium, color = Palette.text.copy(alpha = 0.86f), maxLines = 1, modifier = modifier)
}

// ---------------------------------------------------------------- phone

/**
 * The phone's section chips: Home · Live TV · Sports · Music · YouTube, the open one in the accent. At the top of
 * those five pages, so you can move between them anywhere.
 */
@Composable
fun SectionChips(modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    // The open one sits in the middle where it can (the last ones were cut off at the screen's edge).
    val spots = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateMapOf<Tab, androidx.compose.ui.unit.IntRect>() }
    val spot = spots[Nav.tab]
    androidx.compose.runtime.LaunchedEffect(spot, scroll.viewportSize, scroll.maxValue) {
        if (spot == null || scroll.viewportSize == 0) return@LaunchedEffect
        val to = (spot.center.x - scroll.viewportSize / 2).coerceIn(0, scroll.maxValue)
        if (scroll.value == 0) scroll.scrollTo(to) else scroll.animateScrollTo(to)
    }
    val side = with(androidx.compose.ui.platform.LocalDensity.current) { 16.dp.roundToPx() }
    Row(modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        sectionTabs().forEach { t ->
            Chip(t.label, Nav.tab == t, Modifier.onPlaced {
                val x = side + it.positionInParent().x.toInt()
                spots[t] = androidx.compose.ui.unit.IntRect(x, 0, x + it.size.width, it.size.height)
            }) { Nav.select(t) }
        }
    }
}

/** The phone's greeting: the profile picture (switches profile) and "Hello, name", with Downloads on the right. */
@Composable
fun PhoneHeader(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().topSafe().padding(start = 12.dp, end = 16.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        ProfileButton(46.dp)
        Column(Modifier.padding(start = 6.dp).weight(1f)) {
            Text("Profile ▾", style = MaterialTheme.typography.bodySmall, maxLines = 1)
            Text("Hello, ${ProfileUi.current.name}", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(50)).border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(4.dp)) {
            RoundButton(Icons.Filled.Download, "Downloads", size = 42.dp) { openLibraryDownloads = true; Nav.select(Tab.LIBRARY) }
        }
    }
}

/**
 * The phone's floating bar: Home · Search · My list · Extensions · Settings. The open one grows into a white pill
 * with its name.
 */
@Composable
fun FloatingBar(shown: Tab = Nav.tab) {
    val items = visibleTabs(listOf(Tab.HOME, Tab.SEARCH, Tab.LIBRARY, Tab.EXTENSIONS, Tab.MORE))
    // Live TV, Sports, Music and YouTube are sections of Home here: their chips show Home's bar item as open.
    val open = if (shown in sectionTabs()) Tab.HOME else shown
    // Large text grows the name only as far as the bar has room for.
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
        androidx.compose.ui.unit.Density(density.density, density.fontScale.coerceAtMost(1.1f))) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 10.dp), contentAlignment = Alignment.Center) {
            // The other buttons keep their full size whatever is open: a long name ("Extensions") squeezed Settings away.
            val narrow = maxWidth < 384.dp
            val side = if (maxWidth < 330.dp) 40.dp else if (narrow) 44.dp else 48.dp
            NavArea("bottom bar", listOf(androidx.compose.ui.focus.FocusDirection.Down)) { nav ->
                Row(nav.barGlass(RoundedCornerShape(50), elevation = 16).padding(if (narrow) 5.dp else 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (narrow) 4.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    items.forEach { t ->
                        val on = open == t && Nav.stack.isEmpty()
                        BarItem(t, on, side, if (on) Modifier.weight(1f, fill = false) else Modifier)
                    }
                }
            }
        }
    }
}

@Composable
private fun BarItem(tab: Tab, selected: Boolean, side: androidx.compose.ui.unit.Dp, modifier: Modifier) {
    val shape = RoundedCornerShape(50)
    val gap = if (side < 48.dp) 13.dp else 18.dp
    Row(modifier.card(shape, focusScale = 1.08f) { Nav.select(tab) }.animateContentSize()
        .background(if (selected) Color.White else Color.White.copy(alpha = 0.07f), shape)
        .height(side).then(if (selected) Modifier.padding(horizontal = gap) else Modifier.width(side)),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        // On the smallest phones the open one is its name alone, so the name fits.
        val iconToo = !selected || side > 40.dp
        if (iconToo) Icon(barIcon(tab), tab.label, tint = if (selected) Color(0xFF14181A) else Palette.text, modifier = Modifier.size(22.dp))
        if (selected) Text(tab.label, style = MaterialTheme.typography.labelLarge, color = Color(0xFF14181A), maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = if (!iconToo) 0.dp else if (side < 48.dp) 6.dp else 8.dp))
    }
}

private fun barIcon(tab: Tab): ImageVector = when (tab) {
    Tab.HOME -> Icons.Filled.Home
    Tab.SEARCH -> Icons.Filled.Search
    Tab.LIBRARY -> Icons.Filled.VideoLibrary
    Tab.EXTENSIONS -> Icons.Filled.Extension
    else -> Icons.Filled.Settings
}

