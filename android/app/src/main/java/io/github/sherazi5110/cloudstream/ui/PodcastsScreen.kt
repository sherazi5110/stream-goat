package io.github.sherazi5110.cloudstream.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
    var genre by mutableStateOf<String?>(null)
    /** The player panel open (half the screen) or folded to a bar. */
    var playerOpen by mutableStateOf(true)
}

/**
 * Podcasts: Discover (for you, top podcasts, by genre), Following, History and search; a show's page with Follow and
 * its episodes; and the player on half the screen (beside the list on tablets and TVs, under it on phones), its top
 * half the live subtitles.
 */
@Composable
fun PodcastsScreen() {
    val wide = isWide
    val playing = PodcastPlayer.episode != null
    val panel = playing && PodcastUi.playerOpen
    BackHandler(enabled = PodcastUi.open != null) { PodcastUi.open = null }
    if (wide) Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.weight(1f)) { Browse() }
            if (playing && !panel) PodcastBar()
        }
        if (panel) PlayerPanel(Modifier.weight(1f).fillMaxHeight().padding(start = 8.dp, end = 24.dp, bottom = 16.dp, top = 8.dp))
    } else Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) { Browse() }
        if (panel) PlayerPanel(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp))
        else if (playing) PodcastBar()
    }
}

// ---------------------------------------------------------------- browsing

@Composable
private fun Browse() {
    val edge = if (isWide) 32.dp else 16.dp
    PodcastUi.open?.let { ShowPage(it, edge); return }
    val version = Podcasts.version
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(horizontal = edge, vertical = 12.dp)) {
                Text("Podcasts", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("discover" to "Discover", "following" to "Following", "history" to "History").forEach { (k, l) ->
                        Chip(l, PodcastUi.page == k && PodcastUi.searched.isBlank(), compact = true) { PodcastUi.page = k; PodcastUi.searched = ""; PodcastUi.query = "" }
                    }
                }
                OutlinedTextField(PodcastUi.query, { PodcastUi.query = it; if (it.isBlank()) PodcastUi.searched = "" }, singleLine = true,
                    placeholder = { Text("Search podcasts") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { PodcastUi.searched = PodcastUi.query.trim() }),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp).remoteStop().dpadLeaves())
            }
        }
        when {
            PodcastUi.searched.isNotBlank() -> item(key = "search|${PodcastUi.searched}") { SearchResults(PodcastUi.searched, edge) }
            PodcastUi.page == "following" -> item(key = "following|$version") { Following(edge) }
            PodcastUi.page == "history" -> item(key = "history|$version") { History(edge) }
            else -> item(key = "discover") { Discover(edge) }
        }
    }
}

@Composable
private fun SearchResults(term: String, edge: androidx.compose.ui.unit.Dp) {
    val results by produceState<List<Podcasts.Show>?>(null, term) { value = runCatching { Podcasts.search(term) }.getOrDefault(emptyList()) }
    val r = results
    when {
        r == null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { Spinner() }
        r.isEmpty() -> EmptyState("No podcasts found", "Try another name or topic.")
        else -> ShowGrid(r, edge)
    }
}

@Composable
private fun Discover(edge: androidx.compose.ui.unit.Dp) {
    val forYou by produceState<List<Pair<String, List<Podcasts.Show>>>>(emptyList(), Podcasts.version) {
        value = runCatching { Podcasts.recommendations() }.getOrDefault(emptyList())
    }
    val top by produceState<List<Podcasts.Show>?>(null) { value = runCatching { Podcasts.top() }.getOrDefault(emptyList()) }
    Column {
        // Continue listening: the episodes you stopped partway through.
        val going = remember(Podcasts.version) { Podcasts.history().filter { !it.finished && it.position > 30_000 }.take(10) }
        if (going.isNotEmpty()) {
            SectionTitle("Continue listening", Modifier.padding(horizontal = edge, vertical = 6.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(going, key = { it.episode.guid }) { l -> ContinueCard(l) }
            }
        }
        forYou.forEach { (title, shows) -> ShowShelf(title, shows, edge) }
        when (val t = top) {
            null -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { Spinner() }
            else -> if (t.isNotEmpty()) ShowShelf("Top podcasts", t, edge)
        }
        SectionTitle("Browse by genre", Modifier.padding(horizontal = edge, vertical = 6.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Podcasts.genres, key = { it.first }) { (id, name) -> Chip(name, PodcastUi.genre == id, compact = true) { PodcastUi.genre = if (PodcastUi.genre == id) null else id } }
        }
        PodcastUi.genre?.let { g ->
            val shows by produceState<List<Podcasts.Show>?>(null, g) { value = runCatching { Podcasts.top(g) }.getOrDefault(emptyList()) }
            when (val s = shows) {
                null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Spinner() }
                else -> ShowGrid(s, edge)
            }
        }
    }
}

