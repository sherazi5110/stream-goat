// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Edit
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.drawText
import io.github.sherazi5110.cloudstream.Lyrics
import io.github.sherazi5110.cloudstream.LyricsMotion
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sherazi5110.cloudstream.HistoryStore
import io.github.sherazi5110.cloudstream.Music
import io.github.sherazi5110.cloudstream.MusicLibrary
import io.github.sherazi5110.cloudstream.WebHistory
import kotlinx.coroutines.launch

/**
 * The Music tab, laid out like YouTube Music: Home (moods, Quick picks, shelves), Explore (trending, moods &
 * genres), Library (Downloads, Liked, playlists, recent) and Search; a full-screen player with Up next; the song menu
 * with Play next / Save to playlist / Share and the rest. Kept while the app runs, so coming back shows the same page.
 */
object MusicUi {
    /** The charts last shown, with the country and languages they were for. */
    var charts by mutableStateOf<Pair<String, List<io.github.sherazi5110.cloudstream.MusicCharts.Chart>>>("" to emptyList())
    var page by mutableStateOf("home")            // home, explore, library
    /** Quick picks as they were when the Music tab opened: kept while songs play (they used to change with each one). */
    var quickPicks by mutableStateOf<List<Music.Track>>(emptyList())
    var searching by mutableStateOf(false)
    var query by mutableStateOf("")
    var results by mutableStateOf<List<Music.Track>>(emptyList())
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    /** A mood or genre opened from Home/Explore: its name and songs. */
    var mood by mutableStateOf<Pair<String, List<Music.Track>>?>(null)
    /** A list opened in Library: "fav", "dl", "recent" or a playlist's name. */
    var openList by mutableStateOf<String?>(null)
    var playerOpen by mutableStateOf(false)
    var menuFor by mutableStateOf<Music.Track?>(null)
    /** Which playlist the menu was opened from (for "Remove from …"). */
    var menuPlaylist: String? = null
    var saveFor by mutableStateOf<Music.Track?>(null)
    /** The song whose lyrics are being added or changed. */
    var lyricsFor by mutableStateOf<Music.Track?>(null)
    /** Goes up when a song's lyrics were added, changed or removed: the lyrics shown are read again. */
    var lyricsVersion by androidx.compose.runtime.mutableIntStateOf(0)
    /** Your playlists on YouTube (signed in), and the songs of the ones opened. */
    var ytLists by mutableStateOf<List<io.github.sherazi5110.cloudstream.yt.Yt.Item>>(emptyList())
    val ytTracks = androidx.compose.runtime.mutableStateMapOf<String, List<Music.Track>>()
    /** YouTube Music playlists in Library (signed in on the web), and names of opened YouTube Music lists. */
    var ytmLists by mutableStateOf<List<io.github.sherazi5110.cloudstream.yt.YtMusic.Card>>(emptyList())
    val ytmNames = androidx.compose.runtime.mutableStateMapOf<String, String>()
    fun openYtm(c: io.github.sherazi5110.cloudstream.yt.YtMusic.Card) {
        val id = c.browseId ?: return
        ytmNames["ytm:$id"] = c.title
        openList = "ytm:$id"
    }
    /** The account version Music's shelves were loaded for. */
    var loadedFor = -1
    /** The player panel shows Up next or the lyrics. */
    /** The full player's tab under the controls: "lyrics", "next" or "info". */
    var playerTab by mutableStateOf("lyrics")
    /** The full player shows only the lyrics, big (TVs and tablets: like a karaoke screen). */
    var lyricsFull by mutableStateOf(false)
    var newPlaylist by mutableStateOf(false)

    val moods = listOf("Energize", "Relax", "Feel good", "Party", "Commute", "Workout", "Romance", "Sad", "Focus", "Sleep")
    val genres = listOf("Bollywood & Indian", "Punjabi", "Pop", "Hip-hop", "Romance", "Indie & alternative", "Chill", "Classical",
        "Sufi & Qawwali", "Rock", "Lo-fi", "Ghazal", "Arabic", "K-Pop", "Soundtracks", "Workout")
    private val genreColors = listOf(0xFF7C4DFF, 0xFFFF4081, 0xFFE53935, 0xFFFF6D00, 0xFF00BFA5, 0xFF9E9E9E, 0xFF40C4FF, 0xFFBDBDBD,
        0xFF66BB6A, 0xFFD50000, 0xFF8D6E63, 0xFFFFD600, 0xFFFF7043, 0xFFEC407A, 0xFF26C6DA, 0xFFFFAB00)
    fun genreColor(i: Int) = Color(genreColors[i % genreColors.size])

    fun tracks(items: List<HistoryStore.Entry>) = items.map { Music.Track(it.id, it.title, it.subtitle, it.image, 0) }

    fun listTracks(id: String): List<Music.Track> = when (id) {
        "fav" -> tracks(MusicLibrary.favourites.items)
        "dl" -> tracks(MusicLibrary.downloads.items)
        "recent" -> tracks(WebHistory.songs.items.take(100))
        else -> if (id.startsWith("yt:") || id.startsWith("ytm:")) ytTracks[id].orEmpty() else MusicLibrary.playlists[id].orEmpty()
    }
    fun listName(id: String) = when {
        id == "fav" -> "Liked songs"; id == "dl" -> "Downloaded"; id == "recent" -> "Recently played"
        id.startsWith("yt:") -> ytLists.firstOrNull { "yt:" + it.playlistId == id }?.title ?: "YouTube playlist"
        id.startsWith("ytm:") -> ytmNames[id] ?: "YouTube Music"
        else -> id
    }

    fun ytTrack(i: io.github.sherazi5110.cloudstream.yt.Yt.Item) = Music.Track("https://www.youtube.com/watch?v=${i.videoId}", i.title,
        i.subtitle.substringBefore('•').trim().removeSuffix(" - Topic"), i.thumbnail, i.durationMs / 1000)
}

private val PageSide @Composable get() = if (isWide) 40.dp else phoneEdge
/** What lists leave free at their end (phones: the bar and the player are in LocalBottomInset). */
private val PageEnd @Composable get() = if (isWide) 110.dp else 20.dp

