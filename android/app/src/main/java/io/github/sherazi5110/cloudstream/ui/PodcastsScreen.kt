package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sherazi5110.cloudstream.PodcastPlayer
import io.github.sherazi5110.cloudstream.Podcasts
import io.github.sherazi5110.cloudstream.SubtitleTranslator
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

/** What the Podcasts tab shows, kept while you move around the app. */
private object PodcastUi {
    var page by mutableStateOf("discover")
    var query by mutableStateOf("")
    var searched by mutableStateOf("")
    var open by mutableStateOf<Podcasts.Show?>(null)
    /** A genre id, "video" (YouTube video podcasts) or null (All). */
    var topic by mutableStateOf<String?>(null)
    var dockTab by mutableStateOf("subtitles")
    /** Phone: the player open on half the screen. */
    var sheet by mutableStateOf(false)
    /** The full player showing only the subtitles, large. */
    var subsFull by mutableStateOf(false)
    var allFeatured by mutableStateOf(false)
}

/**
 * The player docked beside the shows: TVs and tablets. A phone on its side is wide too, but too short for the dock
 * (its controls were cut off): it gets the phone's mini player and half-screen player instead.
 */
private val docked: Boolean
    @Composable get() = isTv || (isWide && androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600)

/** What's chosen or playing, in the theme's colour (it was always red). */
private val Chosen: Color get() = Palette.accent
private val ChosenDim: Color get() = Palette.accent.copy(alpha = 0.18f)
private val ChosenText: Color get() = androidx.compose.ui.graphics.lerp(Palette.accent, Color.White, 0.45f)
private val Line = Color.White.copy(alpha = 0.10f)
private val Surface2: Color get() = if (Palette.isGlass) Palette.ink(0.36f).copy(alpha = 0.90f) else Palette.surfaceHigh

/**
 * Podcasts, from the design: a filter bar (Discover · Following · History, and search), topic chips, Continue
 * listening, Featured shows, YouTube video podcasts and Latest episodes; on tablets and TVs the player dock on the
 * right (Subtitles · Show notes · Queue, the timeline, −15 / Pause / +30, Speed, Trim silence, Sleep); on phones a
 * mini player at the bottom that opens the player on half the screen, the live subtitles on its top half.
 */
@Composable
fun PodcastsScreen() {
    val wide = docked
    // Stop closes the player but left the half-screen player marked open: the first Back then did nothing.
    LaunchedEffect(PodcastPlayer.episode == null) { if (PodcastPlayer.episode == null) PodcastUi.sheet = false }
    val sheetOpen = PodcastUi.sheet && PodcastPlayer.episode != null
    BackHandler(enabled = PodcastUi.open != null || sheetOpen) {
        if (PodcastUi.subsFull) PodcastUi.subsFull = false else if (sheetOpen) PodcastUi.sheet = false else PodcastUi.open = null
    }
    // The page stays under the player (its place, its episodes and the selection survive closing it); the player
    // is a focus overlay, so the remote stays in it.
    Box(Modifier.fillMaxSize()) {
        if (!isWide) PhoneBrowse()
        else if (wide) Box(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp)) { Browse() }
        else Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { Browse() }
            // A phone on its side: the pill at the bottom; tap opens the player on the whole screen (upright: PodcastMini).
            if (isWide && PodcastPlayer.episode != null && !sheetOpen) PodcastPill(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp))
        }
        if (sheetOpen) FocusOverlay("podcast player") { trap -> FullPodcastPlayer(trap) }
    }
}

// ---------------------------------------------------------------- browsing

@Composable
private fun Browse() {
    val wide = isWide
    // Without the dock (phones, also on their side) the page has its own margin.
    val edge = if (docked) 0.dp else 14.dp
    PodcastUi.open?.let { ShowPage(it, edge); return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = edge, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(key = "filters") { FilterBar(wide) }
        item(key = "chips") { TopicChips() }
        val searched = PodcastUi.searched
        when {
            searched.isNotBlank() -> item(key = "search|$searched") { SearchResults(searched) }
            PodcastUi.topic == "video" -> item(key = "video") { VideoPodcasts(null, full = true) }
            // Not keyed by Podcasts.version: the list was rebuilt (and the remote's place lost) at every change.
            PodcastUi.page == "following" -> item(key = "following") { Following() }
            PodcastUi.page == "history" -> item(key = "history") { History() }
            else -> item(key = "discover|${PodcastUi.topic}") { Discover() }
        }
    }
}

/** The upright phone's Podcasts: its title, Podcasts · Music, the page's three lists, and the shows. */
@Composable
private fun PhoneBrowse() {
    val edge = phoneEdge
    PodcastUi.open?.let { ShowPage(it, edge); return }
    var searching by remember { mutableStateOf(PodcastUi.query.isNotEmpty() || PodcastUi.searched.isNotEmpty()) }
    fun leaveSearch() { searching = false; PodcastUi.query = ""; PodcastUi.searched = "" }
    BackHandler(searching && !PodcastUi.sheet) { leaveSearch() }
    PhonePage(listOf(PodcastUi.page, searching), header = {
        if (searching) PhoneSearchRow(PodcastUi.query, { PodcastUi.query = it; if (it.isBlank()) PodcastUi.searched = "" }, "Podcasts and episodes", ::leaveSearch,
            onSearch = { PodcastUi.searched = PodcastUi.query.trim() })
        else {
            PhoneTitle(BarSpot.LISTEN.title) { HeadButton(PhoneIcons.Search, "Search podcasts") { searching = true } }
            PairSegments(BarSpot.LISTEN)
            PhoneChips(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
                listOf("discover" to "For you", "following" to "Following", "history" to "History").forEach { (k, l) -> Chip(l, PodcastUi.page == k, compact = true) { PodcastUi.page = k } }
            }
        }
    }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = edge, end = edge, top = 10.dp, bottom = 20.dp + LocalBottomInset.current), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val searched = PodcastUi.searched
            when {
                searching && searched.isNotBlank() -> item(key = "search|$searched") { SearchResults(searched) }
                searching -> item(key = "hint") { Text("Type a name and press Search.", color = Palette.muted, style = MaterialTheme.typography.bodyLarge) }
                PodcastUi.page == "following" -> item(key = "following") { Following() }
                PodcastUi.page == "history" -> item(key = "history") { History() }
                else -> item(key = "discover") { PhoneDiscover() }
            }
        }
    }
}