@Composable
private fun Following(edge: androidx.compose.ui.unit.Dp) {
    val subs = remember(Podcasts.version) { Podcasts.subscriptions() }
    if (subs.isEmpty()) { EmptyState("You don't follow any podcasts yet", "Open a podcast and tap Follow: its new episodes show here."); return }
    // New episodes: the latest from each show you follow, newest first.
    val latest by produceState<List<Pair<Podcasts.Show, Podcasts.Episode>>?>(null, subs) {
        value = kotlinx.coroutines.coroutineScope {
            subs.map { s -> async { runCatching { Podcasts.episodes(s).take(3).map { s to it } }.getOrDefault(emptyList()) } }.awaitAll()
        }.flatten().sortedByDescending { it.second.date }.take(30)
    }
    Column {
        ShowShelf("Following", subs, edge)
        SectionTitle("New episodes", Modifier.padding(horizontal = edge, vertical = 6.dp))
        when (val l = latest) {
            null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Spinner() }
            else -> Column(Modifier.padding(horizontal = edge)) { l.forEach { (s, e) -> EpisodeRow(s, e, showName = true) } }
        }
    }
}

@Composable
private fun History(edge: androidx.compose.ui.unit.Dp) {
    val list = remember(Podcasts.version) { Podcasts.history() }
    if (list.isEmpty()) { EmptyState("Nothing listened to yet", "Episodes you play show here, with where you stopped."); return }
    Column(Modifier.padding(horizontal = edge)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${list.size} episodes", color = Palette.muted, modifier = Modifier.weight(1f))
            PillButton("Clear", null, primary = false, compact = true) { Confirm.ask("Clear listening history?", "Where you stopped in each episode is forgotten too.", "Clear") { Podcasts.clearHistory() } }
        }
        list.forEach { l -> EpisodeRow(l.show, l.episode, showName = true) }
    }
}

@Composable
private fun ShowShelf(title: String, shows: List<Podcasts.Show>, edge: androidx.compose.ui.unit.Dp) {
    if (shows.isEmpty()) return
    SectionTitle(title, Modifier.padding(horizontal = edge, vertical = 6.dp))
    LazyRow(contentPadding = PaddingValues(horizontal = edge, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(shows, key = { it.id }) { s -> ShowCard(s) }
    }
}

@Composable
private fun ShowGrid(shows: List<Podcasts.Show>, edge: androidx.compose.ui.unit.Dp) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = edge)) {
        val per = ((maxWidth.value + 14) / 164).toInt().coerceAtLeast(2)
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            shows.chunked(per).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { row.forEach { ShowCard(it) } }
            }
        }
    }
}

@Composable
private fun ShowCard(s: Podcasts.Show) {
    Column(Modifier.width(150.dp)) {
        NetImage(s.artwork, Modifier.size(150.dp).clip(RoundedCornerShape(14.dp)).card(RoundedCornerShape(14.dp)) { PodcastUi.open = s })
        Text(s.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp))
        Text(s.author, style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ContinueCard(l: Podcasts.Listen) {
    Row(Modifier.width(320.dp).clip(RoundedCornerShape(14.dp)).background(Palette.surface).card(RoundedCornerShape(14.dp)) { PodcastUi.playerOpen = true; PodcastPlayer.play(l.show, l.episode) }
        .padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        NetImage(l.episode.image ?: l.show.artwork, Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)))
        Column(Modifier.padding(start = 10.dp).weight(1f)) {
            Text(l.episode.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${time(l.duration - l.position)} left · ${l.show.title}", style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (l.duration > 0) Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(3.dp).background(Palette.outline, RoundedCornerShape(2.dp))) {
                Box(Modifier.fillMaxWidth((l.position.toFloat() / l.duration).coerceIn(0f, 1f)).height(3.dp).background(Palette.accent, RoundedCornerShape(2.dp)))
            }
        }
    }
}

