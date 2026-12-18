package io.github.sherazi5110.cloudstream.ui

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
import androidx.compose.foundation.layout.statusBarsPadding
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
    var allFeatured by mutableStateOf(false)
}

/**
 * The player docked beside the shows: TVs and tablets. A phone on its side is wide too, but too short for the dock
 * (its controls were cut off): it gets the phone's mini player and half-screen player instead.
 */
private val docked: Boolean
    @Composable get() = isTv || (isWide && androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600)

private val Red = Color(0xFFF23535)
private val RedDim = Color(0x2EF23535)
private val Line = Color.White.copy(alpha = 0.10f)
private val Surface2 = Color(0xE6241B28)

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
    val sheetOpen = PodcastUi.sheet && PodcastPlayer.episode != null && !wide
    BackHandler(enabled = PodcastUi.open != null || sheetOpen) { if (sheetOpen) PodcastUi.sheet = false else PodcastUi.open = null }
    if (wide) Row(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight()) { Browse() }
        Dock(Modifier.width(if (isTv) 380.dp else 345.dp).fillMaxHeight())
    } else androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        // The player open: a little more than half the screen, so its subtitles have room above the controls
        // (in a short window, two thirds).
        val short = maxHeight < 640.dp
        val open = PodcastPlayer.episode != null && PodcastUi.sheet
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(if (!open) 1f else if (short) 1f else 0.8f)) { Browse() }
            if (PodcastPlayer.episode != null) {
                if (PodcastUi.sheet) PhonePlayer(Modifier.weight(if (short) 2f else 1.2f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp))
                else MiniPlayer()
            }
        }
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

@Composable
private fun FilterBar(wide: Boolean) {
    val tabs: @Composable () -> Unit = {
        Row(Modifier.clip(RoundedCornerShape(50)).background(Palette.surface).border(1.dp, Line, RoundedCornerShape(50)).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("discover" to "Discover", "following" to "Following", "history" to "History").forEach { (k, l) ->
                val on = PodcastUi.page == k && PodcastUi.searched.isBlank()
                Text(l, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) Color(0xFF110B13) else Palette.muted, maxLines = 1, softWrap = false,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.Transparent)
                        .card(RoundedCornerShape(50), focusScale = 1.04f) { PodcastUi.page = k; PodcastUi.searched = ""; PodcastUi.query = ""; PodcastUi.open = null }
                        .padding(horizontal = 14.dp, vertical = 6.dp))
            }
        }
    }
    val search: @Composable (Modifier) -> Unit = { m ->
        Row(m.clip(RoundedCornerShape(50)).background(Palette.surface).border(1.dp, Line, RoundedCornerShape(50)).padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, null, tint = Palette.muted, modifier = Modifier.size(16.dp))
            androidx.compose.foundation.text.BasicTextField(PodcastUi.query, { PodcastUi.query = it; if (it.isBlank()) PodcastUi.searched = "" }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Palette.text),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Red),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { PodcastUi.searched = PodcastUi.query.trim(); PodcastUi.open = null }),
                // tvKeyboard: OK on a TV remote opens the keyboard (it didn't open here).
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 9.dp).remoteStop().dpadLeaves().tvKeyboard(),
                decorationBox = { inner -> Box { if (PodcastUi.query.isEmpty()) Text("Search podcasts and episodes…", color = Palette.muted.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); inner() } })
        }
    }
    if (wide) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        tabs(); Spacer(Modifier.weight(1f)); search(Modifier.width(300.dp))
    } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // A narrow window: the tabs scroll sideways instead of breaking a word over two lines.
        Box(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState())) { tabs() }
        search(Modifier.fillMaxWidth())
    }
}

