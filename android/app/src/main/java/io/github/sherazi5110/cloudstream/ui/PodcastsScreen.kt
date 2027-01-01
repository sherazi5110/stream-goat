// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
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
import androidx.compose.foundation.layout.heightIn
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
    /** Tablets and TVs: the search box has the top row. */
    var searching by mutableStateOf(false)
    var allTopics by mutableStateOf(false)
    fun endSearch() { searching = false; query = ""; searched = "" }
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
 * Podcasts. Tablets and TVs: search, Discover · Following · History in one pill; the episode you stopped in, what's next in
 * line, featured shows and topics in colour; what's playing in a bar (beside the pill on TVs, at the foot of the page on
 * tablets). Phones: a mini player at the bottom that opens the player on the whole screen.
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
    // Back from a search, then from a topic, before it leaves the tab.
    BackHandler(enabled = isWide && PodcastUi.open == null && !sheetOpen && (PodcastUi.searching || (PodcastUi.page == "discover" && PodcastUi.topic != null))) {
        if (PodcastUi.searching) PodcastUi.endSearch() else PodcastUi.topic = null
    }
    // The page stays under the player (its place, its episodes and the selection survive closing it); the player
    // is a focus overlay, so the remote stays in it.
    Box(Modifier.fillMaxSize()) {
        if (!isWide) PhoneBrowse()
        else if (wide) Box(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp)) {
            Browse()
            // In a finger's reach; a remote would have to go through the whole page to it, so TVs have it at the top.
            if (!isTv && !sheetOpen) PodcastBar(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), solid = true)
        }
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
    // Without the bar (phones on their side) the page has its own margin.
    val edge = if (docked) 0.dp else 14.dp
    PodcastUi.open?.let { ShowPage(it, edge); return }
    val atFoot = docked && !isTv && PodcastPlayer.episode != null
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = edge, end = edge, top = 8.dp, bottom = if (atFoot) 96.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item(key = "top") {
            if (PodcastUi.searching) WideSearchBar(PodcastUi.query, { PodcastUi.query = it; if (it.isBlank()) PodcastUi.searched = "" }, "Podcasts and episodes", { PodcastUi.searched = PodcastUi.query.trim() }, { PodcastUi.endSearch() })
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionBar("Search podcasts", { PodcastUi.searching = true }, TABS.map { (k, l) -> l to (PodcastUi.page == k) }) { PodcastUi.page = TABS[it].first; PodcastUi.topic = null }
                if (isTv) PodcastBar(Modifier.weight(1f), slim = true)
            }
        }
        if (isTv && PodcastUi.searching) item(key = "playing") { PodcastBar() }
        val searched = PodcastUi.searched
        when {
            PodcastUi.searching && searched.isBlank() -> item(key = "hint") { Text("Type a name and press Search.", color = Palette.muted, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 4.dp)) }
            PodcastUi.searching -> item(key = "search|$searched") { WideResults(searched) }
            // Not keyed by Podcasts.version: the list was rebuilt (and the remote's place lost) at every change.
            PodcastUi.page == "following" -> item(key = "following") { Following() }
            PodcastUi.page == "history" -> item(key = "history") { History() }
            else -> {
                item(key = "discover") { Discover() }
                if (PodcastUi.topic == null) item(key = "discover2") { MoreToDiscover() }
            }
        }
    }
}

private val TABS = listOf("discover" to "Discover", "following" to "Following", "history" to "History")

/** The page's main column and a narrower one beside it; one under the other where there's no room for both. */
@Composable
private fun TwoColumns(main: @Composable () -> Unit, side: @Composable () -> Unit) = androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
    if (maxWidth >= 820.dp) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(0.67f), verticalArrangement = Arrangement.spacedBy(12.dp)) { main() }
        Column(Modifier.weight(0.33f), verticalArrangement = Arrangement.spacedBy(12.dp)) { side() }
    } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { side(); main() }
}

