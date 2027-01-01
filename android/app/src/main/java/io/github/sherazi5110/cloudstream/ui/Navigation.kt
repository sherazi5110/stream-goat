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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
 * My list · Music · YouTube), then the date, Extensions and the profile picture, whose menu has Settings. ↑ from a page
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
                // The buttons on the right (Extensions, profile) always keep their room: on a
                // narrower TV the tabs scroll sideways instead of pushing them off the edge.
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
                    // Search is on Home ("Search here"), Settings in the picture's menu.
                    if (Tab.EXTENSIONS in visibleTabs(listOf(Tab.EXTENSIONS)))
                        RoundButton(Icons.Filled.Extension, "Extensions", selected = Nav.tab == Tab.EXTENSIONS && Nav.stack.isEmpty()) { Nav.select(Tab.EXTENSIONS) }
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
    Text(tab.label, style = MaterialTheme.typography.labelLarge, color = if (selected) Palette.onChosen else Palette.text.copy(alpha = 0.82f),
        maxLines = 1, modifier = Modifier.bringIntoViewRequester(shown).card(shape, focusScale = 1.06f) { Nav.select(tab) }
            .then(if (selected) Modifier.background(Palette.chosen, shape) else Modifier)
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

/** The phone's greeting: the profile picture (profiles, Settings, Extensions) and "Hello, name", with Downloads and Search. */
@Composable
fun PhoneHeader(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().topSafe().padding(start = phoneEdge - 4.dp, end = phoneEdge, top = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f)) { ProfileButton(48.dp, greeting = true) }
        HeadButton(PhoneIcons.Download, "Downloads") { openLibraryDownloads = true; Nav.select(Tab.LIBRARY) }
        HeadButton(PhoneIcons.Search, "Search") { Nav.select(Tab.SEARCH) }
    }
}

/** The phone's bottom bar: each button opens one page, or one of two that share it (the one used last). */
internal enum class BarSpot(val label: String, val icon: ImageVector, vararg val tabs: Tab) {
    HOME("Home", PhoneIcons.Home, Tab.HOME),
    LIVE("Live", PhoneIcons.Tv, Tab.LIVE, Tab.SPORTS),
    LISTEN("Listen", PhoneIcons.Listen, Tab.PODCASTS, Tab.MUSIC),
    YOUTUBE("YouTube", PhoneIcons.Video, Tab.YOUTUBE),
    LIBRARY("Library", PhoneIcons.Books, Tab.LIBRARY);

    /** Its pages this profile sees (Settings can hide Live TV, Sports, Music…): none, and the button isn't there. */
    val shown: List<Tab> get() = visibleTabs(tabs.toList())
    /** Its name: the page's own when only one of its two is there (Sports without Live TV, Music without Podcasts). */
    val title: String get() = if (tabs.size > 1) shown.singleOrNull()?.label ?: label else label
    val opens: Tab? get() = shown.let { t -> t.firstOrNull { it == Nav.tab } ?: t.firstOrNull { it.name == Nav.lastOf(this) } ?: t.firstOrNull() }
}

/** The two pages of Live (TV · Sports) or Listen (Podcasts · Music), when the profile sees both. */
@Composable
internal fun PairSegments(spot: BarSpot) {
    val tabs = spot.shown
    if (tabs.size < 2) return
    Segments(tabs.map { if (it == Tab.LIVE) "TV" else it.label }, tabs.indexOf(Nav.tab)) { Nav.select(tabs[it]) }
}

/**
 * The phone's floating bar: Home · Live · Listen · YouTube · Library. The open one grows into a white pill with its
 * name. Settings and Extensions are in the profile picture's menu.
 */
@Composable
fun FloatingBar(shown: Tab = Nav.tab) {
    val items = BarSpot.entries.filter { it.shown.isNotEmpty() }
    // Search is a page of Home here; Settings and Extensions belong to none of the buttons.
    val open = if (shown == Tab.SEARCH) BarSpot.HOME else BarSpot.entries.firstOrNull { shown in it.tabs }
    // Large text grows the name only as far as the bar has room for.
    CappedText {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 12.dp), contentAlignment = Alignment.Center) {
            // The other buttons keep their full size whatever is open.
            val narrow = maxWidth < 384.dp
            val side = if (maxWidth < 330.dp) 40.dp else if (narrow) 44.dp else 50.dp
            NavArea("bottom bar", listOf(androidx.compose.ui.focus.FocusDirection.Down)) { nav ->
                Row(nav.barGlass(RoundedCornerShape(50), elevation = 16).padding(if (narrow) 5.dp else 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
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
private fun BarItem(spot: BarSpot, selected: Boolean, side: androidx.compose.ui.unit.Dp, modifier: Modifier) {
    val shape = RoundedCornerShape(50)
    val gap = if (side < 50.dp) 13.dp else 18.dp
    Row(modifier.card(shape, focusScale = 1.08f) { spot.opens?.let { Nav.select(it) } }.animateContentSize()
        .background(if (selected) Palette.chosen else Palette.surfaceHigh, shape)
        .height(if (side < 50.dp) 46.dp else 52.dp).then(if (selected) Modifier.padding(horizontal = gap) else Modifier.width(side)),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        // On the smallest phones the open one is its name alone, so the name fits.
        val iconToo = !selected || side > 40.dp
        if (iconToo) Icon(spot.icon, spot.title, tint = if (selected) Palette.onChosen else Palette.text, modifier = Modifier.size(22.dp))
        if (selected) Text(spot.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Palette.onChosen, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = if (!iconToo) 0.dp else if (side < 50.dp) 6.dp else 8.dp))
    }
}