@Composable
fun MusicScreen() {
    val scope = rememberCoroutineScope()
    // The first time: your country and song languages, for the charts.
    var setup by remember { mutableStateOf(!io.github.sherazi5110.cloudstream.Settings.musicSetupDone && !ytOfflineForTests) }
    if (setup) SimpleDialog("Set up Music", { setup = false; io.github.sherazi5110.cloudstream.Settings.musicSetupDone = true }, confirm = "Done",
        onConfirm = { setup = false; io.github.sherazi5110.cloudstream.Settings.musicSetupDone = true }) { MusicChoices() }
    // Home's shelves load once when the tab opens (suggestions follow the last song played).
    // Also again after signing in or out: your own shelves and suggestions.
    val account = io.github.sherazi5110.cloudstream.yt.Yt.accountVersion
    LaunchedEffect(account) {
        if (MusicUi.loadedFor != account) { if (MusicUi.loadedFor >= 0) { Music.forgetAccountPicks(); MusicUi.quickPicks = emptyList(); MusicUi.ytLists = emptyList(); MusicUi.ytTracks.clear() }; MusicUi.loadedFor = account }
        // Nothing playing: the last song is ready to continue where it stopped.
        Music.restoreLast()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { io.github.sherazi5110.cloudstream.yt.Yt.refreshWebAccount() }
        if (Music.ytmQuick.isEmpty()) Music.loadYtMusic()
        runCatching { if (Music.popular.isEmpty()) Music.loadPopular() }
        (Music.current ?: WebHistory.songs.items.firstOrNull()?.let { Music.Track(it.id, it.title, it.subtitle, it.image, 0) })
            ?.let { runCatching { Music.loadSuggestions(it) } }
    }
    fun search(q: String) {
        if (q.isBlank()) return
        MusicUi.busy = true; MusicUi.error = null
        scope.launch {
            runCatching { Music.search(q) }
                .onSuccess { MusicUi.results = it; if (it.isEmpty()) MusicUi.error = "Nothing found for \"$q\"" }
                .onFailure { MusicUi.error = "Search failed: ${it.message}" }
            MusicUi.busy = false
        }
    }
    fun openMood(name: String) {
        MusicUi.mood = name to emptyList(); MusicUi.busy = true
        scope.launch {
            runCatching { Music.search("$name songs") }.onSuccess { MusicUi.mood = name to it }.onFailure { MusicUi.error = it.message }
            MusicUi.busy = false
        }
    }

    // Nothing loaded: the full-screen player closes (it stayed marked open, so the first Back did nothing).
    LaunchedEffect(Music.current == null) { if (Music.current == null) MusicUi.playerOpen = false }
    BackHandler(MusicUi.playerOpen || MusicUi.searching || MusicUi.mood != null || MusicUi.openList != null) {
        when {
            MusicUi.playerOpen && MusicUi.lyricsFull -> MusicUi.lyricsFull = false
            MusicUi.playerOpen -> MusicUi.playerOpen = false
            MusicUi.mood != null -> MusicUi.mood = null
            MusicUi.openList != null -> MusicUi.openList = null
            else -> { MusicUi.searching = false; MusicUi.results = emptyList(); MusicUi.query = "" }
        }
    }

    Box(Modifier.fillMaxSize().then(if (Palette.isGlass || Palette.phone) Modifier
        else if (Palette.isAmoled) Modifier.background(Color.Black)
        else Modifier.background(Brush.verticalGradient(listOf(Palette.accent.copy(alpha = 0.18f), Palette.background, Palette.background))))) {
      Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight().topSafe()) {
            val mood = MusicUi.mood
            val open = MusicUi.openList
            // A YouTube playlist: its songs load when it's opened.
            LaunchedEffect(open) {
                if (open != null && open.startsWith("ytm:") && MusicUi.ytTracks[open] == null)
                    MusicUi.ytTracks[open] = runCatching { io.github.sherazi5110.cloudstream.yt.YtMusic.songs(open.removePrefix("ytm:")) }.getOrDefault(emptyList())
                if (open != null && open.startsWith("yt:") && MusicUi.ytTracks[open] == null) {
                    val item = MusicUi.ytLists.firstOrNull { "yt:" + it.playlistId == open } ?: return@LaunchedEffect
                    MusicUi.ytTracks[open] = runCatching { io.github.sherazi5110.cloudstream.yt.Yt.open(item).items.filter { it.isVideo }.map(MusicUi::ytTrack) }
                        .getOrDefault(emptyList())
                }
            }
            // Home · Explore · Library and Search (it went missing in 12.0.0's first builds).
            val front = !MusicUi.searching && mood == null && open == null
            if (front && !isWide) { PhoneFront(::openMood); return@Column }
            if (front) TopBar()
            when {
                MusicUi.searching -> SearchPage(::search)
                mood != null -> TrackListPage(mood.first, mood.second, onBack = { MusicUi.mood = null })
                open != null -> TrackListPage(MusicUi.listName(open), MusicUi.listTracks(open), onBack = { MusicUi.openList = null },
                    playlist = open.takeIf { it !in setOf("fav", "dl", "recent") && !it.startsWith("yt:") && !it.startsWith("ytm:") },
                    action = if (open.startsWith("yt:") || open.startsWith("ytm:")) null else when (open) {
                        "recent" -> "Clear" to { Confirm.ask("Clear recently played?", null, "Clear") { WebHistory.songs.clear() } }
                        "fav", "dl" -> null
                        else -> "Delete" to { Confirm.ask("Delete ${MusicUi.listName(open)}?", "The playlist is removed. The songs themselves aren't affected.") { MusicLibrary.deletePlaylist(open); MusicUi.openList = null } }
                    })
                else -> {
                    when (MusicUi.page) {
                        "explore" -> ExplorePage(::openMood)
                        "library" -> LibraryPage()
                        else -> HomePage(::openMood)
                    }
                }
            }
        }
      }
        // Over the page as a focus overlay: the remote can't wander onto the page's cards under it, and closing it
        // puts the selection back on the button that opened it.
        if (MusicUi.playerOpen && Music.current != null) FocusOverlay("music player") { trap -> FullPlayer(trap) }
        MusicUi.menuFor?.let { SongMenu(it) }
    }
    MusicUi.saveFor?.let { SaveToPlaylist(it) }
    MusicUi.lyricsFor?.let { LyricsDialog(it) }
    if (MusicUi.newPlaylist) NewPlaylistDialog()
}

// ---------- top bar and pages ----------

/** The upright phone's Music: its title, Podcasts · Music, and Home, Explore and Library as chips. */
@Composable
private fun PhoneFront(openMood: (String) -> Unit) {
    var more by remember { mutableStateOf(false) }
    var signIn by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    PhonePage(MusicUi.page, header = {
        PhoneTitles(BarSpot.LISTEN) {
            Box {
                HeadButton(PhoneIcons.More, "More") { more = true }
                androidx.compose.material3.DropdownMenu(more, { more = false }) {
                    @Composable
                    fun entry(text: String, action: () -> Unit) = androidx.compose.material3.DropdownMenuItem(text = { Text(text) }, onClick = { more = false; action() })
                    entry("Refresh") { scope.launch { refreshMusic() } }
                    entry("New playlist") { MusicUi.newPlaylist = true }
                    entry("Music settings") { ProfileUi.guarded { Nav.open(Screen.SettingsPage(Section.MUSIC.name)) } }
                    if (io.github.sherazi5110.cloudstream.yt.Yt.webSignedIn) entry("Sign out of YouTube Music") { io.github.sherazi5110.cloudstream.yt.Yt.webSignOut(); MusicUi.ytmLists = emptyList() }
                    else entry("Sign in to YouTube Music") { signIn = true }
                }
            }
        }
        val pages = listOf("home" to "Home", "explore" to "Explore", "library" to "Library")
        PhoneSections("Search songs", { MusicUi.searching = true }, pages.map { it.second }, pages.indexOfFirst { it.first == MusicUi.page }) { MusicUi.page = pages[it].first }
        Box(Modifier.height(6.dp))
    }) {
        when (MusicUi.page) {
            "explore" -> ExplorePage(openMood)
            "library" -> LibraryPage()
            else -> HomePage(openMood)
        }
    }
    if (signIn) YtWebSignIn { signIn = false }
}

/** YouTube Music's Home again (Quick picks, shelves, suggestions). */
private suspend fun refreshMusic() {
    Music.forgetAccountPicks(); MusicUi.quickPicks = emptyList(); MusicUi.ytmLists = emptyList(); MusicUi.ytTracks.clear()
    Music.loadYtMusic(); runCatching { Music.loadPopular() }
}

