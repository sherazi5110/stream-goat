package io.github.sherazi5110.cloudstream.ui

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.SportsSoccer
import dev.chrisbanes.haze.hazeSource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * Wide layout (the Linux app's: icon rail on the left, top bar) on Android TV and whenever the screen is
 * wider than tall (tablets and phones in landscape); the phone layout (bottom bar) in portrait.
 */
val LocalWide = compositionLocalOf { false }

/** Also callable outside composition-aware code paths that already read it once. */
val isWide: Boolean @Composable get() = LocalWide.current

private fun Tab.icon(): ImageVector = when (this) {
    Tab.HOME -> Icons.Filled.Home
    Tab.LIVE -> Icons.Filled.LiveTv
    Tab.SEARCH -> Icons.Filled.Search
    Tab.LIBRARY -> Icons.Filled.VideoLibrary
    Tab.YOUTUBE -> Icons.Filled.SmartDisplay
    Tab.SPORTS -> Icons.Filled.SportsSoccer
    Tab.MUSIC -> Icons.Filled.MusicNote
    Tab.PODCASTS -> Icons.Filled.Podcasts
    Tab.EXTENSIONS -> Icons.Filled.Extension
    Tab.MORE -> Icons.Filled.MoreHoriz
}

/**
 * TVs give apps a small canvas (960 units wide), so everything was drawn ~40% bigger than on a tablet: two episodes
 * per row, cut-off posters and rows. On a TV the app is laid out as on a 1280-unit-wide tablet instead (the same
 * layout, scaled to the screen), which shows as much as the tablet does.
 */
@Composable
fun TvScale(content: @Composable () -> Unit) {
    if (!isTv) return content()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val widthPx = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width.takeIf { it > 0 }
        ?: androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics.widthPixels
    val target = 1280f
    val scaled = (widthPx / target).takeIf { widthPx / density.density < target } ?: return content()
    CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(scaled, density.fontScale)) {
        content()
    }
}

@Composable
fun AppRoot() {
    val top = Nav.top
    // What each screen remembers (the Library tab you were on, the Settings section, scroll positions): kept here,
    // above the player, so playing a video and coming back doesn't reset it (it used to: Downloads → My list).
    val saved = rememberSaveableStateHolder()
    BackHandler(enabled = Nav.stack.isNotEmpty() || Nav.tab != Tab.HOME) { Nav.back() }
    // The screen stays on while a player is open (the video player, the web player) or a YouTube video plays (watch
    // page, full screen or the mini player; audio mode and a paused video let it sleep). One invisible view decides.
    val awake = KeepAwake.holders.isNotEmpty() || (YtSession.playing && !YtSession.audioOnly)
    androidx.compose.ui.viewinterop.AndroidView({ c -> android.view.View(c) }, Modifier.size(0.dp), update = { it.keepScreenOn = awake })
    // Leaving a tab pauses what it plays: YouTube always, Music unless "Play in the background" is on.
    androidx.compose.runtime.LaunchedEffect(Nav.tab) {
        if (Nav.tab != Tab.YOUTUBE) YtSession.pause()
        if (Nav.tab != Tab.PODCASTS && !io.github.sherazi5110.cloudstream.Settings.musicBackground) io.github.sherazi5110.cloudstream.PodcastPlayer.pause()
        if (Nav.tab != Tab.MUSIC && io.github.sherazi5110.cloudstream.Music.playing && !io.github.sherazi5110.cloudstream.Settings.musicBackground)
            io.github.sherazi5110.cloudstream.Music.pauseForLeaving()
    }
    FocusKeeperRoot { keeper ->
    // The page and the glass background are what glass bars, sheets and menus blur (the bars are drawn beside
    // them, not inside, as the blur needs).
    val haze = androidx.compose.runtime.remember { dev.chrisbanes.haze.HazeState() }
    // The remote's media keys work for Music, Podcasts and the YouTube pill (the video players have their own).
    BoxWithConstraints(keeper.fillMaxSize().background(Palette.background).onPreviewKeyEvent { mediaKey(it) }) {
        if (ThemeState.mode == ThemeMode.GLASS) GlassBackdrop(Modifier.fillMaxSize().hazeSource(haze, zIndex = 0f))
        val wide = isTv || maxWidth > maxHeight
        // TV: every page scrolls only when what's selected would leave the screen. Android TV's own rule re-aims the
        // page at a fixed point on every press, so moving along a row (Live TV, Sports, My list, Discover, View all…)
        // nudged the page up and down. Home, rows and title pages keep their own rules.
        @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
        val calm = if (isTv) arrayOf(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides MinimalScroll) else emptyArray()
        CompositionLocalProvider(LocalWide provides wide, Glass.LocalHaze provides (if (top is Screen.Player || top is Screen.WebPlayer) null else haze), *calm) {
            RemoteHelpDialog()
            if (top is Screen.Player) {
                PlayerScreen(top)
                return@CompositionLocalProvider
            }
            if (top is Screen.WebPlayer) {
                WebPlayerScreen(top)
                return@CompositionLocalProvider
            }
            // Pages stay clear of a camera or buttons at the side, and end above the keyboard (the field typed in stays
            // in view). The background behind them still fills the screen.
            // The music player and YouTube's full screen fill the screen themselves.
            val musicPlayer = top == null && (Nav.tab == Tab.MUSIC && MusicUi.playerOpen && io.github.sherazi5110.cloudstream.Music.current != null ||
                Nav.tab == Tab.PODCASTS && podcastPlayerOpen)
            val area = if (isTv || fillsScreen) Modifier.fillMaxSize() else Modifier.fillMaxSize().then(if (musicPlayer) Modifier else Modifier.sideSafe()).imePadding()
            if (wide) Box(if (fillsScreen) area else area.buttonsSafe()) {
                // The top bar floats over the page; pages other than Home start below it (Home's artwork runs under it).
                // The music player covers the whole screen, the top bar too.
                val underBar = top == null && Nav.tab == Tab.HOME || musicPlayer
                Box(Modifier.fillMaxSize().hazeSource(haze, zIndex = 1f).then(if (top == null && !underBar) Modifier.topSafe().padding(top = TopNavHeight) else Modifier)) {
                    Content(top, saved)
                }
                if (top == null && !musicPlayer) {
                    TopNav(Modifier.align(Alignment.TopCenter))
                }
            } else Column(area) {
                // Phone: Live TV, Sports, Music and YouTube open with the section chips (Home draws its own, in its list).
                val chips = top == null && Nav.tab in sectionTabs() && Nav.tab != Tab.HOME && !musicPlayer
                // The bottom bar has its own room for the system's buttons; pages without it need some.
                val bar = top == null && !musicPlayer
                val typing = keyboardOpen()
                Column(Modifier.weight(1f).then(if (bar || fillsScreen) Modifier else Modifier.buttonsSafe())) {
                    if (chips) SectionChips(Modifier.topSafe())
                    Box(Modifier.weight(1f).then(if (chips) Modifier.topTaken() else Modifier).hazeSource(haze, zIndex = 1f)) { Content(top, saved) }
                }
                YtMiniPlayer(Modifier.padding(top = 6.dp))
                // The music player covers the whole screen (the bottom bar too).
                // Neither shows over the keyboard: on a small phone they'd take what's left of the page.
                if (bar && !typing) { MiniPlayer(Modifier.padding(top = 6.dp)); FloatingBar() }
            }
            ProfileOverlays()
            UpdateDialog()
            // Once a week, not over a video (players return above) nor over an update or crash report.
            if (UpdateState.available == null && io.github.sherazi5110.cloudstream.CrashReport.pending == null) { TelegramPromptDialog(); DonatePromptDialog() }
            DownloadChooserDialog()
            ConfirmDialog()
            CrashDialog()
            CloudDialogs()
        }
    }
    }
}