/** The upright phone's Podcasts: Podcasts · Music, search and the page's three lists in one pill, and the shows. */
@Composable
private fun PhoneBrowse() {
    val edge = phoneEdge
    PodcastUi.open?.let { ShowPage(it, edge); return }
    val searching = PodcastUi.searching
    BackHandler(!PodcastUi.sheet && (searching || (PodcastUi.page == "discover" && PodcastUi.topic != null))) { if (searching) PodcastUi.endSearch() else PodcastUi.topic = null }
    PhonePage(listOf(PodcastUi.page, searching), header = {
        PhoneTitles(BarSpot.LISTEN)
        if (searching) PhoneSearchField(PodcastUi.query, { PodcastUi.query = it; if (it.isBlank()) PodcastUi.searched = "" }, "Podcasts and episodes", { PodcastUi.endSearch() }) { PodcastUi.searched = PodcastUi.query.trim() }
        else PhoneSections("Search podcasts", { PodcastUi.searching = true }, TABS.map { it.second }, TABS.indexOfFirst { it.first == PodcastUi.page }) { PodcastUi.page = TABS[it].first; PodcastUi.topic = null }
    }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = edge, end = edge, top = 14.dp, bottom = 20.dp + LocalBottomInset.current), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val searched = PodcastUi.searched
            when {
                searching && searched.isNotBlank() -> item(key = "search|$searched") { PhoneResults(searched) }
                searching -> item(key = "hint") { Text("Type a name and press Search.", color = Palette.muted, style = MaterialTheme.typography.bodyLarge) }
                PodcastUi.page == "following" -> item(key = "following") { Following() }
                PodcastUi.page == "history" -> item(key = "history") { History() }
                else -> item(key = "discover") { PhoneDiscover() }
            }
        }
    }
}

/** What you stopped in the middle of, what's next in line, the topics, then shows. */
@Composable
private fun PhoneDiscover() {
    val going = remember(Podcasts.version, Podcasts.progressVersion) { Podcasts.history().filter { !it.finished && it.position > 30_000 }.take(6) }
    val topic = PodcastUi.topic
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (topic == null) {
            // The one playing is in the player at the bottom already.
            val first = going.firstOrNull { it.episode.guid != PodcastPlayer.episode?.guid }
            first?.let { PhoneResume(it) }
            val next = (PodcastPlayer.queue.map { (s, e) -> Podcasts.Listen(s, e, 0, e.durationSec * 1000, 0) } + going.filter { it !== first && it.episode.guid != PodcastPlayer.episode?.guid }).distinctBy { it.episode.guid }
            if (next.isNotEmpty()) {
                SecHead("Next in line")
                LazyRow(Modifier.bleed(phoneEdge), contentPadding = PaddingValues(horizontal = phoneEdge), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(next, key = { it.episode.guid }) { l -> NextCard(l, Modifier.width(300.dp)) }
                }
            }
        }
        SecHead("Topics")
        PhoneTopics()
        if (topic == "video") VideoPodcasts(null, full = true) else androidx.compose.runtime.key(topic) { DiscoverShows() }
    }
}

/** The topics in two lines that slide to the screen's edges. */
@Composable
private fun PhoneTopics() {
    val all = topicList()
    Column(Modifier.bleed(phoneEdge).horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = phoneEdge), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (line in 0..1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            all.forEachIndexed { i, (id, name) -> if (i % 2 == line) TopicTile(id, name, i, Modifier.width(156.dp)) }
        }
    }
}

/** A search on a phone: the episodes and shows with that name, one under the other. */
@Composable
private fun PhoneResults(term: String) {
    val episodes by produceState(sampleEpisodes, term) { if (sampleEpisodes == null) value = runCatching { Podcasts.searchEpisodes(term) }.getOrDefault(emptyList()) }
    val shows by produceState(sampleShows, term) { if (sampleShows == null) value = runCatching { Podcasts.search(term) }.getOrDefault(emptyList()) }
    val e = episodes; val s = shows
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SecHead("Results in podcasts")
        if (e == null || s == null) Loading()
        else if (e.isEmpty() && s.isEmpty()) Text("No podcasts with that name. Try another word.", color = Palette.muted)
        else {
            val named = s.filter { it.title.contains(term, ignoreCase = true) }.take(3)
            named.forEach { x -> PhoneResult(x.artwork, x.title, listOfNotNull("Podcast", x.genre).joinToString(" · ")) { PodcastUi.open = x } }
            e.take(15).forEach { (x, y) -> PhoneResult(y.image ?: x.artwork, y.title, x.title) { play(x, y) } }
            s.filter { it !in named }.forEach { x -> PhoneResult(x.artwork, x.title, listOfNotNull("Podcast", x.genre).joinToString(" · ")) { PodcastUi.open = x } }
        }
        VideoPodcasts(term, full = false)
    }
}