/** What you stopped in the middle of, what's up next, then shows to discover by topic. */
@Composable
private fun PhoneDiscover() {
    val going = remember(Podcasts.version, Podcasts.progressVersion) { Podcasts.history().filter { !it.finished && it.position > 30_000 }.take(6) }
    val queue = PodcastPlayer.queue.toList()
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // The one playing is in the player at the bottom already.
        val first = going.firstOrNull { it.episode.guid != PodcastPlayer.episode?.guid }
        first?.let { PhoneResume(it) }
        val rest = going.filter { it !== first }
        if (queue.isNotEmpty()) {
            SecHead("Up next")
            queue.forEach { (s, e) -> EpisodeRow(s, e, showName = true) }
        }
        if (rest.isNotEmpty()) {
            SecHead(if (queue.isEmpty()) "Up next" else "Continue listening")
            rest.forEach { l -> EpisodeRow(l.show, l.episode, showName = true, position = l.position, length = l.duration) }
        }
        SecHead("Discover")
        PhoneChips(Modifier.bleed(phoneEdge)) {
            (listOf<Pair<String?, String>>(null to "All", "video" to "Video podcasts") + Podcasts.genres.map { it.first to it.second }).forEach { (id, name) ->
                Chip(name, PodcastUi.topic == id, compact = true) { PodcastUi.topic = id; PodcastUi.allFeatured = false }
            }
        }
        if (PodcastUi.topic == "video") VideoPodcasts(null, full = true) else androidx.compose.runtime.key(PodcastUi.topic) { DiscoverShows() }
    }
}

/** The episode you stopped in, big: its cover, what it is, Resume and how long is left. */
@Composable
private fun PhoneResume(l: Podcasts.Listen) {
    val shape = RoundedCornerShape(24.dp)
    Column(Modifier.fillMaxWidth().card(shape, focusScale = 1f) { play(l.show, l.episode) }.background(Color(0xFF5A2410), shape).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NetImage(l.episode.image ?: l.show.artwork, Modifier.size(if (smallPhone) 72.dp else 92.dp).clip(RoundedCornerShape(14.dp)))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(l.show.title, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFF3CDBB), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(l.episode.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton("Resume", Icons.Filled.PlayArrow, compact = true) { play(l.show, l.episode) }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                if (l.duration > 0) {
                    Text("${time(l.duration - l.position)} left", style = MaterialTheme.typography.bodySmall, color = Color(0xFFF3CDBB), maxLines = 1)
                    PhoneProgress(l.position.toFloat() / l.duration, Modifier.padding(top = 6.dp), color = Color.White, track = Color.White.copy(alpha = 0.25f))
                }
            }
        }
    }
}

/** What's playing, over the phone's bottom bar; tap it for the whole player. */
@Composable
fun PodcastMini(modifier: Modifier = Modifier) {
    if (isTv || isWide || Nav.tab != Tab.PODCASTS || PodcastUi.sheet) return
    PodcastPill(modifier.fillMaxWidth().padding(horizontal = 12.dp))
}

@Composable
private fun FilterBar(wide: Boolean) {
    val tabs: @Composable () -> Unit = {
        Row(Modifier.then(if (wide) Modifier else Modifier.fillMaxWidth()).clip(RoundedCornerShape(50)).background(Palette.surface).border(1.dp, Line, RoundedCornerShape(50)).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("discover" to "Discover", "following" to "Following", "history" to "History").forEach { (k, l) ->
                val on = PodcastUi.page == k && PodcastUi.searched.isBlank()
                Text(l, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) Color(0xFF14181A) else Palette.muted, maxLines = 1, softWrap = false, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = (if (wide) Modifier else Modifier.weight(l.length + 4f)).clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.Transparent)
                        .card(RoundedCornerShape(50), focusScale = 1.04f) { PodcastUi.page = k; PodcastUi.searched = ""; PodcastUi.query = ""; PodcastUi.open = null }
                        .padding(horizontal = if (wide) 14.dp else 4.dp, vertical = if (wide) 6.dp else 9.dp))
            }
        }
    }
    val search: @Composable (Modifier) -> Unit = { m ->
        Row(m.clip(RoundedCornerShape(50)).background(Palette.surface).border(1.dp, Line, RoundedCornerShape(50)).padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, null, tint = Palette.muted, modifier = Modifier.size(16.dp))
            androidx.compose.foundation.text.BasicTextField(PodcastUi.query, { PodcastUi.query = it; if (it.isBlank()) PodcastUi.searched = "" }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Palette.text),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Chosen),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { PodcastUi.searched = PodcastUi.query.trim(); PodcastUi.open = null }),
                // tvKeyboard: OK on a TV remote opens the keyboard (it didn't open here).
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 9.dp).remoteStop().dpadLeaves().tvKeyboard(),
                decorationBox = { inner -> Box { if (PodcastUi.query.isEmpty()) Text("Search podcasts and episodes…", color = Palette.muted.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); inner() } })
        }
    }
    if (wide) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        tabs(); Spacer(Modifier.weight(1f))
        // Tablets and TVs: what's playing, in a pill beside the search.
        if (PodcastPlayer.episode != null) PodcastPill(Modifier.weight(1f, fill = false))
        search(Modifier.width(if (PodcastPlayer.episode != null) 240.dp else 300.dp))
    } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Side by side over the whole width, each name on one line however narrow the window.
        CappedText { tabs() }
        search(Modifier.fillMaxWidth())
    }
}