@Composable
private fun Content(top: Screen?, holder: androidx.compose.runtime.saveable.SaveableStateHolder) {
    // Each tab and screen keeps its state (scroll position, chosen tab or section) when you come back to it.
    when (top) {
        null -> holder.SaveableStateProvider(Nav.tab.name) {
            when (Nav.tab) {
                Tab.HOME -> HomeScreen()
                Tab.LIVE -> LiveTvScreen()
                Tab.SEARCH -> SearchScreen()
                Tab.LIBRARY -> LibraryScreen()
                Tab.MUSIC -> MusicScreen()
                Tab.PODCASTS -> PodcastsScreen()
                Tab.YOUTUBE -> YouTubeScreen()
                Tab.SPORTS -> SportsScreen()
                Tab.EXTENSIONS -> ExtensionsScreen()
                Tab.MORE -> SettingsScreen()
            }
        }
        is Screen.Details -> holder.SaveableStateProvider("details|${top.apiName}|${top.url}") { DetailsScreen(top) }
        is Screen.Catalog -> holder.SaveableStateProvider("catalog|${top.apiName}|${top.sectionName}") { CatalogScreen(top) }
        is Screen.Repository -> holder.SaveableStateProvider("repo|${top.url}") { RepositoryScreen(top) }
        is Screen.ProviderTests -> ProviderTestsScreen()
        is Screen.AddFromPhone -> AddFromPhoneScreen()
        is Screen.CloudLibrary -> CloudLibraryScreen()
        is Screen.SettingsPage -> holder.SaveableStateProvider("settings|${top.section}") { SettingsPageScreen(top) }
        Screen.Discover -> holder.SaveableStateProvider("discover") { DiscoverScreen() }
        is Screen.YtWatch -> YtWatchScreen(top)
        is Screen.Player, is Screen.WebPlayer -> Unit
    }
}

/**
 * The wide layout's top bar: page controls on the left (Home's extension picker), Search on the right.
 * Drawn over the page, so Home's banner reaches the top edge.
 */
@Composable
fun TopBar(modifier: Modifier = Modifier, start: @Composable () -> Unit = {}) {
    // Reached with ↑ (or from the side bar), not with → at the end of a row (it used to jump to Search or the profile).
    NavArea("top bar", listOf(androidx.compose.ui.focus.FocusDirection.Up)) { nav ->
    Row(
        nav.then(modifier).fillMaxWidth().topSafe().padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        start()
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.card(RoundedCornerShape(50)) { Nav.searchHome() }
                .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(50))
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Search, null, tint = Color.White, modifier = Modifier.size(18.dp))
            Text("Search", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 8.dp))
        }
        Spacer(Modifier.width(10.dp))
        ProfileButton(30.dp, showName = true)
    }
    }
}

/** Space a page leaves at its end for a tab bar floating over it (liquid glass on phones). */
val LocalBottomInset = androidx.compose.runtime.staticCompositionLocalOf { 0.dp }

/**
 * What keeps the screen on: each open player adds itself and removes itself when it closes. Before, players switched
 * one shared setting on and off, so the next episode's player could be switched off by the last one closing after it.
 */
object KeepAwake {
    val holders = androidx.compose.runtime.mutableStateListOf<Any>()

    /** Keeps the screen on while the calling screen is shown. */
    @Composable
    fun While() {
        androidx.compose.runtime.DisposableEffect(Unit) {
            val me = Any()
            holders += me
            onDispose { holders -= me }
        }
    }
}