@Composable
private fun PhoneResult(art: String?, title: String, by: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().card(RoundedCornerShape(14.dp), focusScale = 1f, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
    NetImage(art, Modifier.size(60.dp).clip(RoundedCornerShape(12.dp)))
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(by, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    val e = PodcastPlayer.episode ?: return
    val shape = RoundedCornerShape(50)
    CappedText { Row(modifier.fillMaxWidth().padding(horizontal = 12.dp).height(66.dp).barGlass(shape).padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).card(shape, focusScale = 1f) { PodcastUi.sheet = true }, verticalAlignment = Alignment.CenterVertically) {
            NetImage(e.image ?: PodcastPlayer.show?.artwork, Modifier.size(52.dp).clip(CircleShape))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(e.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val left = (PodcastPlayer.duration - PodcastPlayer.position).takeIf { PodcastPlayer.duration > 0 }
                Text(left?.let { "${time(it)} left" } ?: PodcastPlayer.show?.title.orEmpty(), style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        @Composable fun skip(text: String, by: Long) = Box(Modifier.size(42.dp, 48.dp).card(CircleShape, focusScale = 1f) { PodcastPlayer.skip(by) }, contentAlignment = Alignment.Center) { Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Palette.text, maxLines = 1, softWrap = false) }
        skip("−15", -15_000)
        Box(Modifier.padding(horizontal = 3.dp).size(48.dp).card(CircleShape, focusScale = 1f) { PodcastPlayer.toggle() }.background(Palette.chosen, CircleShape), contentAlignment = Alignment.Center) {
            Icon(if (PodcastPlayer.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (PodcastPlayer.playing) "Pause" else "Play", tint = Palette.onChosen, modifier = Modifier.size(26.dp))
        }
        skip("+30", 30_000)
        // Paused: it can be put away.
        if (!PodcastPlayer.playing) IconAction(Icons.Filled.Close, "Close") { PodcastPlayer.close() }
    } }
}

/** Tablets and TVs: what's playing, across the page. */
@Composable
private fun PodcastBar(modifier: Modifier = Modifier, slim: Boolean = false, solid: Boolean = false) {
    val e = PodcastPlayer.episode ?: return
    PlayerBar(e.title, PodcastPlayer.show?.title.orEmpty(), PodcastPlayer.position, PodcastPlayer.duration, PodcastPlayer.playing, false,
        { m -> NetImage(e.image ?: PodcastPlayer.show?.artwork, m.size(if (slim) 44.dp else 52.dp).clip(CircleShape)) }, PodcastPlayer.speed,
        onOpen = { PodcastUi.sheet = true }, onToggle = { PodcastPlayer.toggle() }, onSeek = { PodcastPlayer.seekTo(it) }, onSpeed = { PodcastPlayer.setRate(it) }, onClose = { PodcastPlayer.close() }, modifier = modifier, slim = slim, solid = solid)
}

/** A topic's colour; the same one every time. */
private val TOPIC_COLOURS = listOf(0xFF2D5BE3, 0xFFB3202E, 0xFF8A4B08, 0xFF6D3BD1, 0xFFC2410C, 0xFF0E7490, 0xFF15803D, 0xFFA21C6B, 0xFF4D6B12, 0xFF334E8C).map { Color(it) }

/** Every topic (its id and name), the ones most people look for first. */
private fun topicList(): List<Pair<String?, String>> {
    val first = listOf("1488", "1487", "1324", "1512", "1303", "1489", "1321")
    val names = Podcasts.genres.associate { it.first to it.second.replace(" & ", " and ") }
    return listOf<Pair<String?, String>>(null to "All topics") + first.map { it to names.getValue(it) } + ("video" to "Video podcasts") + Podcasts.genres.filter { it.first !in first }.map { it.first to names.getValue(it.first) }
}

@Composable
private fun TopicTile(id: String?, name: String, index: Int, modifier: Modifier) {
    val on = PodcastUi.topic == id
    Row(modifier.height(48.dp).card(RoundedCornerShape(14.dp), focusScale = if (isWide) 1.03f else 1f) { PodcastUi.topic = if (on) null else id; PodcastUi.allFeatured = false }
        .background(TOPIC_COLOURS[index % TOPIC_COLOURS.size], RoundedCornerShape(14.dp)).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (on) Icon(Icons.Filled.Check, "chosen", tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

/** The topics as coloured tiles, two across; the chosen one is ticked. */
@Composable
private fun Topics() {
    val all = topicList()
    // The chosen one stays in sight.
    val shown = if (PodcastUi.allTopics) all else all.take(8).let { l -> if (l.any { it.first == PodcastUi.topic }) l else l.dropLast(1) + all.first { it.first == PodcastUi.topic } }
    SecHead("Topics", if (PodcastUi.allTopics) "Show fewer" else "Show all ${all.size}") { PodcastUi.allTopics = !PodcastUi.allTopics }
    Grid(shown, 2) { (id, name) -> TopicTile(id, name, all.indexOfFirst { it.first == id }, Modifier.fillMaxWidth()) }
}

@Composable
private fun SecHead(title: String, link: String? = null, onLink: (() -> Unit)? = null) {
    if (!isWide) return PhoneHeading(title, Modifier.padding(top = 6.dp)) {
        if (link != null) Text(link, style = MaterialTheme.typography.bodyMedium, color = if (onLink != null) Palette.accentText else Palette.muted, maxLines = 1,
            modifier = if (onLink != null) Modifier.card(RoundedCornerShape(50), focusScale = 1f) { onLink() }.padding(horizontal = 8.dp, vertical = 8.dp) else Modifier)
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (link != null) Text(link, style = MaterialTheme.typography.labelLarge, color = if (onLink != null) Palette.accentText else Palette.muted,
            modifier = if (onLink != null) Modifier.card(RoundedCornerShape(6.dp)) { onLink() }.padding(4.dp) else Modifier.padding(4.dp))
    }
}

@Composable
private fun Loading() = Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Spinner() }

@Composable
private fun Discover() {
    val going = remember(Podcasts.version, Podcasts.progressVersion) { Podcasts.history().filter { !it.finished && it.position > 30_000 }.take(6) }
    val topic = PodcastUi.topic
    if (topic != null) return TwoColumns({ if (topic == "video") VideoPodcasts(null, full = true) else androidx.compose.runtime.key(topic) { Featured(topic) } }) { Topics() }
    val first = going.firstOrNull()
    // What you saved, then what else you're in the middle of.
    val next = (PodcastPlayer.queue.map { (s, e) -> Podcasts.Listen(s, e, 0, e.durationSec * 1000, 0) } + going.drop(1)).filter { it.episode.guid != first?.episode?.guid }.distinctBy { it.episode.guid }.take(2)
    TwoColumns({
        if (first != null) { SecHead("Continue listening"); WideResume(first) }
        Featured(null)
    }) {
        if (next.isNotEmpty()) { SecHead("Next in line"); next.forEach { NextCard(it, Modifier.height(if (next.size == 2) 88.dp else 92.dp)) } }
        Topics()
    }
}

/** The top shows, of one topic or all. */
@Composable
private fun Featured(topic: String?) {
    val featured by produceState(sampleShows, topic) { if (sampleShows == null) value = runCatching { Podcasts.top(topic, 40) }.getOrDefault(emptyList()) }
    val f = featured
    SecHead(if (topic == null) "Featured shows" else (Podcasts.genres.firstOrNull { it.first == topic }?.second?.replace(" & ", " and ") ?: "Shows"),
        if (f != null && f.size > 8) (if (PodcastUi.allFeatured) "Show fewer" else "Browse all") else null) { PodcastUi.allFeatured = !PodcastUi.allFeatured }
    when {
        f == null -> Loading()
        f.isEmpty() -> Text("The list of podcasts didn't load. Check the connection and try again.", color = Palette.muted)
        else -> Grid(if (PodcastUi.allFeatured) f else f.take(if (topic == null) 4 else 12), 4) { ShowCard(it) }
    }
}

/** Under Discover's two columns, across the page: video podcasts, suggestions and the latest episodes. */
@Composable
private fun MoreToDiscover() {
    val forYou by produceState<List<Pair<String, List<Podcasts.Show>>>>(emptyList(), Podcasts.version) { value = runCatching { Podcasts.recommendations() }.getOrDefault(emptyList()) }
    val sources = remember(Podcasts.version) { Podcasts.subscriptions() }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        VideoPodcasts(null, full = false)
        forYou.forEach { (title, shows) -> SecHead(title); Grid(shows.take(6), 6) { ShowCard(it) } }
        LatestEpisodes(sources)
    }
}

/** The episode you stopped in, big: its cover, its name, Resume and how long is left. */
@Composable
private fun WideResume(l: Podcasts.Listen) {
    val current = PodcastPlayer.episode?.guid == l.episode.guid
    val position = if (current) PodcastPlayer.position else l.position
    val length = if (current && PodcastPlayer.duration > 0) PodcastPlayer.duration else l.duration
    val shape = RoundedCornerShape(24.dp)
    Row(Modifier.fillMaxWidth().height(188.dp).clip(shape).background(Color(0xFF5A2410)).padding(18.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        NetImage(l.episode.image ?: l.show.artwork, Modifier.fillMaxHeight().aspectRatio(1f).clip(RoundedCornerShape(16.dp)))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Text(l.show.title, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFF3CDBB), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(l.episode.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val playing = current && PodcastPlayer.playing
                Row(Modifier.card(RoundedCornerShape(50), focusScale = 1.05f) { play(l.show, l.episode) }.background(Palette.chosen, RoundedCornerShape(50)).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Palette.onChosen, modifier = Modifier.size(20.dp))
                    Text(if (playing) "Pause" else "Resume", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Palette.onChosen, modifier = Modifier.padding(start = 8.dp))
                }
                if (length > 0) Column(Modifier.weight(1f).padding(start = 18.dp)) {
                    Text("${time(length - position)} left", style = MaterialTheme.typography.bodySmall, color = Color(0xFFF3CDBB), maxLines = 1)
                    PhoneProgress(position.toFloat() / length, Modifier.padding(top = 6.dp), color = Color.White, track = Color.White.copy(alpha = 0.3f))
                }
            }
        }
    }
}

/** An episode in the narrow column: a tap plays it. */
@Composable
private fun NextCard(l: Podcasts.Listen, modifier: Modifier = Modifier) {
    val current = PodcastPlayer.episode?.guid == l.episode.guid
    val shape = RoundedCornerShape(18.dp)
    Row(modifier.fillMaxWidth().card(shape, focusScale = 1.02f) { play(l.show, l.episode) }.background(if (current) Surface2 else Palette.surface, shape).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        NetImage(l.episode.image ?: l.show.artwork, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(l.episode.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (l.position > 0 && l.duration > 0) "${time(l.duration - l.position)} left" else listOfNotNull(l.show.title, if (l.duration > 0) time(l.duration) else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (l.position > 0 && l.duration > 0) PhoneProgress(l.position.toFloat() / l.duration, Modifier.padding(top = 6.dp))
        }
        Icon(if (current && PodcastPlayer.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Palette.text, modifier = Modifier.size(22.dp))
    }
}

/** The shows of the chosen topic, suggestions, video podcasts and the latest episodes. */
@Composable
private fun DiscoverShows() {
    val topic = PodcastUi.topic
    val featured by produceState(sampleShows, topic) { if (sampleShows == null) value = runCatching { Podcasts.top(topic, 40) }.getOrDefault(emptyList()) }
    val forYou by produceState<List<Pair<String, List<Podcasts.Show>>>>(emptyList(), Podcasts.version, topic) {
        value = if (topic != null) emptyList() else runCatching { Podcasts.recommendations() }.getOrDefault(emptyList())
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val f = featured
        SecHead(if (topic == null) "Featured shows" else (Podcasts.genres.firstOrNull { it.first == topic }?.second ?: "Shows"),
            if (f != null && f.size > 8) (if (PodcastUi.allFeatured) "Show less" else "Browse all") else null) { PodcastUi.allFeatured = !PodcastUi.allFeatured }
        if (f == null) Loading() else Grid(if (PodcastUi.allFeatured) f else f.take(if (columns > 2) 8 else 6), columns) { ShowCard(it) }
        forYou.forEach { (title, shows) -> SecHead(title); Grid(shows.take(4), 2) { ShowCard(it) } }
        if (topic == null) VideoPodcasts(null, full = false)
        // Latest episodes: from the shows you follow, else from the featured ones.
        val sources = remember(Podcasts.version, f) { Podcasts.subscriptions().ifEmpty { f.orEmpty().take(6) } }
        LatestEpisodes(sources)
    }
}

@Composable
private fun LatestEpisodes(shows: List<Podcasts.Show>) {
    if (shows.isEmpty()) return
    val latest by produceState(sampleEpisodes, shows) {
        if (sampleEpisodes == null) value = kotlinx.coroutines.coroutineScope {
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
    if (v == null) Loading() else Grid(if (full) v else v.take(if (isWide) 5 else 4), if (isWide && !full) 5 else if (isWide) 3 else columns) { VideoCard(it) }
}

/** Episodes and shows with that name, as small cards side by side, then YouTube's. */
@Composable
private fun WideResults(term: String) {
    val episodes by produceState(sampleEpisodes, term) { if (sampleEpisodes == null) value = runCatching { Podcasts.searchEpisodes(term) }.getOrDefault(emptyList()) }
    val shows by produceState(sampleShows, term) { if (sampleShows == null) value = runCatching { Podcasts.search(term) }.getOrDefault(emptyList()) }
    val e = episodes; val s = shows
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SecHead("Results in podcasts")
        if (e == null || s == null) Loading()
        else if (e.isEmpty() && s.isEmpty()) Text("No podcasts with that name. Try another word.", color = Palette.muted)
        else androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val across = if (maxWidth >= 820.dp) 3 else 2
            // The shows that are called that first, the episodes, then the other shows.
            val named = s.filter { it.title.contains(term, ignoreCase = true) }.take(3)
            val all: List<@Composable () -> Unit> = named.map { x -> @Composable { ShowResult(x) } } + e.take(12).map { (x, y) -> @Composable { SmallResult(y.image ?: x.artwork, y.title, x.title) { play(x, y) } } } +
                s.filter { it !in named }.map { x -> @Composable { ShowResult(x) } }
            Grid(all, across) { it() }
        }
        VideoPodcasts(term, full = false)
    }
}

@Composable
private fun ShowResult(s: Podcasts.Show) = SmallResult(s.artwork, s.title, listOfNotNull("Podcast", s.genre).joinToString(" · ")) { PodcastUi.open = s }

@Composable
private fun SmallResult(art: String?, title: String, by: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().height(80.dp).card(shape, focusScale = 1.02f, onClick = onClick).background(Palette.surface, shape).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        NetImage(art, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(by, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A show you follow, in the narrow column. */
@Composable
private fun FollowedCard(s: Podcasts.Show) {
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().background(Palette.surface, shape).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        NetImage(s.artwork, Modifier.size(76.dp).card(RoundedCornerShape(14.dp), focusScale = 1.03f) { PodcastUi.open = s }.clip(RoundedCornerShape(14.dp)))
        Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            FollowPill(s, quiet = true)
        }
    }
}

/** Follow, or Following (again to stop). */
@Composable
private fun FollowPill(s: Podcasts.Show, modifier: Modifier = Modifier, /** In a list of followed shows: not every one of them white. */ quiet: Boolean = false) {
    val on = remember(Podcasts.version, s.id) { Podcasts.subscribed(s) }
    val white = on && !quiet
    Row(modifier.height(38.dp).card(RoundedCornerShape(50), focusScale = 1.04f) { Podcasts.toggleSubscription(s) }.background(if (white) Palette.chosen else Palette.surfaceHigh, RoundedCornerShape(50)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (on && quiet) Icon(Icons.Filled.Check, null, tint = Palette.text, modifier = Modifier.size(16.dp))
        Text(if (on) "Following" else "Follow", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = if (white) Palette.onChosen else Palette.text, maxLines = 1, modifier = if (on && quiet) Modifier.padding(start = 7.dp) else Modifier)
    }
}

@Composable
private fun Following() {
    val subs = remember(Podcasts.version) { Podcasts.subscriptions() }
    if (subs.isEmpty()) { EmptyState("You don't follow any podcasts yet", "Open a podcast and tap Follow: its new episodes show here."); return }
    if (isWide) return TwoColumns({ LatestEpisodes(subs) }) { SecHead("Shows you follow", "${subs.size}"); subs.forEach { FollowedCard(it) } }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SecHead("Shows you follow")
        Grid(subs, 2) { s -> ShowCard(s, quiet = true) }
        LatestEpisodes(subs)
    }
}

@Composable
private fun History() {
    val list = remember(Podcasts.version) { Podcasts.history() }
    val saved = PodcastPlayer.queue
    if (list.isEmpty() && saved.isEmpty()) { EmptyState("Nothing listened to yet", "Episodes you play show here, with where you stopped."); return }
    if (isWide) return TwoColumns({
        SecHead("History", if (list.isEmpty()) null else "Clear history") { Confirm.ask("Clear listening history?", "Where you stopped in each episode is forgotten too.", "Clear") { Podcasts.clearHistory() } }
        list.forEach { l -> EpisodeRow(l.show, l.episode, showName = true, position = l.position, length = l.duration) }
    }) {
        SecHead("Saved episodes")
        if (saved.isEmpty()) Text("Press Save on an episode to keep it here. Saved episodes play one after another.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
        saved.forEach { (s, e) -> NextCard(Podcasts.Listen(s, e, 0, e.durationSec * 1000, 0)) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (list.isNotEmpty()) {
            SecHead("History", "Clear history") { Confirm.ask("Clear listening history?", "Where you stopped in each episode is forgotten too.", "Clear") { Podcasts.clearHistory() } }
            list.forEach { l -> EpisodeRow(l.show, l.episode, showName = false, position = l.position, length = l.duration) }
        }
        if (saved.isNotEmpty()) { SecHead("Saved episodes"); saved.forEach { (s, e) -> EpisodeRow(s, e, showName = false) } }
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
private fun ShowCard(s: Podcasts.Show, quiet: Boolean = false) {
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().card(RoundedCornerShape(16.dp), focusScale = 1.03f) { PodcastUi.open = s }) {
            NetImage(s.artwork, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)))
            Text(s.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp, start = 2.dp))
            Text(s.author.ifBlank { s.genre.orEmpty() }, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 2.dp, bottom = 2.dp))
        }
        FollowPill(s, Modifier.fillMaxWidth().padding(top = 8.dp), quiet)
    }
}

@Composable
private fun VideoCard(v: io.github.sherazi5110.cloudstream.yt.Yt.Item) {
    Column(Modifier.fillMaxWidth().card(RoundedCornerShape(14.dp), focusScale = 1.02f) { PodcastPlayer.pause(); Nav.open(Screen.YtWatch(v)) }.padding(bottom = 4.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp))) {
            NetImage(v.thumbnail, Modifier.fillMaxSize())
            if (v.durationMs > 0) Text(time(v.durationMs), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
        }
        Text(v.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp, start = 2.dp))
        Text(v.subtitle.substringBefore('•').trim(), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 2.dp))
    }
}

private fun play(s: Podcasts.Show, e: Podcasts.Episode) {
    if (PodcastPlayer.episode?.guid == e.guid) PodcastPlayer.toggle() else PodcastPlayer.play(s, e)
}

@Composable
private fun EpisodeRow(s: Podcasts.Show, e: Podcasts.Episode, showName: Boolean, /** Where you stopped, and the episode's length. */ position: Long = 0, length: Long = 0) {
    val current = PodcastPlayer.episode?.guid == e.guid
    val queued = PodcastPlayer.queue.any { it.second.guid == e.guid }
    if (!isWide) return Row(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(20.dp)).padding(start = 9.dp, top = 9.dp, bottom = 9.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).card(RoundedCornerShape(14.dp), focusScale = 1f) { play(s, e) }, verticalAlignment = Alignment.CenterVertically) {
            NetImage(e.image ?: s.artwork, Modifier.size(if (smallPhone) 54.dp else 62.dp).clip(RoundedCornerShape(12.dp)))
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 2.dp, bottom = 4.dp)) {
                Text(e.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (current) Palette.accentText else Palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val left = if (length > position && position > 0) "${time(length - position)} left" else if (e.durationSec > 0) time(e.durationSec * 1000) else null
                Text(listOfNotNull(day(e.date), left).ifEmpty { listOf(s.title) }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                if (length > 0 && position > 0) PhoneProgress(position.toFloat() / length, Modifier.padding(top = 7.dp))
            }
        }
        IconAction(if (queued) PhoneIcons.Bookmarked else PhoneIcons.Bookmark, if (queued) "Remove from saved" else "Save", tint = if (queued) Palette.accentText else Palette.text) {
            if (queued) PodcastPlayer.dequeue(e) else { PodcastPlayer.enqueue(s, e); io.github.sherazi5110.cloudstream.App.toast("Saved: it's under History, and plays next") } }
        val playing = current && PodcastPlayer.playing
        Box(Modifier.size(44.dp).card(CircleShape, focusScale = 1f) { play(s, e) }.background(Palette.chosen, CircleShape), contentAlignment = Alignment.Center) {
            Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", tint = Palette.onChosen, modifier = Modifier.size(24.dp))
        }
    }
    // The episode and its buttons side by side (ActionRow): the remote's ▶ reaches Save and Play (inside the row's own
    // selection it couldn't).
    val shape = RoundedCornerShape(18.dp)
    ActionRow(onClick = { play(s, e) }, modifier = Modifier.fillMaxWidth(), shape = shape, background = if (current) Surface2 else Palette.surface, focusScale = 1.01f,
        padding = PaddingValues(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
        actions = {
            Row(Modifier.height(40.dp).card(RoundedCornerShape(50), focusScale = 1.05f) { if (queued) PodcastPlayer.dequeue(e) else { PodcastPlayer.enqueue(s, e); io.github.sherazi5110.cloudstream.App.toast("Saved: it's under History, and plays next") } }
                .background(Palette.surfaceHigh, RoundedCornerShape(50)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (queued) Icon(Icons.Filled.Check, null, tint = Palette.text, modifier = Modifier.size(16.dp))
                Text(if (queued) "Saved" else "Save", style = MaterialTheme.typography.labelLarge, color = Palette.text, maxLines = 1, modifier = Modifier.padding(start = if (queued) 6.dp else 0.dp))
            }
            Spacer(Modifier.width(10.dp))
            val playing = current && PodcastPlayer.playing
            Box(Modifier.size(46.dp).card(CircleShape, focusScale = 1.08f) { play(s, e) }.background(Palette.chosen, CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", tint = Palette.onChosen, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(10.dp))
        }) {
        NetImage(e.image ?: s.artwork, Modifier.size(60.dp).clip(RoundedCornerShape(12.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(e.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (current) Palette.accentText else Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val left = if (length > position && position > 0) "${time(length - position)} left" else if (e.durationSec > 0) time(e.durationSec * 1000) else null
            Text(listOfNotNull(if (showName) s.title else null, day(e.date), left).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (length > 0 && position > 0) PhoneProgress(position.toFloat() / length, Modifier.padding(top = 7.dp))
        }
    }
}

/** "Today", "Yesterday", "Dec 12", or with the year when it's another one. */
private fun day(at: Long): String? {
    if (at <= 0) return null
    val then = java.util.Calendar.getInstance().apply { timeInMillis = at }; val now = java.util.Calendar.getInstance()
    fun same(c: java.util.Calendar) = c.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR) && c.get(java.util.Calendar.DAY_OF_YEAR) == then.get(java.util.Calendar.DAY_OF_YEAR)
    if (same(now)) return "Today"
    if (same((now.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_YEAR, -1) })) return "Yesterday"
    // Under a year old: the month says enough.
    val near = now.timeInMillis - at < 330L * 24 * 3600_000
    return java.text.SimpleDateFormat(if (near) "MMM d" else "MMM d, yyyy", java.util.Locale.getDefault()).format(java.util.Date(at))
}

@Composable
private fun ShowPage(s: Podcasts.Show, edge: androidx.compose.ui.unit.Dp) {
    val following = remember(Podcasts.version, s.id) { Podcasts.subscribed(s) }
    val episodes by produceState<List<Podcasts.Episode>?>(null, s.id) { value = runCatching { Podcasts.episodes(s) }.getOrDefault(emptyList()) }
    var shown by remember(s.id) { mutableStateOf(40) }
    val phone = !isWide
    LazyColumn(Modifier.fillMaxSize().then(if (phone) Modifier.topSafe() else Modifier), contentPadding = PaddingValues(start = edge, end = edge, top = 4.dp, bottom = (if (docked && !isTv && PodcastPlayer.episode != null) 96.dp else 4.dp) + LocalBottomInset.current),
        verticalArrangement = Arrangement.spacedBy(if (phone) 14.dp else 8.dp)) {
        item {
            if (phone) Row(Modifier.bleed(edge - 8.dp).fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) { PhoneBack { PodcastUi.open = null } }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Text("‹ Podcasts", color = Palette.muted, fontWeight = FontWeight.SemiBold, modifier = Modifier.card(RoundedCornerShape(8.dp)) { PodcastUi.open = null }.padding(6.dp))
            }
            // What's playing stays at hand on a show's page too (tablets: at the foot).
            if (isTv) PodcastBar(Modifier.padding(top = 10.dp))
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
private var sampleShows: List<Podcasts.Show>? = null
private var sampleEpisodes: List<Pair<Podcasts.Show, Podcasts.Episode>>? = null
/** Tests without internet: these shows and episodes, on [page], with [topic] chosen or [query] searched. */
internal fun podcastPageForTests(shows: List<Podcasts.Show>?, episodes: List<Pair<Podcasts.Show, Podcasts.Episode>>?, page: String = "discover", topic: String? = null, query: String = "") {
    sampleShows = shows; sampleEpisodes = episodes
    PodcastUi.page = page; PodcastUi.topic = topic; PodcastUi.query = query; PodcastUi.searched = query; PodcastUi.searching = query.isNotEmpty(); PodcastUi.open = null; PodcastUi.sheet = false
}