@Composable
private fun TopicChips() {
    val topics = listOf<Pair<String?, String>>(null to "All", "video" to "Video podcasts") + Podcasts.genres.map { it.first to it.second }
    // To the screen's edges where the page has a margin of its own.
    val margin = if (docked) 0.dp else 14.dp
    LazyRow(Modifier.bleed(margin), contentPadding = PaddingValues(horizontal = margin), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        items(topics, key = { it.first ?: "all" }) { (id, name) ->
            val on = PodcastUi.topic == id
            Text(name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (on) ChosenText else Palette.muted,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) ChosenDim else Palette.surface)
                    .border(1.dp, if (on) Chosen.copy(alpha = 0.45f) else Line, RoundedCornerShape(50))
                    .card(RoundedCornerShape(50), focusScale = 1.04f) { PodcastUi.topic = id; PodcastUi.searched = ""; PodcastUi.page = "discover"; PodcastUi.open = null }
                    .padding(horizontal = 13.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun SecHead(title: String, link: String? = null, onLink: (() -> Unit)? = null) {
    if (!isWide) return PhoneHeading(title, Modifier.padding(top = 6.dp)) {
        if (link != null) Text(link, style = MaterialTheme.typography.bodyMedium, color = if (onLink != null) Palette.accentText else Palette.muted, maxLines = 1,
            modifier = if (onLink != null) Modifier.card(RoundedCornerShape(50), focusScale = 1f) { onLink() }.padding(horizontal = 8.dp, vertical = 8.dp) else Modifier)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
        if (link != null) Text(link, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Palette.muted,
            modifier = if (onLink != null) Modifier.card(RoundedCornerShape(6.dp)) { onLink() }.padding(4.dp) else Modifier.padding(4.dp))
    }
}

@Composable
private fun Loading() = Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Spinner() }

@Composable
private fun Discover() {
    val going = remember(Podcasts.version, Podcasts.progressVersion) { Podcasts.history().filter { !it.finished && it.position > 30_000 }.take(4) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (going.isNotEmpty() && PodcastUi.topic == null) {
            SecHead("Continue listening", "In progress (${going.size})")
            Grid(going, 2) { ResumeCard(it) }
        }
        DiscoverShows()
    }
}

/** The shows of the chosen topic, suggestions, video podcasts and the latest episodes. */
@Composable
private fun DiscoverShows() {
    val topic = PodcastUi.topic
    val featured by produceState<List<Podcasts.Show>?>(null, topic) { value = runCatching { Podcasts.top(topic, 40) }.getOrDefault(emptyList()) }
    val forYou by produceState<List<Pair<String, List<Podcasts.Show>>>>(emptyList(), Podcasts.version, topic) {
        value = if (topic != null) emptyList() else runCatching { Podcasts.recommendations() }.getOrDefault(emptyList())
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val f = featured
        SecHead(if (topic == null) "Featured shows" else (Podcasts.genres.firstOrNull { it.first == topic }?.second ?: "Shows"),
            if (f != null && f.size > 8) (if (PodcastUi.allFeatured) "Show less" else "Browse all") else null) { PodcastUi.allFeatured = !PodcastUi.allFeatured }
        if (f == null) Loading() else Grid(if (PodcastUi.allFeatured) f else f.take(if (columns > 2) 8 else 6), columns) { ShowCard(it) }
        forYou.forEach { (title, shows) -> SecHead(title); Grid(shows.take(4), columns) { ShowCard(it) } }
        if (topic == null) VideoPodcasts(null, full = false)
        // Latest episodes: from the shows you follow, else from the featured ones.
        val sources = remember(Podcasts.version, f) { Podcasts.subscriptions().ifEmpty { f.orEmpty().take(6) } }
        LatestEpisodes(sources)
    }
}

@Composable
private fun LatestEpisodes(shows: List<Podcasts.Show>) {
    if (shows.isEmpty()) return
    val latest by produceState<List<Pair<Podcasts.Show, Podcasts.Episode>>?>(null, shows) {
        value = kotlinx.coroutines.coroutineScope {
            shows.take(12).map { s -> async { runCatching { Podcasts.episodes(s).take(2).map { s to it } }.getOrDefault(emptyList()) } }.awaitAll()
        }.flatten().sortedByDescending { it.second.date }.take(20)
    }
    val l = latest
    SecHead("Latest episodes", l?.let { "${it.size} episodes" })
    if (l == null) Loading() else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { l.forEach { (s, e) -> EpisodeRow(s, e, showName = true) } }
}

/** YouTube's video podcasts (full episodes, not clips), for a search or in general; they open in the YouTube player. */
@Composable
private fun VideoPodcasts(term: String?, full: Boolean) {
    val q = (term?.let { "$it podcast" } ?: "podcast full episode")
    val videos by produceState<List<io.github.sherazi5110.cloudstream.yt.Yt.Item>?>(null, q) {
        value = runCatching {
            kotlinx.coroutines.withTimeoutOrNull(20_000) { io.github.sherazi5110.cloudstream.yt.Yt.search(q).first { it.isNotEmpty() } }.orEmpty()
                .flatMap { it.items }.filter { it.isVideo && !it.shorts && (it.durationMs == 0L || it.durationMs > 15 * 60_000) }.distinctBy { it.videoId }
        }.getOrDefault(emptyList())
    }
    val v = videos
    if (v != null && v.isEmpty()) { if (full) EmptyState("No video podcasts found", "YouTube sent nothing for this."); return }
    SecHead(if (term == null) "Video podcasts on YouTube" else "On YouTube")
    if (v == null) Loading() else Grid(if (full) v else v.take(4), columns) { VideoCard(it) }
}

@Composable
private fun SearchResults(term: String) {
    val results by produceState<List<Podcasts.Show>?>(null, term) { value = runCatching { Podcasts.search(term) }.getOrDefault(emptyList()) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val r = results
        SecHead("Podcasts", r?.let { "${it.size} found" })
        when {
            r == null -> Loading()
            r.isEmpty() -> Text("No podcasts with that name. Try another word.", color = Palette.muted)
            else -> Grid(r, columns) { ShowCard(it) }
        }
        VideoPodcasts(term, full = false)
    }
}

@Composable
private fun Following() {
    val subs = remember(Podcasts.version) { Podcasts.subscriptions() }
    if (subs.isEmpty()) { EmptyState("You don't follow any podcasts yet", "Open a podcast and tap Follow: its new episodes show here."); return }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SecHead("Following", "${subs.size} shows")
        Grid(subs, columns) { ShowCard(it) }
        LatestEpisodes(subs)
    }
}

@Composable
private fun History() {
    val list = remember(Podcasts.version) { Podcasts.history() }
    if (list.isEmpty()) { EmptyState("Nothing listened to yet", "Episodes you play show here, with where you stopped."); return }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SecHead("History", "Clear") { Confirm.ask("Clear listening history?", "Where you stopped in each episode is forgotten too.", "Clear") { Podcasts.clearHistory() } }
        list.forEach { l -> EpisodeRow(l.show, l.episode, showName = true) }
    }
}