@Composable
private fun TopBar() {
    // Home · Explore · Library · Search in one glass pill; on TVs and tablets the song playing sits in a pill beside it
    // (tap it for the full-screen player). Reached with ↑, never by a lost selection.
    NavArea("music tabs", listOf(androidx.compose.ui.focus.FocusDirection.Up)) { nav ->
    Row(nav.fillMaxWidth().padding(horizontal = PageSide, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        // A phone held sideways leaves out the emblem and Settings (it's in the app's Settings) for the song playing.
        val low = lowScreen
        if (!low) Box(Modifier.size(36.dp).background(Palette.accentBrush, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.MusicNote, null, tint = Palette.onAccent, modifier = Modifier.size(20.dp))
        }
        if (!low) Spacer(Modifier.width(20.dp))
        Row(Modifier.barGlass(RoundedCornerShape(50), elevation = 6).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf("home" to "Home", "explore" to "Explore", "library" to "Library").forEach { (id, label) ->
                NavPill(label, MusicUi.page == id) { MusicUi.page = id }
            }
            // A phone held sideways: the magnifier alone, so the song playing keeps some room beside it.
            NavPill(if (low) "" else "Search", false, Icons.Filled.Search) { MusicUi.searching = true }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { TopMiniPlayer(Modifier.padding(horizontal = 12.dp)) }
        // Refresh: YouTube Music's Home again (Quick picks, shelves, suggestions).
        val refreshScope = androidx.compose.runtime.rememberCoroutineScope()
        IconAction(Icons.Filled.Refresh, "Refresh") {
            refreshScope.launch { refreshMusic() }
        }
        if (!low) IconAction(Icons.Filled.Settings, "Music settings") { Nav.open(Screen.SettingsPage(Section.MUSIC.name)) }
        // YouTube Music's sign-in (Google's own page, as in MeeTube): Home, Quick picks and the library become yours.
        var signIn by remember { mutableStateOf(false) }
        var accountMenu by remember { mutableStateOf(false) }
        val web = io.github.sherazi5110.cloudstream.yt.Yt.webSignedIn
        val onAccount = { if (web) accountMenu = true else signIn = true }
        Box {
            IconAction(Icons.Filled.AccountCircle, if (web) "Your account" else "Sign in to YouTube Music",
                tint = if (web) Palette.accentText else Color.White) { onAccount() }
            androidx.compose.material3.DropdownMenu(accountMenu, { accountMenu = false }) {
                androidx.compose.material3.DropdownMenuItem(text = { Text("Your library") }, onClick = { accountMenu = false; MusicUi.page = "library" })
                androidx.compose.material3.DropdownMenuItem(text = { Text("Music settings") }, onClick = { accountMenu = false; Nav.open(Screen.SettingsPage(Section.MUSIC.name)) })
                androidx.compose.material3.DropdownMenuItem(text = { Text("Sign out of YouTube Music") }, onClick = {
                    accountMenu = false; io.github.sherazi5110.cloudstream.yt.Yt.webSignOut(); MusicUi.ytmLists = emptyList()
                })
            }
        }
        if (signIn) YtWebSignIn { signIn = false }
    }
    }
}

/** A tab inside the top pill: the accent when chosen. */
@Composable
private fun NavPill(label: String, on: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(Modifier.card(shape, focusScale = 1.04f, onClick = onClick).then(if (on) Modifier.background(Palette.accentBrush, shape) else Modifier)
        .padding(horizontal = 18.dp, vertical = 9.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        val ink = if (on) Palette.onAccent else Palette.text.copy(alpha = 0.85f)
        icon?.let { Icon(it, if (label.isEmpty()) "Search" else null, tint = ink, modifier = Modifier.padding(end = if (label.isEmpty()) 0.dp else 6.dp).size(16.dp)) }
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = ink, maxLines = 1)
    }
}

/** The cover in a circle with the song's progress drawn round it (the mini players). */
@Composable
private fun RingArt(t: Music.Track, size: androidx.compose.ui.unit.Dp) {
    val accent = Palette.accent
    val progress = if (Music.length > 0) (Music.position.toFloat() / Music.length).coerceIn(0f, 1f) else 0f
    Box(Modifier.size(size).drawBehind {
        val stroke = 2.5.dp.toPx()
        drawCircle(Color.White.copy(alpha = 0.14f), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        drawArc(accent, -90f, 360f * progress, false, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }.padding(4.dp)) {
        NetImage(t.thumbnail, Modifier.fillMaxSize().clip(CircleShape))
    }
}

/** Three bars that bounce while music plays (beside the song in the top pill). */
@Composable
private fun PlayingBars(modifier: Modifier = Modifier) {
    val accent = Palette.accent
    // Paused or Saver: still bars (the animation redrew the window every frame).
    if (!Music.playing || io.github.sherazi5110.cloudstream.Memory.saver) {
        Box(modifier.size(16.dp).drawBehind {
            val w = size.width / 5
            for (i in 0..2) drawRoundRect(accent, topLeft = androidx.compose.ui.geometry.Offset(i * 2 * w, size.height * 0.6f),
                size = androidx.compose.ui.geometry.Size(w, size.height * 0.4f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2))
        })
        return
    }
    val anim = androidx.compose.animation.core.rememberInfiniteTransition(label = "bars")
    val phase by anim.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(
        androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing)), label = "phase")
    val on = Music.playing
    Box(modifier.size(16.dp).drawBehind {
        val w = size.width / 5
        listOf(0f, 0.33f, 0.66f).forEachIndexed { i, off ->
            val h = if (on) (0.35f + 0.65f * kotlin.math.abs(kotlin.math.sin((phase + off) * Math.PI)).toFloat()) else 0.3f
            drawRoundRect(accent, topLeft = androidx.compose.ui.geometry.Offset(i * 2 * w, size.height * (1 - h)),
                size = androidx.compose.ui.geometry.Size(w, size.height * h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2))
        }
    })
}

/** TVs and tablets: the song playing, as a pill in Music's top bar; tap it for the full-screen player. */
@Composable
private fun TopMiniPlayer(modifier: Modifier = Modifier) {
    val t = Music.current ?: return
    val shape = RoundedCornerShape(50)
    ActionRow(onClick = { MusicUi.playerOpen = true }, modifier = modifier.widthIn(max = 380.dp).barGlass(shape, elevation = 6),
        shape = shape, padding = PaddingValues(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), focusScale = 1.03f,
        actions = {
            IconAction(if (Music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play/pause") { Music.toggle() }
            IconAction(Icons.Filled.SkipNext, "Next") { Music.next() }
        }) {
        RingArt(t, 44.dp)
        Column(Modifier.weight(1f, fill = false).padding(start = 10.dp, end = 10.dp)) {
            Text(t.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Music.error ?: if (Music.loading) "Loading…" else t.artist, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlayingBars()
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    if (!isWide) return Chip(label, selected, compact = true, onClick = onClick)
    Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) Color.Black else Color.White,
        modifier = Modifier.card(RoundedCornerShape(8.dp)) { onClick() }
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp))
}

@Composable
private fun HomePage(openMood: (String) -> Unit) {
    val live = Music.suggestions.ifEmpty { Music.popular }
    // Taken once (and again when you come back to Music), not every time a song starts or is picked.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { MusicUi.quickPicks = emptyList() } }
    if (MusicUi.quickPicks.isEmpty() && live.isNotEmpty()) MusicUi.quickPicks = live
    // YouTube Music's own Quick picks; they stay put while songs play (they used to vanish until one was picked).
    val quick = Music.ytmQuick.ifEmpty { MusicUi.quickPicks.ifEmpty { live } }
    // The charts for your country, languages and the world (Settings → Music), once a day.
    // Kept in [MusicUi] between visits: coming back to Music shows them at once, at the same place (they loaded again
    // and the page jumped back up).
    val choices = io.github.sherazi5110.cloudstream.Settings.musicCountry + io.github.sherazi5110.cloudstream.Settings.musicLanguages
    val charts = MusicUi.charts.takeIf { it.first == choices }?.second.orEmpty()
    LaunchedEffect(choices, io.github.sherazi5110.cloudstream.Settings.musicSetupDone) {
        val fresh = runCatching { io.github.sherazi5110.cloudstream.MusicCharts.load() }.getOrDefault(emptyList())
        if (fresh.isNotEmpty() || MusicUi.charts.first != choices) MusicUi.charts = choices to fresh
    }
    val recent = MusicUi.tracks(WebHistory.songs.items.take(20))
    val liked = MusicUi.tracks(MusicLibrary.favourites.items.take(20))
    val downloads = MusicUi.tracks(MusicLibrary.downloads.items.take(20))
    val side = PageSide
    val cols = if (isWide) 2 else 1
    val phone = !isWide
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = PageEnd + LocalBottomInset.current)) {
        val moods = @Composable { top: androidx.compose.ui.unit.Dp ->
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = side, end = side, top = top, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MusicUi.moods.forEach { m -> Chip(m, false) { openMood(m) } }
            }
        }
        // Phones have a row of chips above already: the moods come after the first shelves there.
        if (!phone) item { moods(6.dp) }
        // A featured playlist (YouTube Music's first one) or the first quick pick, big, at the top.
        val featured = Music.ytmShelves.firstOrNull { it.cards.isNotEmpty() }?.let { sh -> sh.cards.first() to sh.title }
        if (featured != null || quick.isNotEmpty()) item(key = "featured") { Featured(featured, quick) }
        if (recent.isNotEmpty()) item(key = "jump") { Shelf("Jump back in", recent) }
        if (quick.isNotEmpty()) {
            item { ShelfTitle("Quick picks", "Play all") { Music.play(quick.first(), quick) } }
            // Two columns beside the player panel (one on phones), so no song is cut off at the edge.
            quick.take(12).chunked(cols).forEachIndexed { r, pair ->
                item(key = "q$r") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = side), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        pair.forEach { t -> SongRow(t, quick, Modifier.weight(1f)) }
                        repeat(cols - pair.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (phone) item(key = "moods") { ShelfTitle("Moods"); moods(0.dp) }
        // YouTube Music's Home shelves (Listen again, your mixes, most played… when signed in).
        if (Music.ytmShelves.isNotEmpty()) item(key = "from-ytm") {
            Text("FROM YOUTUBE MUSIC", style = MaterialTheme.typography.labelMedium, color = Palette.muted, letterSpacing = 1.5.sp,
                modifier = Modifier.padding(start = side, top = 22.dp))
        }
        Music.ytmShelves.forEachIndexed { i, sh ->
            if (sh.songs.size >= 2) item(key = "ytm|$i|${sh.title}") { Shelf(sh.title, sh.songs) }
            else if (sh.cards.isNotEmpty()) item(key = "ytmc|$i|${sh.title}") { CardShelf(sh.title, sh.cards) }
        }
        if (Music.ytmShelves.isEmpty()) Music.shelves.forEachIndexed { i, (title, tracks) -> item(key = "yt|$i|$title") { Shelf(title, tracks) } }
        charts.forEach { c -> item(key = "chart|" + c.key) { Shelf(c.title, c.tracks) } }
        if (liked.isNotEmpty()) item { Shelf("Your liked songs", liked) }
        if (Music.popular.isNotEmpty() && Music.ytmShelves.none { it.title == "Trending" }) item { Shelf("Trending", Music.popular) }
        if (downloads.isNotEmpty()) item { Shelf("Downloaded", downloads) }
        if (quick.isEmpty() && recent.isEmpty()) item {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }
}

/** Home's big card: the cover (a record peeking out behind it), what it is, its title and Open / Play. */
@Composable
private fun Featured(card: Pair<io.github.sherazi5110.cloudstream.yt.YtMusic.Card, String>?, quick: List<Music.Track>) {
    val first = quick.firstOrNull()
    val title = card?.first?.title ?: first?.title ?: return
    val subtitle = card?.first?.subtitle ?: first?.artist.orEmpty()
    val art = card?.first?.thumbnail ?: first?.thumbnail
    val open = {
        if (card != null) {
            val c = card.first
            if (c.browseId != null) MusicUi.openYtm(c)
            else c.videoId?.let { Music.play(Music.Track("https://www.youtube.com/watch?v=$it", c.title, c.subtitle, c.thumbnail, 0)) }
        } else first?.let { Music.play(it, quick) }
        Unit
    }
    val shape = RoundedCornerShape(24.dp)
    Row(Modifier.padding(horizontal = PageSide, vertical = 10.dp).fillMaxWidth().clip(shape)
        .background(Brush.horizontalGradient(listOf(Palette.accent.copy(alpha = 0.22f), Palette.pane(0.55f))))
        .border(1.dp, Color.White.copy(alpha = 0.10f), shape).padding(if (isWide) 28.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Vinyl(art, Modifier.height(if (isWide) 220.dp else if (smallPhone) 78.dp else 110.dp))
        Column(Modifier.weight(1f).padding(start = if (isWide) 40.dp else 14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tag("FEATURED", Palette.accentText)
                if (isWide) Tag((card?.second ?: "Quick picks").uppercase(), Palette.text.copy(alpha = 0.7f))
            }
            Text(title, style = if (isWide) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Palette.text,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp))
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = Palette.muted, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            Row(Modifier.padding(top = if (isWide) 20.dp else 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(if (card?.first?.browseId != null) "Open" else "Play", Icons.Filled.PlayArrow, compact = !isWide) { open() }
                if (card == null && quick.size > 1 && isWide) PillButton("Shuffle", Icons.Filled.Shuffle, primary = false) {
                    Music.shuffle = true; Music.play(quick.random(), quick)
                }
            }
        }
    }
}

@Composable
private fun Tag(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = color, letterSpacing = 1.sp, maxLines = 1,
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50)).background(color.copy(alpha = 0.10f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp))
}

/** A square cover with a record half out from behind it. */
@Composable
private fun Vinyl(art: String?, modifier: Modifier) {
    Box(modifier.aspectRatio(1.3f), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxHeight(0.94f).aspectRatio(1f).align(Alignment.CenterEnd).drawBehind {
            drawCircle(Color(0xFF0E0E12))
            for (k in 1..6) drawCircle(Color.White.copy(alpha = 0.05f), radius = size.minDimension / 2 * (0.4f + k * 0.09f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
            drawCircle(Color(0xFF2A2A30), radius = size.minDimension * 0.16f)
        })
        NetImage(art, Modifier.fillMaxHeight().aspectRatio(1f).shadow(18.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)))
    }
}

@Composable
private fun ExplorePage(openMood: (String) -> Unit) {
    val side = PageSide
    val cols = if (isWide) 4 else 2
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = PageEnd + LocalBottomInset.current)) {
        item {
            // A phone: each as wide as its name (a third of the width broke "releases" over two lines).
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(if (isWide) 12.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("New releases" to "New songs this week", "Charts" to "Top songs this week", "Party" to "Party")
                    .forEach { (label, q) ->
                        Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = (if (isWide) Modifier.weight(1f) else Modifier)
                            .card(RoundedCornerShape(12.dp)) { openMood(q) }
                            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp)).padding(horizontal = if (isWide) 18.dp else 16.dp, vertical = if (isWide) 18.dp else 13.dp))
                    }
            }
        }
        if (Music.popular.isNotEmpty()) item { Shelf("Trending", Music.popular) }
        item { ShelfTitle("Moods & genres") }
        MusicUi.genres.chunked(cols).forEachIndexed { r, row ->
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEachIndexed { c, g ->
                        Row(Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(8.dp)).card(RoundedCornerShape(8.dp)) { openMood(g) }
                            .background(Color.White.copy(alpha = 0.07f)), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(5.dp).fillMaxHeight().background(MusicUi.genreColor(r * cols + c)))
                            Text(g, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 14.dp))
                        }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun LibraryPage() {
    var filter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("all") }
    val side = PageSide
    // Each row with its list key: your playlists' keys apart from the built-in lists' (a playlist named "fav", "dl"
    // or "recent" repeated a key and closed the app).
    val rows = buildList<Pair<String, Triple<String, String, String>>> {
        if (filter in setOf("all", "playlists")) {
            add("lfav" to Triple("fav", "Liked songs", "Auto playlist · ${MusicLibrary.favourites.items.size} songs"))
            MusicLibrary.playlists.keys.sorted().forEach { add("pl:$it" to Triple(it, it, "Playlist · ${MusicLibrary.playlists[it]?.size ?: 0} songs")) }
        }
        if (filter in setOf("all", "downloads") && MusicLibrary.downloads.items.isNotEmpty()) add("ldl" to Triple("dl", "Downloaded", "${MusicLibrary.downloads.items.size} songs · plays without internet"))
        if (filter in setOf("all", "recent")) add("lrecent" to Triple("recent", "Recently played", "${WebHistory.songs.items.size} songs"))
        if (filter in setOf("all", "playlists")) {
            MusicUi.ytmLists.forEach { add("lytm:" + it.browseId to Triple("ytm:" + it.browseId, it.title, it.subtitle.ifBlank { "Your YouTube Music playlist" })) }
            if (MusicUi.ytmLists.isEmpty()) MusicUi.ytLists.forEach { add("lyt:" + it.playlistId to Triple("yt:" + it.playlistId, it.title, "Your YouTube playlist")) }
        }
    }
    LaunchedEffect(io.github.sherazi5110.cloudstream.yt.Yt.webSignedIn) {
        if (io.github.sherazi5110.cloudstream.yt.Yt.webSignedIn && MusicUi.ytmLists.isEmpty())
            MusicUi.ytmLists = runCatching { io.github.sherazi5110.cloudstream.yt.YtMusic.playlists() }.getOrDefault(emptyList())
                .also { l -> l.forEach { MusicUi.ytmNames["ytm:" + it.browseId] = it.title } }
    }
    LaunchedEffect(io.github.sherazi5110.cloudstream.yt.Yt.signedIn) {
        if (io.github.sherazi5110.cloudstream.yt.Yt.signedIn && MusicUi.ytLists.isEmpty())
            MusicUi.ytLists = runCatching { io.github.sherazi5110.cloudstream.yt.Yt.playlists().items.filter { it.playlistId != null } }.getOrDefault(emptyList())
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = PageEnd + LocalBottomInset.current)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = side, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf("all" to "All") + (if (MusicLibrary.downloads.items.isNotEmpty()) listOf("downloads" to "Downloads") else emptyList()) +
                        listOf("playlists" to "Playlists", "recent" to "Recent")).forEach { (id, label) ->
                        Chip(label, filter == id) { filter = id }
                    }
                }
            }
            uniqueItems(rows, key = { it.first }) { (_, row) ->
                val (id, name, sub) = row
                val cover = MusicUi.listTracks(id).firstOrNull()?.thumbnail
                Row(Modifier.fillMaxWidth().card(RoundedCornerShape(8.dp)) { MusicUi.openList = id }.padding(horizontal = side, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(6.dp)).background(
                        if (id == "fav") Brush.linearGradient(listOf(Color(0xFF8E24AA), Color(0xFFEC407A)))
                        else Brush.linearGradient(listOf(Palette.surfaceHigh, Palette.surfaceHigh))),
                        contentAlignment = Alignment.Center) {
                        when {
                            id == "fav" -> Icon(Icons.Filled.Favorite, null, tint = Color.White, modifier = Modifier.size(30.dp))
                            id == "dl" -> Icon(Icons.Filled.DownloadDone, null, tint = Color.White, modifier = Modifier.size(30.dp))
                            cover != null -> NetImage(cover, Modifier.fillMaxSize())
                            id.startsWith("yt:") -> NetImage(MusicUi.ytLists.firstOrNull { "yt:" + it.playlistId == id }?.thumbnail, Modifier.fillMaxSize())
                            id.startsWith("ytm:") -> NetImage(MusicUi.ytmLists.firstOrNull { "ytm:" + it.browseId == id }?.thumbnail, Modifier.fillMaxSize())
                            else -> Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = Color.White)
                        }
                    }
                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                        Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(sub, style = MaterialTheme.typography.bodyMedium, color = Palette.muted, maxLines = 1)
                    }
                }
            }
        }
        // "+ New" playlist, like YouTube Music's.
        Row(Modifier.align(Alignment.BottomEnd).padding(end = if (isWide) 24.dp else side, bottom = (if (isWide) 100.dp else 8.dp) + LocalBottomInset.current)
            .card(RoundedCornerShape(50)) { MusicUi.newPlaylist = true }.background(Color.White, RoundedCornerShape(50))
            .padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Add, null, tint = Color.Black)
            Text("New", color = Color.Black, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun SearchPage(search: (String) -> Unit) {
    val side = PageSide
    // Remote: the search box has the focus when the page opens, and the top result once results arrive.
    val box = remember { androidx.compose.ui.focus.FocusRequester() }
    val topPlay = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { if (isTv && MusicUi.results.isEmpty()) runCatching { box.requestFocus() } }
    LaunchedEffect(MusicUi.results) { if (isTv && MusicUi.results.isNotEmpty()) { kotlinx.coroutines.delay(150); runCatching { topPlay.requestFocus() } } }
    Column(Modifier.fillMaxSize()) {
        if (!isWide) PhoneSearchRow(MusicUi.query, { MusicUi.query = it }, "Songs, artists, albums", { MusicUi.searching = false; MusicUi.results = emptyList(); MusicUi.query = "" },
            onSearch = { search(MusicUi.query.trim()) }, autoFocus = MusicUi.results.isEmpty())
        else Row(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.AutoMirrored.Filled.ArrowBack, "Back") { MusicUi.searching = false; MusicUi.results = emptyList(); MusicUi.query = "" }
            OutlinedTextField(MusicUi.query, { MusicUi.query = it }, singleLine = true, shape = RoundedCornerShape(50),
                placeholder = { Text("Search songs, artists, albums") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (MusicUi.query.isNotEmpty()) IconAction(Icons.Filled.Close, "Clear") { MusicUi.query = "" } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { search(MusicUi.query.trim()) }),
                modifier = Modifier.tvKeyboard().weight(1f).padding(start = 8.dp).focusRequester(box).dpadLeaves())
            // TVs and tablets: the song playing stays at hand (the top bar with its pill isn't on this page).
            TopMiniPlayer(Modifier.padding(start = 12.dp))
        }
        if (MusicUi.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        MusicUi.error?.let { Text(it, color = Palette.muted, modifier = Modifier.padding(horizontal = side, vertical = 8.dp)) }
        val results = MusicUi.results
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = side, end = side, top = 4.dp, bottom = PageEnd + LocalBottomInset.current)) {
            // The top result big, like YouTube Music.
            results.firstOrNull()?.let { top ->
                item {
                    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(12.dp)).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        NetImage(top.thumbnail, Modifier.size(110.dp).clip(RoundedCornerShape(8.dp)))
                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                            Text(top.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("Song · ${top.artist}" + (top.seconds.takeIf { it > 0 }?.let { " · " + clock(it * 1000) } ?: ""),
                                style = MaterialTheme.typography.bodyMedium, color = Palette.muted, maxLines = 1)
                            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PillButton("Play", Icons.Filled.PlayArrow, Modifier.focusRequester(topPlay), compact = true) { Music.play(top, results) }
                                PillButton("Save", Icons.AutoMirrored.Filled.PlaylistAdd, primary = false, compact = true) { MusicUi.saveFor = top }
                            }
                        }
                    }
                }
            }
            // uniqueItems: a song listed twice closed the app (repeated key).
            uniqueItems(results.drop(1), key = { "r" + it.url }) { t -> SongRow(t, results) }
            if (results.isEmpty() && !MusicUi.busy && MusicUi.error == null) item {
                Text("Search for a song or an artist. Music plays from YouTube, audio only, without ads, and keeps playing in the background.",
                    color = Palette.muted, modifier = Modifier.padding(vertical = 16.dp))
            }
        }
    }
}