@Composable
private fun TopicChips() {
    val topics = listOf<Pair<String?, String>>(null to "All", "video" to "Video podcasts") + Podcasts.genres.map { it.first to it.second }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        items(topics, key = { it.first ?: "all" }) { (id, name) ->
            val on = PodcastUi.topic == id
            Text(name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (on) Color(0xFFFF9A9A) else Palette.muted,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) RedDim else Palette.surface)
                    .border(1.dp, if (on) Red.copy(alpha = 0.45f) else Line, RoundedCornerShape(50))
                    .card(RoundedCornerShape(50), focusScale = 1.04f) { PodcastUi.topic = id; PodcastUi.searched = ""; PodcastUi.page = "discover"; PodcastUi.open = null }
                    .padding(horizontal = 13.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun SecHead(title: String, link: String? = null, onLink: (() -> Unit)? = null) {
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
    val topic = PodcastUi.topic
    val going = remember(Podcasts.version, Podcasts.progressVersion) { Podcasts.history().filter { !it.finished && it.position > 30_000 }.take(4) }
    val featured by produceState<List<Podcasts.Show>?>(null, topic) { value = runCatching { Podcasts.top(topic, 40) }.getOrDefault(emptyList()) }
    val forYou by produceState<List<Pair<String, List<Podcasts.Show>>>>(emptyList(), Podcasts.version, topic) {
        value = if (topic != null) emptyList() else runCatching { Podcasts.recommendations() }.getOrDefault(emptyList())
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (going.isNotEmpty() && topic == null) {
            SecHead("Continue listening", "In progress (${going.size})")
            Grid(going, if (isWide) 2 else 1) { ResumeCard(it) }
        }
        val f = featured
        SecHead(if (topic == null) "Featured shows" else (Podcasts.genres.firstOrNull { it.first == topic }?.second ?: "Shows"),
            if (f != null && f.size > 8) (if (PodcastUi.allFeatured) "Show less" else "Browse all") else null) { PodcastUi.allFeatured = !PodcastUi.allFeatured }
        if (f == null) Loading() else Grid(if (PodcastUi.allFeatured) f else f.take(if (isWide) 8 else 6), if (isWide) 4 else 2) { ShowCard(it) }
        forYou.forEach { (title, shows) -> SecHead(title); Grid(shows.take(if (isWide) 4 else 4), if (isWide) 4 else 2) { ShowCard(it) } }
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
    if (v == null) Loading() else Grid(if (full) v else v.take(if (isWide) 4 else 4), if (isWide) 4 else 2) { VideoCard(it) }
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
            else -> Grid(r, if (isWide) 4 else 2) { ShowCard(it) }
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
        Grid(subs, if (isWide) 4 else 2) { ShowCard(it) }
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
    color = Color.White, modifier = modifier.background(Color(0xC70A070C), RoundedCornerShape(5.dp)).border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(5.dp))
        .padding(horizontal = 6.dp, vertical = 2.dp))

@Composable
private fun ResumeCard(l: Podcasts.Listen) {
    val active = PodcastPlayer.episode?.guid == l.episode.guid
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (active) Surface2 else Palette.surface)
        .border(1.dp, if (active) Red.copy(alpha = 0.5f) else Line, RoundedCornerShape(14.dp))
        .card(RoundedCornerShape(14.dp), focusScale = 1.02f) { play(l.show, l.episode) }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        NetImage(l.episode.image ?: l.show.artwork, Modifier.size(54.dp).clip(RoundedCornerShape(11.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(l.show.title.uppercase(), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF8E8E), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(l.episode.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).height(3.5.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f))) {
                    if (l.duration > 0) Box(Modifier.fillMaxWidth((l.position.toFloat() / l.duration).coerceIn(0f, 1f)).fillMaxHeight().background(Red))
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
private fun EpisodeRow(s: Podcasts.Show, e: Podcasts.Episode, showName: Boolean) {
    val current = PodcastPlayer.episode?.guid == e.guid
    val queued = PodcastPlayer.queue.any { it.second.guid == e.guid }
    // The episode and its buttons side by side (ActionRow): the remote's ▶ reaches Save and Play (inside the row's own
    // selection it couldn't).
    ActionRow(onClick = { play(s, e) }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
        .border(1.dp, if (current) Red.copy(alpha = 0.5f) else Line, RoundedCornerShape(13.dp)),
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
    color = Color.White, modifier = Modifier.clip(RoundedCornerShape(50)).background(if (primary) Red else Surface2)
        .border(1.dp, if (primary) Red else Line, RoundedCornerShape(50)).card(RoundedCornerShape(50), focusScale = 1.06f) { onClick() }
        .padding(horizontal = 10.dp, vertical = 5.dp))

@Composable
private fun ShowPage(s: Podcasts.Show, edge: androidx.compose.ui.unit.Dp) {
    val following = remember(Podcasts.version, s.id) { Podcasts.subscribed(s) }
    val episodes by produceState<List<Podcasts.Episode>?>(null, s.id) { value = runCatching { Podcasts.episodes(s) }.getOrDefault(emptyList()) }
    var shown by remember(s.id) { mutableStateOf(40) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = edge, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("‹ Podcasts", color = Palette.muted, fontWeight = FontWeight.SemiBold, modifier = Modifier.card(RoundedCornerShape(8.dp)) { PodcastUi.open = null }.padding(6.dp))
            Row(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(18.dp))
                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xB83E121C), Color(0xEB140E18))))
                .border(1.dp, Line, RoundedCornerShape(18.dp)).padding(16.dp)) {
                NetImage(s.artwork, Modifier.size(if (isWide) 170.dp else 110.dp).clip(RoundedCornerShape(14.dp)))
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    Text((s.genre ?: "Podcast").uppercase(), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF9696))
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

/** Tablets and TVs: the dock on the right, as in the design, with the live subtitles as its first pane. */
@Composable
private fun Dock(modifier: Modifier) {
    val e = PodcastPlayer.episode
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Palette.surface).border(1.dp, Line, RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DockTabs()
        if (e == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(if (PodcastUi.dockTab == "queue" && PodcastPlayer.queue.isNotEmpty()) "" else "Pick an episode to play it here.", color = Palette.muted, textAlign = TextAlign.Center)
            }
            if (PodcastUi.dockTab == "queue") QueuePane(Modifier.weight(1f))
            return@Column
        }
        NowCard()
        Controls()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (PodcastUi.dockTab) {
                "notes" -> NotesPane()
                "queue" -> QueuePane(Modifier.fillMaxSize())
                else -> LiveSubtitles()
            }
        }
    }
}