/** Covers in a row: four on tablets and TVs, two on a phone. */
private val columns: Int @Composable get() = if (isWide || !Palette.phone) 4 else 2

@Composable
private fun <T> Grid(items: List<T>, columns: Int, cell: @Composable (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
        items.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                row.forEach { Box(Modifier.weight(1f)) { cell(it) } }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---------------------------------------------------------------- cards and rows

@Composable
private fun ShowCard(s: Podcasts.Show) {
    if (!isWide) return Column(Modifier.fillMaxWidth().card(RoundedCornerShape(16.dp), focusScale = 1.02f) { PodcastUi.open = s }.padding(bottom = 4.dp)) {
        NetImage(s.artwork, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)))
        Text(s.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp, start = 2.dp))
        Text(s.author.ifBlank { s.genre.orEmpty() }, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 2.dp))
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.surface).border(1.dp, Line, RoundedCornerShape(14.dp))
        .card(RoundedCornerShape(14.dp)) { PodcastUi.open = s }.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(10.dp))) {
            NetImage(s.artwork, Modifier.fillMaxSize())
            Badge("AUDIO", Modifier.padding(8.dp))
        }
        Column {
            Text(s.title, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(s.author.takeIf { it.isNotBlank() }, s.genre).joinToString(" · "), fontSize = 11.sp, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun VideoCard(v: io.github.sherazi5110.cloudstream.yt.Yt.Item) {
    if (!isWide) return Column(Modifier.fillMaxWidth().card(RoundedCornerShape(14.dp), focusScale = 1.02f) { PodcastPlayer.pause(); Nav.open(Screen.YtWatch(v)) }.padding(bottom = 4.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp))) {
            NetImage(v.thumbnail, Modifier.fillMaxSize())
            if (v.durationMs > 0) Text(time(v.durationMs), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
        }
        Text(v.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp, start = 2.dp))
        Text(v.subtitle.substringBefore('•').trim(), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 2.dp))
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.surface).border(1.dp, Line, RoundedCornerShape(14.dp))
        .card(RoundedCornerShape(14.dp)) { PodcastPlayer.pause(); Nav.open(Screen.YtWatch(v)) }.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))) {
            NetImage(v.thumbnail, Modifier.fillMaxSize())
            Badge("VIDEO + AUDIO", Modifier.padding(8.dp))
            if (v.durationMs > 0) Text(time(v.durationMs), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
        }
        Column {
            Text(v.title, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(v.subtitle.substringBefore('•').trim(), fontSize = 11.sp, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier = Modifier) = Text(text, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp,
    color = Color.White, modifier = modifier.background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(5.dp)).border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(5.dp))
        .padding(horizontal = 6.dp, vertical = 2.dp))

@Composable
private fun ResumeCard(l: Podcasts.Listen) {
    val active = PodcastPlayer.episode?.guid == l.episode.guid
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (active) Surface2 else Palette.surface)
        .border(1.dp, if (active) Chosen.copy(alpha = 0.5f) else Line, RoundedCornerShape(14.dp))
        .card(RoundedCornerShape(14.dp), focusScale = 1.02f) { play(l.show, l.episode) }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        NetImage(l.episode.image ?: l.show.artwork, Modifier.size(54.dp).clip(RoundedCornerShape(11.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(l.show.title.uppercase(), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = ChosenText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(l.episode.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).height(3.5.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f))) {
                    if (l.duration > 0) Box(Modifier.fillMaxWidth((l.position.toFloat() / l.duration).coerceIn(0f, 1f)).fillMaxHeight().background(Chosen))
                }
                if (l.duration > 0) Text("${time(l.duration - l.position)} left", fontSize = 11.sp, color = Palette.muted)
            }
        }
    }
}