@Composable
private fun ShowPage(s: Podcasts.Show, edge: androidx.compose.ui.unit.Dp) {
    val version = Podcasts.version
    val following = remember(version, s.id) { Podcasts.subscribed(s) }
    val episodes by produceState<List<Podcasts.Episode>?>(null, s.id) { value = runCatching { Podcasts.episodes(s) }.getOrDefault(emptyList()) }
    var shown by remember(s.id) { mutableStateOf(40) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = edge, vertical = 12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconAction(Icons.Filled.KeyboardArrowUp, "Back") { PodcastUi.open = null }
                Text("Podcasts", color = Palette.muted)
            }
            Row(Modifier.padding(top = 8.dp)) {
                NetImage(s.artwork, Modifier.size(if (isWide) 180.dp else 120.dp).clip(RoundedCornerShape(16.dp)))
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    Text(s.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(s.author, s.genre).joinToString(" · "), color = Palette.muted, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(12.dp))
                    PillButton(if (following) "Following" else "Follow", if (following) Icons.Filled.Check else null, primary = !following, compact = true) {
                        Podcasts.toggleSubscription(s)
                    }
                }
            }
            if (episodes != null) Podcasts.description(s)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.text.copy(alpha = 0.85f), maxLines = 5, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 12.dp))
            }
            SectionTitle("Episodes", Modifier.padding(top = 14.dp, bottom = 4.dp))
        }
        when (val e = episodes) {
            null -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Spinner() } }
            else -> {
                if (e.isEmpty()) item { Text("This podcast's feed has no episodes to play.", color = Palette.muted) }
                items(e.take(shown), key = { it.guid }) { ep -> EpisodeRow(s, ep, showName = false) }
                if (e.size > shown) item { PillButton("More episodes", null, primary = false, compact = true, modifier = Modifier.padding(top = 8.dp)) { shown += 40 } }
            }
        }
    }
}

@Composable
private fun EpisodeRow(s: Podcasts.Show, e: Podcasts.Episode, showName: Boolean) {
    val current = PodcastPlayer.episode?.guid == e.guid
    val pos = remember(Podcasts.version, e.guid) { Podcasts.positionOf(e) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp))
        .background(if (current) Palette.accent.copy(alpha = 0.14f) else Palette.surface)
        .card(RoundedCornerShape(12.dp), focusScale = 1.01f) { PodcastUi.playerOpen = true; if (current) PodcastPlayer.toggle() else PodcastPlayer.play(s, e) }
        .padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        NetImage(e.image ?: s.artwork, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
        Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
            if (showName) Text(s.title, style = MaterialTheme.typography.labelSmall, color = Palette.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(e.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val date = if (e.date > 0) java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(e.date)) else null
            val length = e.durationSec.takeIf { it > 0 }?.let { time(it * 1000) }
            val left = if (pos > 30_000 && e.durationSec > 0) "${time(e.durationSec * 1000 - pos)} left" else null
            Text(listOfNotNull(date, length, left).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = Palette.muted)
        }
        Icon(if (current && PodcastPlayer.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (current && PodcastPlayer.playing) "Pause" else "Play",
            tint = Palette.accent, modifier = Modifier.size(28.dp))
    }
}

private fun time(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

// ---------------------------------------------------------------- the player

/** Folded player: one line at the bottom; tap opens the half-screen player. */
@Composable
private fun PodcastBar() {
    val e = PodcastPlayer.episode ?: return
    Row(Modifier.fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(14.dp)).background(Palette.surfaceHigh)
        .card(RoundedCornerShape(14.dp), focusScale = 1.01f) { PodcastUi.playerOpen = true }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        NetImage(e.image ?: PodcastPlayer.show?.artwork, Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)))
        Text(e.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 10.dp).weight(1f))
        IconAction(if (PodcastPlayer.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play/pause") { PodcastPlayer.toggle() }
        IconAction(Icons.Filled.KeyboardArrowUp, "Open player") { PodcastUi.playerOpen = true }
        IconAction(Icons.Filled.Close, "Stop") { PodcastPlayer.close() }
    }
}