@Composable
private fun TrackListPage(title: String, tracks: List<Music.Track>, onBack: () -> Unit, playlist: String? = null, action: Pair<String, () -> Unit>? = null) {
    val side = PageSide
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = PageEnd + LocalBottomInset.current)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = if (isWide) side else 8.dp, end = side, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (isWide) IconAction(Icons.AutoMirrored.Filled.ArrowBack, "Back") { onBack() } else PhoneBack(onBack)
                Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                action?.let { (label, run) -> PillButton(label, null, primary = false, compact = true) { run() } }
                if (isWide) TopMiniPlayer(Modifier.padding(start = 12.dp))
            }
            if (tracks.isNotEmpty()) Row(Modifier.padding(horizontal = side, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Play all", Icons.Filled.PlayArrow, compact = true) { Music.shuffle = false; Music.play(tracks.first(), tracks) }
                PillButton("Shuffle", Icons.Filled.Shuffle, primary = false, compact = true) { Music.shuffle = true; Music.play(tracks.random(), tracks) }
            }
            if (MusicUi.busy && tracks.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth().padding(side))
            else if (tracks.isEmpty()) Text("Nothing here yet. Tap ⋮ on a song (or long-press it) to like, download or save it.",
                color = Palette.muted, modifier = Modifier.padding(horizontal = side, vertical = 12.dp))
        }
        uniqueItems(tracks, key = { "t" + it.url }) { t -> SongRow(t, tracks, Modifier.padding(horizontal = side), playlist = playlist) }
    }
}