private fun play(s: Podcasts.Show, e: Podcasts.Episode) {
    if (PodcastPlayer.episode?.guid == e.guid) PodcastPlayer.toggle() else PodcastPlayer.play(s, e)
}

@Composable
private fun EpisodeRow(s: Podcasts.Show, e: Podcasts.Episode, showName: Boolean, /** Where you stopped, and the episode's length. */ position: Long = 0, length: Long = 0) {
    val current = PodcastPlayer.episode?.guid == e.guid
    val queued = PodcastPlayer.queue.any { it.second.guid == e.guid }
    if (!isWide) return Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).card(RoundedCornerShape(14.dp), focusScale = 1f) { play(s, e) }, verticalAlignment = Alignment.CenterVertically) {
            NetImage(e.image ?: s.artwork, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(e.title, style = MaterialTheme.typography.titleSmall, color = if (current) Palette.accentText else Palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val date = if (e.date > 0) java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(e.date)) else null
                val left = if (length > position && position > 0) "${time(length - position)} left" else if (e.durationSec > 0) time(e.durationSec * 1000) else null
                Text(listOfNotNull(if (showName) s.title else date, left ?: date.takeIf { showName }).joinToString(" · "), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                if (length > 0 && position > 0) PhoneProgress(position.toFloat() / length, Modifier.padding(top = 7.dp))
            }
        }
        IconAction(if (queued) Icons.Filled.Check else PhoneIcons.Plus, if (queued) "Remove from Up next" else "Play next", tint = if (queued) Palette.accentText else Palette.muted) {
            if (queued) PodcastPlayer.dequeue(e) else { PodcastPlayer.enqueue(s, e); io.github.sherazi5110.cloudstream.App.toast("Added to Up next") } }
        IconAction(if (current && PodcastPlayer.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (current && PodcastPlayer.playing) "Pause" else "Play", tint = Palette.text) { play(s, e) }
    }
    // The episode and its buttons side by side (ActionRow): the remote's ▶ reaches Save and Play (inside the row's own
    // selection it couldn't).
    ActionRow(onClick = { play(s, e) }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
        .border(1.dp, if (current) Chosen.copy(alpha = 0.5f) else Line, RoundedCornerShape(13.dp)),
        shape = RoundedCornerShape(13.dp), background = if (current) Surface2 else Palette.surface, focusScale = 1.01f,
        padding = PaddingValues(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        actions = {
            SmallPill(if (queued) "Saved" else "Save", false) { if (queued) PodcastPlayer.dequeue(e) else { PodcastPlayer.enqueue(s, e); io.github.sherazi5110.cloudstream.App.toast("Saved to Queue") } }
            Spacer(Modifier.width(8.dp))
            SmallPill(if (current && PodcastPlayer.playing) "Pause" else "Play", true) { play(s, e) }
            Spacer(Modifier.width(8.dp))
        }) {
        NetImage(e.image ?: s.artwork, Modifier.size(44.dp).clip(RoundedCornerShape(11.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
            val date = if (e.date > 0) java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(e.date)) else null
            Text(listOfNotNull(if (showName) s.title else null, date, "AUDIO").joinToString(" • "), fontSize = 11.sp, color = Palette.muted, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(e.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (e.durationSec > 0) Text(time(e.durationSec * 1000), fontSize = 11.sp, color = Palette.muted)
    }
}

@Composable
private fun SmallPill(text: String, primary: Boolean, onClick: () -> Unit) = Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
    color = if (primary) Palette.onAccent else Palette.text, modifier = Modifier.clip(RoundedCornerShape(50)).background(if (primary) Chosen else Surface2)
        .border(1.dp, if (primary) Chosen else Line, RoundedCornerShape(50)).card(RoundedCornerShape(50), focusScale = 1.06f) { onClick() }
        .padding(horizontal = 10.dp, vertical = 5.dp))

@Composable
private fun ShowPage(s: Podcasts.Show, edge: androidx.compose.ui.unit.Dp) {
    val following = remember(Podcasts.version, s.id) { Podcasts.subscribed(s) }
    val episodes by produceState<List<Podcasts.Episode>?>(null, s.id) { value = runCatching { Podcasts.episodes(s) }.getOrDefault(emptyList()) }
    var shown by remember(s.id) { mutableStateOf(40) }
    val phone = !isWide
    LazyColumn(Modifier.fillMaxSize().then(if (phone) Modifier.topSafe() else Modifier), contentPadding = PaddingValues(start = edge, end = edge, top = 4.dp, bottom = 4.dp + LocalBottomInset.current),
        verticalArrangement = Arrangement.spacedBy(if (phone) 14.dp else 8.dp)) {
        item {
            if (phone) Row(Modifier.bleed(edge - 8.dp).fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { PhoneBack { PodcastUi.open = null } }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Text("‹ Podcasts", color = Palette.muted, fontWeight = FontWeight.SemiBold, modifier = Modifier.card(RoundedCornerShape(8.dp)) { PodcastUi.open = null }.padding(6.dp))
                // Tablets and TVs: what's playing stays at hand on a show's page too.
                if (docked && PodcastPlayer.episode != null) { Spacer(Modifier.weight(1f)); PodcastPill() }
            }
            Row(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(18.dp))
                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.lerp(Palette.pane(0.9f), Palette.accent, 0.22f), Palette.pane(0.92f))))
                .border(1.dp, Line, RoundedCornerShape(18.dp)).padding(16.dp)) {
                NetImage(s.artwork, Modifier.size(if (isWide) 170.dp else 110.dp).clip(RoundedCornerShape(14.dp)))
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    Text((s.genre ?: "Podcast").uppercase(), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = ChosenText)
                    Text(s.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(s.author, color = Palette.muted, modifier = Modifier.padding(top = 2.dp))
                    Spacer(Modifier.height(12.dp))
                    PillButton(if (following) "Following" else "Follow", if (following) Icons.Filled.Check else null, primary = !following, compact = true) { Podcasts.toggleSubscription(s) }
                }
            }
            if (episodes != null) Podcasts.description(s)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.muted, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp))
            }
            Spacer(Modifier.height(6.dp))
            SecHead("Episodes", episodes?.let { "${it.size} episodes" })
        }
        when (val e = episodes) {
            null -> item { Loading() }
            else -> {
                if (e.isEmpty()) item { Text("This podcast's feed has no episodes to play.", color = Palette.muted) }
                // A feed can repeat an episode's guid: unique keys, or the list closes the app.
                uniqueItems(e.take(shown), key = { it.guid }) { ep -> EpisodeRow(s, ep, showName = false) }
                if (e.size > shown) item { PillButton("More episodes", null, primary = false, compact = true) { shown += 40 } }
            }
        }
    }
}