/**
 * The player on half the screen: on top the live subtitles (the line being spoken large, the ones before it fading
 * above), not the episode's artwork; below, the episode, the timeline and the controls.
 */
@Composable
private fun PlayerPanel(modifier: Modifier) {
    val e = PodcastPlayer.episode ?: return
    val s = PodcastPlayer.show
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(Palette.surface).border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(22.dp)).padding(16.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth()) { LiveSubtitles() }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            NetImage(e.image ?: s?.artwork, Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)))
            Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
                Text(e.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s?.title.orEmpty(), style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconAction(Icons.Filled.KeyboardArrowDown, "Fold the player") { PodcastUi.playerOpen = false }
            IconAction(Icons.Filled.Close, "Stop") { PodcastPlayer.close() }
        }
        val dur = PodcastPlayer.duration
        var drag by remember { mutableStateOf<Float?>(null) }
        Slider(value = drag ?: if (dur > 0) (PodcastPlayer.position.toFloat() / dur).coerceIn(0f, 1f) else 0f,
            onValueChange = { drag = it }, onValueChangeFinished = { drag?.let { PodcastPlayer.seekTo((it * dur).toLong()) }; drag = null },
            colors = SliderDefaults.colors(thumbColor = Palette.accent, activeTrackColor = Palette.accent), modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(time(PodcastPlayer.position), style = MaterialTheme.typography.labelSmall, color = Palette.muted)
            Spacer(Modifier.weight(1f))
            Text(if (dur > 0) time(dur) else "", style = MaterialTheme.typography.labelSmall, color = Palette.muted)
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            var speedMenu by remember { mutableStateOf(false) }
            Box {
                Chip("${PodcastPlayer.speed}x", false, compact = true) { speedMenu = true }
                DropdownMenu(speedMenu, { speedMenu = false }) {
                    listOf(0.8f, 1f, 1.2f, 1.5f, 1.75f, 2f).forEach { r -> DropdownMenuItem(text = { Text("${r}x") }, onClick = { PodcastPlayer.setRate(r); speedMenu = false }) }
                }
            }
            IconAction(Icons.Filled.Replay10, "Back 10 seconds") { PodcastPlayer.skip(-10_000) }
            Box(Modifier.size(60.dp).clip(RoundedCornerShape(50)).background(Palette.accentBrush).card(RoundedCornerShape(50)) { PodcastPlayer.toggle() },
                contentAlignment = Alignment.Center) {
                if (PodcastPlayer.loading) Spinner(Modifier.size(26.dp))
                else Icon(if (PodcastPlayer.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (PodcastPlayer.playing) "Pause" else "Play",
                    tint = Color.White, modifier = Modifier.size(34.dp))
            }
            IconAction(Icons.Filled.Forward30, "Forward 30 seconds") { PodcastPlayer.skip(30_000) }
            SubtitleChooser()
        }
        PodcastPlayer.error?.let { Text(it, color = Palette.accent, style = MaterialTheme.typography.bodySmall) }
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
    if (!PodcastPlayer.subtitlesOn) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.ClosedCaption, null, tint = Palette.muted, modifier = Modifier.size(40.dp))
            Text("Live subtitles", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            Text("Turn on CC to see what's said as it's said, in its own language or translated. Uses your own AI key (Settings → Metadata & integrations).",
                style = MaterialTheme.typography.bodySmall, color = Palette.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            PillButton("Turn on", Icons.Filled.ClosedCaption, compact = true) { PodcastPlayer.setSubtitles(true, null) }
        }
        return
    }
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
    LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
        items(cues.size, key = { cues[it].start }) { i ->
            val distance = i - now
            Text(cues[i].text, fontSize = if (i == now) 24.sp else 18.sp, fontWeight = if (i == now) FontWeight.Bold else FontWeight.Medium,
                color = Color.White.copy(alpha = when { i == now -> 1f; distance < 0 -> (0.55f + distance * 0.12f).coerceAtLeast(0.2f); else -> 0.3f }),
                modifier = Modifier.fillMaxWidth().card(RoundedCornerShape(8.dp), focusScale = 1f) { PodcastPlayer.seekTo(cues[i].start) }.padding(4.dp))
        }
    }
}