@Composable
private fun DockTabs() {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xA60A070C)).border(1.dp, Line, RoundedCornerShape(10.dp)).padding(3.dp),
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

/** Phones: the episode on one line (art, title, show and length, stop). */
@Composable
private fun NowRow() {
    val e = PodcastPlayer.episode ?: return
    val s = PodcastPlayer.show
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xB83E121C), Color(0xEB140E18))))
        .border(1.dp, Line, RoundedCornerShape(12.dp)).padding(start = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        NetImage(e.image ?: s?.artwork, Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(e.title, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(s?.title?.takeIf { it.isNotBlank() }, e.durationSec.takeIf { it > 0 }?.let { time(it * 1000) }).joinToString(" • "),
                fontSize = 11.sp, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconAction(Icons.Filled.Close, "Stop") { PodcastPlayer.close() }
    }
}

@Composable
private fun NowCard() {
    val e = PodcastPlayer.episode ?: return
    val s = PodcastPlayer.show
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xB83E121C), Color(0xEB140E18))))
        .border(1.dp, Line, RoundedCornerShape(14.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${s?.title.orEmpty().uppercase()} • AUDIO", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF9696), maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconAction(Icons.Filled.Close, "Stop") { PodcastPlayer.close() }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            NetImage(e.image ?: s?.artwork, Modifier.size(44.dp).clip(RoundedCornerShape(9.dp)))
            Column(Modifier.padding(start = 10.dp)) {
                Text(e.title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(s?.author?.takeIf { it.isNotBlank() }, e.durationSec.takeIf { it > 0 }?.let { time(it * 1000) }).joinToString(" • "),
                    fontSize = 12.sp, color = Palette.muted, maxLines = 1)
            }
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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (compact) Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally) else Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        CtrlPill("−15s") { PodcastPlayer.skip(-15_000) }
        Text(if (PodcastPlayer.loading) "Loading…" else if (PodcastPlayer.playing) "Pause" else "Play", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Red).card(RoundedCornerShape(50)) { PodcastPlayer.toggle() }.padding(horizontal = 22.dp, vertical = 9.dp))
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
    PodcastPlayer.error?.let { Text(it, color = Red, style = MaterialTheme.typography.bodySmall) }
}