private fun time(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

// ---------------------------------------------------------------- the player


@Composable
private fun DockTabs() {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.35f)).border(1.dp, Line, RoundedCornerShape(10.dp)).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        listOf("subtitles" to "Subtitles", "notes" to if (isWide) "Show notes" else "Notes", "queue" to "Queue" + PodcastPlayer.queue.size.takeIf { it > 0 }?.let { " ($it)" }.orEmpty()).forEach { (k, l) ->
            val on = PodcastUi.dockTab == k
            Text(l, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = if (on) Color.White else Palette.muted, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(7.dp)).background(if (on) Surface2 else Color.Transparent)
                    .card(RoundedCornerShape(7.dp), focusScale = 1.03f) { PodcastUi.dockTab = k }.padding(vertical = 6.dp))
        }
    }
}



/** The timeline, −15 / Pause / +30, and Speed · Trim silence · Sleep. */
@Composable
private fun Controls(compact: Boolean = false) {
    val dur = PodcastPlayer.duration
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // The same thin timeline as the YouTube player (tap or drag).
        YtSeekBar(PodcastPlayer.position, dur, Modifier.fillMaxWidth(), height = 5) { PodcastPlayer.seekTo(it) }
        Row {
            Text(time(PodcastPlayer.position), fontSize = 11.sp, color = Palette.muted)
            Spacer(Modifier.weight(1f))
            Text(if (dur > 0) time(dur) else "", fontSize = 11.sp, color = Palette.muted)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 18.dp else 28.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        CtrlPill("−15s") { PodcastPlayer.skip(-15_000) }
        val playFocus = LocalPlayFocus.current
        Box(Modifier.size(if (compact) 60.dp else 64.dp).then(if (playFocus != null) Modifier.focusRequester(playFocus) else Modifier).card(CircleShape) { PodcastPlayer.toggle() }.background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
            if (PodcastPlayer.loading) Spinner(Modifier.size(26.dp))
            else Icon(if (PodcastPlayer.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (PodcastPlayer.playing) "Pause" else "Play",
                tint = Color.Black, modifier = Modifier.size(34.dp))
        }
        CtrlPill("+30s") { PodcastPlayer.skip(30_000) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        UtilBtn(if (compact) "${PodcastPlayer.speed}x" else "Speed: ${PodcastPlayer.speed}x", false, Modifier.weight(1f)) {
            val list = listOf(1f, 1.2f, 1.5f, 1.8f, 2f, 0.8f)
            PodcastPlayer.setRate(list[(list.indexOf(PodcastPlayer.speed) + 1) % list.size])
        }
        UtilBtn(if (compact) "Trim" else "Trim silence", PodcastPlayer.trimSilence, Modifier.weight(1f)) { PodcastPlayer.trimSilence(!PodcastPlayer.trimSilence) }
        val sleep = PodcastPlayer.sleepAt
        val sleepText = when { sleep == 0L -> "Off"; sleep < 0 -> "End"; else -> "${((sleep - System.currentTimeMillis()) / 60_000 + 1)}m" }
        UtilBtn(if (compact) (if (sleep == 0L) "Sleep" else "Sleep $sleepText") else "Sleep: $sleepText",
            sleep != 0L, Modifier.weight(1f)) { PodcastPlayer.cycleSleep() }
        // Phones: CC on the same line (its own line didn't fit on half the screen).
        if (compact) SubtitleChooser()
    }
    if (!compact) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { SubtitleChooser() }
    PodcastPlayer.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
}

@Composable
private fun CtrlPill(text: String, onClick: () -> Unit) = Text(text, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Palette.text,
    modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(Surface2).border(1.dp, Line, RoundedCornerShape(9.dp))
        .card(RoundedCornerShape(9.dp)) { onClick() }.padding(horizontal = 11.dp, vertical = 7.dp))

@Composable
private fun UtilBtn(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
    color = if (on) ChosenText else Palette.muted, textAlign = TextAlign.Center, maxLines = 1,
    modifier = modifier.clip(RoundedCornerShape(8.dp)).background(if (on) ChosenDim else Color.White.copy(alpha = 0.04f))
        .border(1.dp, if (on) Chosen.copy(alpha = 0.45f) else Line, RoundedCornerShape(8.dp)).card(RoundedCornerShape(8.dp), focusScale = 1.03f) { onClick() }
        .padding(horizontal = 8.dp, vertical = 6.dp))

@Composable
private fun NotesPane() {
    val e = PodcastPlayer.episode ?: return
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Text("Episode summary", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(e.description.ifBlank { "This episode has no notes." }, fontSize = 12.sp, lineHeight = 18.sp, color = Palette.muted, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun QueuePane(modifier: Modifier) {
    val q = PodcastPlayer.queue
    if (q.isEmpty()) { Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Tap Save on an episode to play it next.", color = Palette.muted, textAlign = TextAlign.Center) }; return }
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        items(q, key = { it.second.guid }) { (s, e) ->
            // Side by side (ActionRow), so the remote reaches Remove.
            ActionRow(onClick = { PodcastPlayer.play(s, e) }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)),
                background = Color.White.copy(alpha = 0.03f), padding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                actions = { IconAction(Icons.Filled.Close, "Remove ${e.title}") { PodcastPlayer.dequeue(e) } }) {
                Text(e.title, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (e.durationSec > 0) Text(time(e.durationSec * 1000), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ChosenText, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}



/** CC: live subtitles off, as spoken, or translated into a language. */
@Composable
private fun SubtitleChooser() {
    var menu by remember { mutableStateOf(false) }
    Box {
        Chip(if (!PodcastPlayer.subtitlesOn) "CC" else PodcastPlayer.subtitleLanguage?.let { SubtitleTranslator.languageName(it) } ?: "CC", PodcastPlayer.subtitlesOn,
            icon = Icons.Filled.ClosedCaption, compact = true) { menu = true }
        DropdownMenu(menu, { menu = false }, Modifier.size(width = 240.dp, height = 420.dp)) {
            DropdownMenuItem(text = { Text("Off") }, onClick = { PodcastPlayer.setSubtitles(false); menu = false })
            DropdownMenuItem(text = { Text("As spoken") }, onClick = { PodcastPlayer.setSubtitles(true, null); menu = false })
            SubtitleTranslator.languages.forEach { (code, name) ->
                DropdownMenuItem(text = { Text("Translate: $name") }, onClick = { PodcastPlayer.setSubtitles(true, code); menu = false })
            }
        }
    }
}

/** The live subtitles: the current line large and bright, earlier ones above it fading, kept in view as they come. */
@Composable
private fun LiveSubtitles() {
    if (!PodcastPlayer.subtitlesOn) androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        // Little room (a phone's half screen): one line and the button.
        if (maxHeight < 170.dp) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Live subtitles: what's said, as it's said (your own AI key).", style = MaterialTheme.typography.bodySmall, color = Palette.muted,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                PillButton("Turn on CC", Icons.Filled.ClosedCaption, compact = true) { PodcastPlayer.setSubtitles(true, null) }
            }
            return@BoxWithConstraints
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.ClosedCaption, null, tint = Palette.muted, modifier = Modifier.size(40.dp))
            Text("Live subtitles", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            Text("Turn on CC to see what's said as it's said, in its own language or translated. Uses your own AI key (Settings → Metadata & integrations).",
                style = MaterialTheme.typography.bodySmall, color = Palette.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            PillButton("Turn on", Icons.Filled.ClosedCaption, compact = true) { PodcastPlayer.setSubtitles(true, null) }
        }
    }
    if (!PodcastPlayer.subtitlesOn) return
    val cues = PodcastPlayer.cues
    val now = PodcastPlayer.cueAt(PodcastPlayer.position)
    if (now < 0) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(PodcastPlayer.subtitleStatus ?: if (cues.isEmpty()) "Listening…" else "…", color = Palette.muted, textAlign = TextAlign.Center,
                modifier = Modifier.padding(16.dp))
        }
        return
    }
    val list = rememberLazyListState()
    // While the remote is on a line, the list stays put.
    var inList by remember { mutableStateOf(false) }
    LaunchedEffect(now) { if (!inList) runCatching { list.animateScrollToItem((now - 2).coerceAtLeast(0)) } }
    // Two lines can start at the same moment: their keys repeated and closed the app.
    val keys = remember(cues) { uniqueKeys(cues) { it.start } }
    LazyColumn(Modifier.fillMaxSize().onFocusChanged { inList = it.hasFocus }, state = list, verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
        items(cues.size, key = { keys[it] }) { i ->
            val distance = i - now
            Text(cues[i].text, fontSize = if (i == now) 24.sp else 18.sp, fontWeight = if (i == now) FontWeight.Bold else FontWeight.Medium,
                color = Color.White.copy(alpha = when { i == now -> 1f; distance < 0 -> (0.55f + distance * 0.12f).coerceAtLeast(0.2f); else -> 0.3f }),
                modifier = Modifier.fillMaxWidth().card(RoundedCornerShape(8.dp), focusScale = 1f) { PodcastPlayer.seekTo(cues[i].start) }.padding(4.dp))
        }
    }
}

/** The podcast player opened full screen (as the music player): tablets, TVs and phones. */
internal val podcastPlayerOpen: Boolean get() = PodcastUi.sheet && PodcastPlayer.episode != null

/** What's playing, as a pill: at the top beside the filters on tablets and TVs, at the bottom on phones. */
@Composable
private fun PodcastPill(modifier: Modifier = Modifier) {
    val e = PodcastPlayer.episode ?: return
    val left = (PodcastPlayer.duration - PodcastPlayer.position).takeIf { PodcastPlayer.duration > 0 }?.let { "${time(it)} left" }
    PlayerPill(e.image ?: PodcastPlayer.show?.artwork, e.title, listOfNotNull(PodcastPlayer.show?.title, left).joinToString(" • "),
        if (PodcastPlayer.duration > 0) PodcastPlayer.position.toFloat() / PodcastPlayer.duration else 0f, PodcastPlayer.playing,
        onOpen = { PodcastUi.sheet = true }, onToggle = { PodcastPlayer.toggle() }, onClose = { PodcastPlayer.close() }, modifier = modifier,
        extra = { IconAction(Icons.Filled.Forward30, "Forward 30 seconds") { PodcastPlayer.skip(30_000) } }, maxWidth = if (docked) 400.dp else 600.dp)
}

/**
 * The player on the whole screen, as the music player: the cover, the show and the episode, the timeline and
 * controls, and Subtitles · Show notes · Queue. The subtitles can fill the screen too.
 */
@Composable
private fun FullPodcastPlayer(modifier: Modifier = Modifier) {
    val e = PodcastPlayer.episode ?: return
    val s = PodcastPlayer.show
    val wide = docked
    val playFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    // The player takes the remote's selection when it opens, on Play/Pause (only then: not when subtitles go full screen).
    LaunchedEffect(Unit) { if (isTv) { kotlinx.coroutines.delay(120); runCatching { playFocus.requestFocus() } } }
    androidx.compose.runtime.CompositionLocalProvider(LocalPlayFocus provides playFocus) {
    Box(modifier.fillMaxSize().coverBackground()
        // Taps on empty parts don't reach the page under it.
        .pointerInput(Unit) { detectTapGestures { } }.topSafe().sideSafe()) {
        Column(Modifier.fillMaxSize().padding(horizontal = if (wide) 40.dp else 16.dp).padding(top = 12.dp, bottom = 12.dp + LocalBottomInset.current)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RoundButton(Icons.Filled.KeyboardArrowDown, "Close player", size = 44.dp) { PodcastUi.sheet = false; PodcastUi.subsFull = false }
                Text(if (PodcastUi.subsFull) "SUBTITLES" else "NOW PLAYING", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp, color = Palette.text.copy(alpha = 0.8f), modifier = Modifier.padding(start = 14.dp).weight(1f))
                RoundButton(if (PodcastUi.subsFull) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, "Full-screen subtitles", size = 44.dp,
                    selected = PodcastUi.subsFull) { PodcastUi.subsFull = !PodcastUi.subsFull; if (PodcastUi.subsFull) PodcastUi.dockTab = "subtitles" }
            }
            Spacer(Modifier.height(10.dp))
            if (PodcastUi.subsFull) {
                Box(Modifier.weight(1f).fillMaxWidth()) { LiveSubtitles() }
                Controls(compact = !wide)
            } else if (wide) Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(0.4f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    NetImage(e.image ?: s?.artwork, Modifier.fillMaxWidth(0.82f).aspectRatio(1f).shadow(22.dp, RoundedCornerShape(22.dp)).clip(RoundedCornerShape(22.dp)))
                }
                Column(Modifier.weight(0.6f).fillMaxHeight().padding(start = 20.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EpisodeHeading(centered = false)
                    Controls()
                    DockTabs()
                    Box(Modifier.weight(1f).fillMaxWidth()) { PlayerPane() }
                }
            } else Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                NetImage(e.image ?: s?.artwork, Modifier.padding(vertical = 8.dp).fillMaxWidth(0.72f).widthIn(max = 340.dp).aspectRatio(1f)
                    .shadow(18.dp, RoundedCornerShape(20.dp)).clip(RoundedCornerShape(20.dp)))
                EpisodeHeading(centered = true)
                Controls(compact = true)
                DockTabs()
                Box(Modifier.fillMaxWidth().height(320.dp)) { PlayerPane() }
            }
        }
    }
    }
}

/** The full player's Play/Pause, which takes the remote's selection when the player opens. */
private val LocalPlayFocus = androidx.compose.runtime.compositionLocalOf<androidx.compose.ui.focus.FocusRequester?> { null }

@Composable
private fun PlayerPane() = when (PodcastUi.dockTab) {
    "notes" -> NotesPane()
    "queue" -> QueuePane(Modifier.fillMaxSize())
    else -> LiveSubtitles()
}

@Composable
private fun EpisodeHeading(centered: Boolean) {
    val e = PodcastPlayer.episode ?: return
    val s = PodcastPlayer.show
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Column(Modifier.fillMaxWidth()) {
        Text((s?.title ?: "Podcast").uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp,
            color = Palette.accentText, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align, modifier = Modifier.fillMaxWidth())
        Text(e.title, style = if (docked) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            color = Palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = align, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        Text(listOfNotNull(s?.author?.takeIf { it.isNotBlank() }, e.durationSec.takeIf { it > 0 }?.let { time(it * 1000) }).joinToString(" • "),
            style = MaterialTheme.typography.bodyMedium, color = Palette.muted, maxLines = 1, textAlign = align, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
    }
}

/** Screenshot tests: the player open, or the pill. */
internal fun podcastForTests(open: Boolean) { PodcastUi.sheet = open }