// ---------- pieces ----------

@Composable
private fun ShelfTitle(title: String, action: String? = null, extra: (@Composable () -> Unit)? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = PageSide, end = PageSide, top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = if (isWide) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        extra?.invoke()
        if (action != null && onAction != null) Text(action, style = MaterialTheme.typography.labelLarge, modifier = Modifier
            .card(RoundedCornerShape(50)) { onAction() }.border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 6.dp))
    }
}

/** A row of square song cards, like YouTube Music's shelves. */
@Composable
private fun Shelf(title: String, tracks: List<Music.Track>) {
    val w = if (isWide) 190.dp else 150.dp
    ShelfTitle(title, "Play all") { Music.play(tracks.first(), tracks) }
    TvRowScroll { rowState ->
        LazyRow(state = rowState, contentPadding = PaddingValues(horizontal = PageSide), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            uniqueItems(tracks, key = { title + it.url }) { t ->
                Column(Modifier.width(w).card(RoundedCornerShape(14.dp), onLongClick = { MusicUi.menuPlaylist = null; MusicUi.menuFor = t }) { Music.play(t, tracks) }) {
                    Box {
                        NetImage(t.thumbnail, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)))
                        if (MusicLibrary.isDownloaded(t)) Icon(Icons.Filled.DownloadDone, null, tint = Color.White,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(3.dp).size(16.dp))
                    }
                    Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                    Text(t.artist, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** A YouTube Music shelf of playlists, albums and mixes: tap one for its songs. */
@Composable
private fun CardShelf(title: String, cards: List<io.github.sherazi5110.cloudstream.yt.YtMusic.Card>) {
    val w = if (isWide) 190.dp else 150.dp
    ShelfTitle(title)
    TvRowScroll { rowState ->
        LazyRow(state = rowState, contentPadding = PaddingValues(horizontal = PageSide), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            uniqueItems(cards, key = { title + (it.browseId ?: it.videoId) }) { c ->
                Column(Modifier.width(w).card(RoundedCornerShape(8.dp)) {
                    if (c.browseId != null) MusicUi.openYtm(c)
                    else c.videoId?.let { Music.play(Music.Track("https://www.youtube.com/watch?v=$it", c.title, c.subtitle, c.thumbnail, 0)) }
                }) {
                    NetImage(c.thumbnail, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)))
                    Text(c.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                    Text(c.subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** A song in a list: picture, title, artist, ⋮. Tap plays it (the list after it plays next); long-press or ⋮ for the menu. */
@Composable
private fun SongRow(t: Music.Track, list: List<Music.Track>, modifier: Modifier = Modifier, playlist: String? = null) {
    val now = Music.current?.url == t.url
    val menu = { MusicUi.menuPlaylist = playlist; MusicUi.menuFor = t }
    // ⋮ sits beside the song (→ from it), not inside it, where the remote couldn't reach it.
    ActionRow(onClick = { Music.play(t, list) }, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp),
        background = if (now) Color.White.copy(alpha = 0.1f) else Color.Transparent,
        padding = PaddingValues(vertical = 6.dp, horizontal = 4.dp), onLongClick = menu,
        actions = { IconAction(Icons.Filled.MoreVert, "More") { menu() } }) {
        Box {
            NetImage(t.thumbnail, Modifier.size(56.dp).clip(RoundedCornerShape(4.dp)))
            if (now && Music.playing) Icon(Icons.Filled.Pause, null, tint = Color.White,
                modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(4.dp).size(18.dp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (MusicLibrary.isDownloaded(t)) Icon(Icons.Filled.DownloadDone, "Downloaded", tint = Palette.muted, modifier = Modifier.padding(end = 4.dp).size(14.dp))
                Text(listOfNotNull(t.artist.ifBlank { null }, t.seconds.takeIf { it > 0 }?.let { clock(it * 1000) })
                    .joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ---------- the song menu (a sheet from the bottom, like YouTube Music's) ----------

@Composable
private fun SongMenu(t: Music.Track) {
    val context = LocalContext.current
    val close = { MusicUi.menuFor = null }
    BackHandler { close() }
    // The remote stays in the menu, starts on "Play next" and, when the menu closes, goes back to the song.
    val firstTile = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstTile.requestFocus() } }
    FocusOverlay("song menu") { trap ->
    // A tap outside closes it (the dimmed backdrop isn't selectable: the remote's buttons are all in the menu).
    Box(Modifier.fillMaxSize().freshOkOnly().background(Color.Black.copy(alpha = 0.55f))
        .pointerInput(Unit) { detectTapGestures { close() } },
        contentAlignment = Alignment.BottomCenter) {
        Column(trap.widthIn(max = 900.dp).fillMaxWidth().background(Palette.panel, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(bottom = 12.dp + LocalBottomInset.current)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                NetImage(t.thumbnail, Modifier.size(48.dp).clip(RoundedCornerShape(4.dp)))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1)
                }
                IconAction(if (MusicLibrary.isFavourite(t)) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Like") { MusicLibrary.toggleFavourite(t) }
                IconAction(Icons.Filled.Close, "Close") { close() }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.1f)))
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile(Icons.AutoMirrored.Filled.QueueMusic, "Play next", Modifier.weight(1f), firstTile) { Music.playNext(t); close() }
                Tile(Icons.AutoMirrored.Filled.PlaylistAdd, "Save to playlist", Modifier.weight(1f)) { MusicUi.saveFor = t; close() }
                Tile(Icons.Filled.Share, "Share", Modifier.weight(1f)) {
                    runCatching {
                        context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                            .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, "${t.title} — ${t.artist}\n${t.url}"), "Share")
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    close()
                }
            }
            MenuLine(Icons.Filled.Radio, "Start mix") { Music.startMix(t); close() }
            MenuLine(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue") { Music.addToQueue(t); close() }
            MenuLine(Icons.Filled.Edit, if (Lyrics.own(t.url) != null) "Change your lyrics" else "Add lyrics") { MusicUi.lyricsFor = t; close() }
            MenuLine(if (MusicLibrary.isFavourite(t)) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                if (MusicLibrary.isFavourite(t)) "Remove from liked songs" else "Add to liked songs") { MusicLibrary.toggleFavourite(t); close() }
            // Songs can't be downloaded any more; ones downloaded before can still be removed.
            if (MusicLibrary.isDownloaded(t)) MenuLine(Icons.Filled.DownloadDone, "Remove download") { close(); Confirm.ask("Remove this download?", "${t.title} will be removed from your phone. It still plays online.", "Remove") { MusicLibrary.deleteDownload(t) } }
            MusicUi.menuPlaylist?.let { p -> MenuLine(Icons.Filled.Close, "Remove from $p") { MusicLibrary.removeFromPlaylist(p, t); close() } }
        }
    }
    }
}

@Composable
private fun Tile(icon: ImageVector, label: String, modifier: Modifier, focus: androidx.compose.ui.focus.FocusRequester? = null, onClick: () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(64.dp).then(if (focus != null) Modifier.focusRequester(focus) else Modifier).card(RoundedCornerShape(10.dp)) { onClick() }
            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { Icon(icon, label, tint = Color.White) }
        Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun MenuLine(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().card(RoundedCornerShape(8.dp), focusScale = 1.01f) { onClick() }.padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.White)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 20.dp))
    }
}

@Composable
private fun SaveToPlaylist(t: Music.Track) {
    var name by remember { mutableStateOf("") }
    SimpleDialog("Save to playlist", { MusicUi.saveFor = null }) {
        MusicLibrary.playlists.keys.sorted().forEach { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).card(RoundedCornerShape(10.dp)) { MusicLibrary.addToPlaylist(p, t); MusicUi.saveFor = null }
                .background(Palette.surface, RoundedCornerShape(10.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, null)
                Text(p, modifier = Modifier.padding(start = 12.dp))
            }
        }
        OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("New playlist name") }, modifier = Modifier.tvKeyboard().fillMaxWidth().padding(top = 8.dp))
        PillButton("Create and save", Icons.Filled.Add, Modifier.padding(top = 8.dp), compact = true) {
            if (name.isNotBlank()) { MusicLibrary.addToPlaylist(name, t); MusicUi.saveFor = null }
        }
    }
}

@Composable
private fun NewPlaylistDialog() {
    var name by remember { mutableStateOf("") }
    SimpleDialog("New playlist", { MusicUi.newPlaylist = false }) {
        OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("Name") }, modifier = Modifier.tvKeyboard().fillMaxWidth())
        PillButton("Create", Icons.Filled.Add, Modifier.padding(top = 8.dp), compact = true) {
            if (name.isNotBlank()) { MusicLibrary.createPlaylist(name); MusicUi.newPlaylist = false; MusicUi.openList = name.trim() }
        }
    }
}

// ---------- players ----------

/**
 * The full-screen player. TVs and tablets: the cover (a record behind it) on the left; "Playing from YouTube", the
 * title, actions, seek bar and controls on the right, with Lyrics · Up next · Info under them. Phones: the same,
 * one under the other. The corner button shows the lyrics alone, big.
 */
@Composable
private fun FullPlayer(modifier: Modifier = Modifier) {
    val t = Music.current ?: return
    Box(modifier.fillMaxSize().coverBackground()
        .pointerInput(Unit) { detectTapGestures { } }.topSafe().sideSafe()) {
        Column(Modifier.fillMaxSize().padding(horizontal = if (isWide) 40.dp else 16.dp).padding(top = 12.dp, bottom = 12.dp + LocalBottomInset.current)) {
            PlayerTopBar(t)
            when {
                MusicUi.lyricsFull -> LyricsView(t, Modifier.weight(1f).fillMaxWidth(), big = true)
                isWide -> WidePlayer(t, Modifier.weight(1f))
                else -> PhonePlayer(t, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PlayerTopBar(t: Music.Track) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icons.Filled.KeyboardArrowDown, "Close player", size = 44.dp) {
            if (MusicUi.lyricsFull) MusicUi.lyricsFull = false else MusicUi.playerOpen = false
        }
        Text(if (MusicUi.lyricsFull) "LYRICS" else "NOW PLAYING", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp, color = Palette.text.copy(alpha = 0.8f), modifier = Modifier.padding(start = 14.dp).weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // Full-screen lyrics hide the controls: play/pause stays here for the remote and the mouse.
            if (MusicUi.lyricsFull) RoundButton(Icons.Filled.Edit, "Add or change lyrics", size = 44.dp) { MusicUi.lyricsFor = t }
            if (MusicUi.lyricsFull) RoundButton(if (Music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (Music.playing) "Pause" else "Play",
                size = 44.dp) { Music.toggle() }
            RoundButton(if (MusicUi.lyricsFull) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, "Full-screen lyrics",
                size = 44.dp, selected = MusicUi.lyricsFull) { MusicUi.lyricsFull = !MusicUi.lyricsFull }
        }
    }
}

@Composable
private fun WidePlayer(t: Music.Track, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(0.42f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Turntable(t.thumbnail, Modifier.padding(end = 20.dp, bottom = 12.dp).fillMaxWidth(0.97f))
        }
        // A phone held sideways: the controls and the lyrics under them scroll (squeezed in, the buttons went flat).
        if (lowScreen) Column(Modifier.weight(0.58f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 16.dp)) {
            PlayerInfo(t, centered = false)
            PlayerTabs(t, Modifier.fillMaxWidth().height(240.dp))
        } else Column(Modifier.weight(0.58f).fillMaxHeight().padding(start = 16.dp, top = 8.dp)) {
            PlayerInfo(t, centered = false)
            PlayerTabs(t, Modifier.fillMaxWidth().weight(1f))
        }
    }
}

@Composable
private fun PhonePlayer(t: Music.Track, modifier: Modifier) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Turntable(t.thumbnail, Modifier.padding(vertical = 12.dp).widthIn(max = 420.dp).fillMaxWidth(0.94f))
        PlayerInfo(t, centered = true)
        PlayerTabs(t, Modifier.fillMaxWidth().height(340.dp))
    }
}

/** Where it plays from, the title, the artist, the action chips, the seek bar and the controls. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PlayerInfo(t: Music.Track, centered: Boolean) {
    val playPause = remember { androidx.compose.ui.focus.FocusRequester() }
    // The player takes the remote's selection when it opens, on Play/Pause.
    LaunchedEffect(Unit) { if (isTv) { kotlinx.coroutines.delay(100); runCatching { playPause.requestFocus() } } }
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Text("PLAYING FROM YOUTUBE", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
        color = Palette.accentText, textAlign = align, modifier = Modifier.fillMaxWidth())
    Text(t.title, style = when { lowScreen -> MaterialTheme.typography.titleLarge; isTv -> MaterialTheme.typography.headlineLarge; isWide -> MaterialTheme.typography.displaySmall; else -> MaterialTheme.typography.headlineSmall },
        fontWeight = FontWeight.Bold, color = Palette.text, maxLines = if (isTv || lowScreen) 1 else 2, overflow = TextOverflow.Ellipsis, textAlign = align,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
    Text(Music.error ?: if (Music.loading) "Loading…" else t.artist, style = MaterialTheme.typography.titleMedium,
        color = if (Music.error != null) Palette.error else Palette.text.copy(alpha = 0.8f), maxLines = 1, textAlign = align,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    Row(Modifier.fillMaxWidth().padding(vertical = if (lowScreen) 8.dp else 14.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (centered) Alignment.CenterHorizontally else Alignment.Start)) {
        val liked = MusicLibrary.isFavourite(t)
        ActionPill(if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Like", liked) { MusicLibrary.toggleFavourite(t) }
        ActionPill(Icons.AutoMirrored.Filled.PlaylistAdd, "Playlist") { MusicUi.saveFor = t }
        ActionPill(Icons.Filled.Radio, "Radio") { Music.startMix(t) }
        ActionPill(Icons.Filled.Shuffle, "Shuffle", Music.shuffle) { Music.shuffle = !Music.shuffle }
        ActionPill(if (Music.repeat == 2) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Repeat", Music.repeat > 0) { Music.repeat = (Music.repeat + 1) % 3 }
        ActionPill(Icons.Filled.Videocam, "Music video") { openVideo(t) }
    }
    var drag by remember { mutableStateOf<Float?>(null) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    Slider(value = drag ?: if (Music.length > 0) (Music.position.toFloat() / Music.length).coerceIn(0f, 1f) else 0f,
        onValueChange = { drag = it }, onValueChangeFinished = { drag?.let { Music.seekTo((it * Music.length).toLong()) }; drag = null },
        // A thin line with a round knob (Material's default is a tall bar with gaps).
        thumb = { Box(Modifier.size(16.dp).shadow(4.dp, CircleShape).background(Color.White, CircleShape)) },
        track = { st ->
            val f = ((st.value - st.valueRange.start) / (st.valueRange.endInclusive - st.valueRange.start)).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.18f))) {
                Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Color.White))
            }
        },
        // Reachable with the remote too: ←/→ move 10 s, ↑/↓ leave the bar (the slider would otherwise take them).
        modifier = Modifier.fillMaxWidth().height(28.dp).onPreviewKeyEvent { e ->
            val down = e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown
            when (e.key) {
                androidx.compose.ui.input.key.Key.DirectionLeft -> { if (down) Music.seekTo((Music.position - 10_000).coerceAtLeast(0)); true }
                androidx.compose.ui.input.key.Key.DirectionRight -> { if (down && Music.length > 0) Music.seekTo((Music.position + 10_000).coerceAtMost(Music.length)); true }
                androidx.compose.ui.input.key.Key.DirectionUp -> { if (down) focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Up); true }
                androidx.compose.ui.input.key.Key.DirectionDown -> { if (down) focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down); true }
                else -> false
            }
        })
    Row(Modifier.fillMaxWidth()) {
        Text(clock(Music.position), style = MaterialTheme.typography.labelSmall, color = Palette.muted)
        Spacer(Modifier.weight(1f))
        Text(clock(Music.length), style = MaterialTheme.typography.labelSmall, color = Palette.muted)
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp, if (centered) Alignment.CenterHorizontally else Alignment.Start),
        verticalAlignment = Alignment.CenterVertically) {
        IconAction(Icons.Filled.SkipPrevious, "Previous") { Music.previous() }
        Box(Modifier.size(64.dp).focusRequester(playPause).card(CircleShape) { Music.toggle() }.background(Color.White, CircleShape),
            contentAlignment = Alignment.Center) {
            if (Music.loading) CircularProgressIndicator(Modifier.size(28.dp), color = Color.Black)
            else Icon(if (Music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play/pause", tint = Color.Black, modifier = Modifier.size(34.dp))
        }
        IconAction(Icons.Filled.SkipNext, "Next") { Music.next() }
    }
}

/** Lyrics · Up next · Info under the controls; Lyrics shows the line being sung and the next ones. */
@Composable
private fun PlayerTabs(t: Music.Track, modifier: Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("lyrics" to "LYRICS", "next" to "UP NEXT", "info" to "INFO").forEach { (id, label) ->
                val on = MusicUi.playerTab == id
                val shape = RoundedCornerShape(10.dp)
                Column(Modifier.card(shape, focusScale = 1.04f) { MusicUi.playerTab = id }
                    .then(if (on) Modifier.border(1.dp, Palette.accent.copy(alpha = 0.7f), shape) else Modifier)
                    .padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                        color = if (on) Palette.text else Palette.muted)
                    Box(Modifier.padding(top = 4.dp).width(22.dp).height(2.dp).background(if (on) Palette.accent else Color.Transparent, RoundedCornerShape(1.dp)))
                }
            }
            if (MusicUi.playerTab == "lyrics") {
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(36.dp).card(CircleShape) { MusicUi.lyricsFor = t }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Edit, "Add or change lyrics", tint = Palette.muted, modifier = Modifier.size(18.dp))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
        when (MusicUi.playerTab) {
            "next" -> UpNext(Modifier.weight(1f).fillMaxWidth())
            "info" -> SongInfo(t, Modifier.weight(1f).fillMaxWidth())
            else -> LyricsView(t, Modifier.weight(1f).fillMaxWidth(), big = false)
        }
    }
}