@Composable
private fun CtrlPill(text: String, onClick: () -> Unit) = Text(text, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Palette.text,
    modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(Surface2).border(1.dp, Line, RoundedCornerShape(9.dp))
        .card(RoundedCornerShape(9.dp)) { onClick() }.padding(horizontal = 11.dp, vertical = 7.dp))

@Composable
private fun UtilBtn(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) = Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
    color = if (on) Color(0xFFFF9C9C) else Palette.muted, textAlign = TextAlign.Center, maxLines = 1,
    modifier = modifier.clip(RoundedCornerShape(8.dp)).background(if (on) RedDim else Color.White.copy(alpha = 0.04f))
        .border(1.dp, if (on) Red.copy(alpha = 0.45f) else Line, RoundedCornerShape(8.dp)).card(RoundedCornerShape(8.dp), focusScale = 1.03f) { onClick() }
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
                if (e.durationSec > 0) Text(time(e.durationSec * 1000), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF9898), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** Phones: the mini player at the bottom (as in the design); tap opens the player on half the screen. */
@Composable
private fun MiniPlayer() {
    val e = PodcastPlayer.episode ?: return
    val left = (PodcastPlayer.duration - PodcastPlayer.position).takeIf { PodcastPlayer.duration > 0 }?.let { "${time(it)} left" }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(12.dp)).background(Surface2).border(1.dp, Line, RoundedCornerShape(12.dp))
        .card(RoundedCornerShape(12.dp), focusScale = 1.01f) { PodcastUi.sheet = true }.padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(e.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(PodcastPlayer.show?.title, "${PodcastPlayer.speed}x", left).joinToString(" • "), fontSize = 10.5.sp, color = Palette.muted, maxLines = 1)
        }
        SmallPill("+30s", false) { PodcastPlayer.skip(30_000) }
        SmallPill(if (PodcastPlayer.playing) "Pause" else "Play", true) { PodcastPlayer.toggle() }
    }
}

/** Phones: the player on half the screen, the live subtitles on its top half. */
@Composable
private fun PhonePlayer(modifier: Modifier) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.clip(RoundedCornerShape(18.dp)).background(Palette.surface).border(1.dp, Line, RoundedCornerShape(18.dp))) {
        // Too short for all of it (a phone on its side): the player scrolls, with the subtitles a set height, so no
        // control is cut off.
        val scroll = maxHeight < 320.dp
        Column(Modifier.fillMaxSize().then(if (scroll) Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { DockTabs() }
                IconAction(Icons.Filled.KeyboardArrowDown, "Fold the player") { PodcastUi.sheet = false }
            }
            // Subtitles, show notes or the queue: all the room the controls leave.
            Box((if (scroll) Modifier.height(160.dp) else Modifier.weight(1f)).fillMaxWidth()) {
                when (PodcastUi.dockTab) { "notes" -> NotesPane(); "queue" -> QueuePane(Modifier.fillMaxSize()); else -> LiveSubtitles() }
            }
            NowRow()
            Controls(compact = true)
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
    LaunchedEffect(now) { runCatching { list.animateScrollToItem((now - 2).coerceAtLeast(0)) } }
    // Two lines can start at the same moment: their keys repeated and closed the app.
    val keys = remember(cues) { uniqueKeys(cues) { it.start } }
    LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
        items(cues.size, key = { keys[it] }) { i ->
            val distance = i - now
            Text(cues[i].text, fontSize = if (i == now) 24.sp else 18.sp, fontWeight = if (i == now) FontWeight.Bold else FontWeight.Medium,
                color = Color.White.copy(alpha = when { i == now -> 1f; distance < 0 -> (0.55f + distance * 0.12f).coerceAtLeast(0.2f); else -> 0.3f }),
                modifier = Modifier.fillMaxWidth().card(RoundedCornerShape(8.dp), focusScale = 1f) { PodcastPlayer.seekTo(cues[i].start) }.padding(4.dp))
        }
    }
}