@Composable
private fun SongInfo(t: Music.Track, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOfNotNull("Title" to t.title, "Artist" to t.artist.ifBlank { "Unknown" },
            (Music.length.takeIf { it > 0 } ?: (t.seconds * 1000)).takeIf { it > 0 }?.let { "Length" to clock(it) },
            "Plays from" to if (MusicLibrary.isDownloaded(t)) "Your downloads" else "YouTube",
            "Up next" to "${Music.upNext.size} songs").forEach { (k, v) ->
            Row {
                Text(k, style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.width(110.dp))
                Text(v, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The song's video, in the YouTube tab's player (the music pauses: one thing at a time). */
private fun openVideo(t: Music.Track) {
    val id = Regex("(?:v=|youtu\\.be/)([\\w-]{11})").find(t.url)?.groupValues?.get(1)
    if (id == null) { io.github.sherazi5110.cloudstream.App.toast("This song has no video"); return }
    Music.pauseForVideo()
    MusicUi.playerOpen = false
    Nav.open(Screen.YtWatch(io.github.sherazi5110.cloudstream.yt.Yt.videoItem(id, t.title, t.artist, t.thumbnail, t.seconds * 1000)))
}

@Composable
private fun ActionPill(icon: ImageVector, label: String, on: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(Modifier.card(shape, focusScale = 1.04f) { onClick() }
        .background(if (on) Palette.accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f), shape)
        .border(1.dp, if (on) Palette.accent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.12f), shape)
        .padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (on) Palette.accentText else Color.White, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp), maxLines = 1)
    }
}

/**
 * Synced lyrics: the line being sung fills with the accent as it's sung and stays in view. [big]: the full-screen
 * lyrics (large lines, the sung one about a third down); otherwise a few lines under the controls.
 */
@Composable
private fun LyricsView(t: Music.Track, modifier: Modifier, big: Boolean) {
    val version = MusicUi.lyricsVersion
    var lines by remember(t.url, version) { mutableStateOf(Lyrics.cached(t.url)) }
    LaunchedEffect(t.url, version) { if (lines == null) lines = runCatching { Lyrics.find(t) }.getOrDefault(emptyList()) }
    val list = lines
    val timed = remember(list) { list != null && Lyrics.timed(list) }
    // Most of the song reads from the right (Urdu, Arabic): a pause's ♪ is there too.
    val rightward = remember(list) { list.orEmpty().filter { it.text.isNotBlank() }.let { l -> l.count { Lyrics.rightToLeft(it.text) } * 2 > l.size } }
    val now by remember(list) { androidx.compose.runtime.derivedStateOf { if (timed) list!!.indexOfLast { it.ms <= Music.position } else -1 } }
    // While the remote is on a line, the list stays put (it scrolled the selected line away at each new line).
    var inList by remember { mutableStateOf(false) }
    // Opens at the line being sung (then follows it as it's sung).
    val state = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = (now - if (big) 5 else 0).coerceAtLeast(0))
    LaunchedEffect(now) { if (now >= 0 && !inList) runCatching { state.animateScrollToItem((now - if (big) 5 else 0).coerceAtLeast(0)) } }
    val accent = Palette.accentText
    val size = when { !big -> 17.sp; isTv -> 34.sp; isWide -> 30.sp; else -> 24.sp }
    when {
        list == null -> Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        list.isEmpty() -> Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No synced lyrics found for this song", color = Palette.muted, textAlign = TextAlign.Center)
            PillButton("Add lyrics", Icons.Filled.Add, compact = true) { MusicUi.lyricsFor = t }
        }
        else -> LazyColumn(modifier.onFocusChanged { inList = it.hasFocus }, state = state, verticalArrangement = Arrangement.spacedBy(if (big) 14.dp else 8.dp),
            contentPadding = PaddingValues(vertical = 12.dp)) {
            items(list.size) { i ->
                val line = list[i]
                val sung = i == now
                // Urdu, Arabic and other right-to-left lines start at the right.
                val style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = if (sung) size * (if (big) 1.15f else 1.25f) else size, lineHeight = size * 1.35f,
                    fontWeight = if (sung) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Start,
                    textDirection = if (line.text.isBlank() && rightward) androidx.compose.ui.text.style.TextDirection.Rtl else androidx.compose.ui.text.style.TextDirection.Content)
                val at = when {
                    timed -> Modifier.fillMaxWidth().card(RoundedCornerShape(8.dp), focusScale = 1.01f) { Music.seekTo(line.ms) }
                    // Only words: nothing to jump to, but the remote still walks (and scrolls) through them.
                    isTv -> Modifier.fillMaxWidth().card(RoundedCornerShape(8.dp), focusScale = 1.01f) { }
                    else -> Modifier.fillMaxWidth()
                }
                val words = line.text.ifBlank { if (timed) "♪" else "" }
                if (sung) {
                    // How much of this line has been sung, from its start to its end (the next line's start when it has none).
                    val end = line.end ?: list.getOrNull(i + 1)?.ms ?: (line.ms + 4000)
                    val motion = io.github.sherazi5110.cloudstream.Settings.lyricsMotion
                    val moves by remember(line, motion) { androidx.compose.runtime.derivedStateOf { Music.playing && Music.position - line.ms < motion.moving } }
                    val position = evenPosition(moves)
                    SungLine(words, style, accent, at, motion, end - line.ms) { position() - line.ms }
                } else androidx.compose.material3.Text(words, style = style, modifier = at,
                    color = Color.White.copy(alpha = if (!timed) 0.88f else if (i < now) 0.38f else 0.55f))
            }
        }
    }
}

/**
 * The line being sung, each word as [motion] has it [at] ms after the line began ([length]: how long it's sung), from
 * where it starts reading (the right in Urdu and Arabic). Only the drawing follows the song, the text isn't laid out again.
 */
@Composable
internal fun SungLine(text: String, style: androidx.compose.ui.text.TextStyle, accent: Color, modifier: Modifier, motion: LyricsMotion, length: Long, at: () -> Long) {
    var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val words = remember(text) { LyricsMotion.words(text) }
    val white = Color.White
    // Glow shines around its word alone, not the ones beside it: each is laid out by itself for that.
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(0)
    val alone = remember(text, style, motion) { if (motion == LyricsMotion.GLOW) words.map { measurer.measure(text.substring(it.start, it.end), style) } else emptyList() }
    androidx.compose.material3.Text(text, style = style, color = white.copy(alpha = 0.7f), onTextLayout = { layout = it },
        modifier = modifier.drawWithCache {
            val l = layout?.takeIf { it.layoutInput.text.text == text }
            val em = style.fontSize.toPx()
            // Half a space more at each side: some letters reach out of their word's box.
            val boxes = if (l == null) emptyList() else words.map { w -> l.getPathForRange(w.start, w.end).getBounds().let { it.copy(left = it.left - em * 0.12f, right = it.right + em * 0.12f) } }
            val rtl = if (l == null) emptyList() else words.map { l.getBidiRunDirection(it.start) == androidx.compose.ui.text.style.ResolvedTextDirection.Rtl }
            val side = if (l != null && l.getParagraphDirection(0) == androidx.compose.ui.text.style.ResolvedTextDirection.Rtl) 1f else -1f
            onDrawWithContent {
                if (l == null) { drawContent(); return@onDrawWithContent }
                val ms = at()
                val looks = words.map { motion.look(it, ms, length) }
                // The words stand where the text has them: it's drawn once, and only the colour goes over it.
                val still = looks.none { it.moved }
                if (still) drawContent()
                looks.forEachIndexed { i, look ->
                    val box = boxes[i]
                    withTransform({
                        translate(look.shift * em * side, -look.lift * em)
                        if (look.scale != 1f) scale(look.scale, look.scale, box.center)
                    }) {
                        if (look.glow > 0f) alone.getOrNull(i)?.let {
                            drawText(it, accent.copy(alpha = look.glow), Offset(box.left + em * 0.12f, box.top), shadow = androidx.compose.ui.graphics.Shadow(accent, Offset.Zero, em * 0.7f))
                        }
                        if (!still && look.rest > 0f) clipRect(box.left, box.top, box.right, box.bottom) { drawText(l, color = white.copy(alpha = 0.7f * look.rest)) }
                        val w = box.width * look.part
                        if (w > 0f && look.lit > 0f) clipRect(if (rtl[i]) box.right - w else box.left, box.top, if (rtl[i]) box.right else box.left + w, box.bottom) {
                            drawText(l, color = accent.copy(alpha = look.lit))
                        }
                    }
                }
            }
        })
}

/**
 * Where the song is, moving evenly between the player's own reports (four a second at most) while [on]. Weak devices
 * draw it fifteen times a second.
 */
@Composable
private fun evenPosition(on: Boolean): () -> Long {
    if (!on) return { Music.position }
    val at = remember { androidx.compose.runtime.mutableLongStateOf(Music.position) }
    LaunchedEffect(Unit) {
        val gap = if (io.github.sherazi5110.cloudstream.Memory.saver) 64_000_000L else 0L
        val speed = io.github.sherazi5110.cloudstream.Settings.musicSpeed
        var said = -1L; var saidAt = 0L; var drawn = 0L
        while (true) androidx.compose.runtime.withFrameNanos { now ->
            val p = Music.position
            if (p != said) { said = p; saidAt = now }
            if (now - drawn < gap) return@withFrameNanos
            drawn = now
            val next = said + ((now - saidAt) / 1_000_000f * speed).toLong().coerceAtMost(700)
            // A report a little behind what's drawn already: it waits there (a jump back in the song goes there).
            if (next > at.longValue || at.longValue - next > 700) at.longValue = next
        }
    }
    return { at.longValue }
}

/** Settings: a line read from each side with [motion], played twice each time it changes. */
@Composable
internal fun LyricsPreview(motion: LyricsMotion) {
    val clock = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(motion) {
        repeat(2) {
            clock.snapTo(0f)
            clock.animateTo(1f, androidx.compose.animation.core.tween((LyricsMotion.SAMPLE_MS + 900).toInt(), easing = androidx.compose.animation.core.LinearEasing))
        }
    }
    LyricsSample(motion) { (clock.value * (LyricsMotion.SAMPLE_MS + 900)).toLong() }
}

@Composable
internal fun LyricsSample(motion: LyricsMotion, at: () -> Long) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Palette.pane(0.6f), shape).border(1.dp, Color.White.copy(alpha = 0.08f), shape)
        .padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LyricsMotion.SAMPLES.forEach { SungLine(it, sungStyle(20.sp), Palette.accentText, Modifier.fillMaxWidth(), motion, LyricsMotion.SAMPLE_MS, at) }
    }
}

@Composable
private fun sungStyle(size: androidx.compose.ui.unit.TextUnit) = MaterialTheme.typography.titleMedium.copy(fontSize = size, lineHeight = size * 1.35f,
    fontWeight = FontWeight.Bold, textAlign = TextAlign.Start, textDirection = androidx.compose.ui.text.style.TextDirection.Content)

/** What plays after this song, then similar songs (YouTube's suggestions). */
@Composable
private fun UpNext(modifier: Modifier) {
    val next = Music.upNext
    val similar = Music.suggestions.filter { s -> s.url != Music.current?.url && next.none { it.url == s.url } }
    LazyColumn(modifier) {
        item {
            Text("UP NEXT", style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
        }
        // uniqueItems: the same song twice in the queue closed the app (repeated key).
        uniqueItems(next.take(50), key = { "n" + it.url }) { t -> SongRow(t, Music.queue) }
        if (similar.isNotEmpty()) {
            item { Text("Similar songs", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)) }
            uniqueItems(similar.take(30), key = { "s" + it.url }) { t -> SongRow(t, listOf(t) + similar.filter { it.url != t.url }) }
        }
    }
}

/** Phones: a pill above the tabs while a song plays (in Music); tap it for the full-screen player. */
@Composable
fun MiniPlayer(modifier: Modifier = Modifier) {
    val t = Music.current ?: return
    // TVs and tablets have it as a pill in Music's top bar instead.
    if (isTv || isWide || Nav.tab != Tab.MUSIC || MusicUi.playerOpen || MusicUi.menuFor != null || Nav.top is Screen.Player) return
    val shape = RoundedCornerShape(50)
    ActionRow(onClick = { Nav.tab = Tab.MUSIC; MusicUi.playerOpen = true }, modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp).barGlass(shape),
        shape = shape, padding = PaddingValues(start = 6.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), focusScale = 1.01f,
        actions = {
            IconAction(if (Music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play/pause") { Music.toggle() }
            IconAction(Icons.Filled.SkipNext, "Next") { Music.next() }
            IconAction(Icons.Filled.Close, "Stop") { Music.stop() }
        }) {
        RingArt(t, 46.dp)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Music.error ?: if (Music.loading) "Loading…" else t.artist, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1)
        }
    }
}

private fun clock(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }
