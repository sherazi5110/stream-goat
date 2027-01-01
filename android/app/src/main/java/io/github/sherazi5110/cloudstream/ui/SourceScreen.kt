package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import io.github.sherazi5110.cloudstream.LastSource
import io.github.sherazi5110.cloudstream.MeasuredQuality
import io.github.sherazi5110.cloudstream.Ping
import io.github.sherazi5110.cloudstream.Playable
import io.github.sherazi5110.cloudstream.player.PlayerController
import kotlinx.coroutines.launch

/** How many sources of one extension are listed before "Show all": the other places to look stay close by. */
private const val FIRST = 6
/** How many extensions are offered before "more". */
private const val PLACES = 14

/** What the sources screen shows; from the player ([SourceScreen]), or made up in a test. */
internal class SourceState(
    val response: LoadResponse, val playable: Playable, val isEpisode: Boolean,
    /** The extension (or add-on) the title was opened from: its sources come first. */
    val from: String,
    val links: List<ExtractorLink>, val extensionOf: (ExtractorLink) -> String,
    val searching: Boolean, val error: String?,
    val places: List<PlayerController.Place>, val placeStates: Map<String, PlayerController.PlaceState>,
    /** The source this title last played with. */
    val last: ExtractorLink?,
)

/**
 * After Play: the sources to choose from. First those of the extension the title was opened from, then the other
 * extensions and add-ons to look in, one or all at once, and what they found.
 */
@Composable
internal fun SourceScreen(c: PlayerController, onPick: (ExtractorLink) -> Unit, onBack: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val redraw = c.debridChecked   // the ⚡ cached ones move up
    val links = c.ranked()
    SourceScreen(SourceState(c.response, c.playable, c.playables.size > 1, c.api.name, links, c::extensionOf, c.searching, c.searchError, c.places, c.placeStates,
        remember(links.size) { LastSource.find(c.api.name, c.response.url, links) }), c::look, c::lookAgain, onPick, onBack)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SourceScreen(s: SourceState, onLook: (List<PlayerController.Place>) -> Unit, onAgain: () -> Unit, onPick: (ExtractorLink) -> Unit, onBack: () -> Unit) {
    val info = rememberMetadata(s.response)
    val r = s.response
    val art = (if (io.github.sherazi5110.cloudstream.Metadata.artwork) info?.backdrop else null) ?: r.backgroundPosterUrl ?: s.playable.posterUrl ?: r.posterUrl
    val logo = r.logoUrl ?: info?.logo?.takeIf { io.github.sherazi5110.cloudstream.Metadata.artwork }
    val list = remember { SourceList(s.from) }
    // How fast each source answers, a few at a time.
    LaunchedEffect(s.links.size) { Ping.start(s.links.map { it.url to headersOf(it) }, limit = 200, stream = true) }

    FocusOverlay("sources") { trap ->
        BoxWithConstraints(Modifier.fillMaxSize().then(trap).background(Palette.background.copy(alpha = 1f))) {
            // TVs, tablets either way up and phones held sideways: the title on the left, the sources beside it.
            if (isTv || maxWidth >= 680.dp) {
                NetImage(art, Modifier.fillMaxSize(), r.posterHeaders, placeholder = false)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.75f)))).grain())
                val low = maxHeight < 480.dp
                Row(Modifier.fillMaxSize().playerSafe(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)) {
                    Box(Modifier.weight(0.4f).fillMaxHeight().padding(if (isTv) 28.dp else 12.dp)) {
                        RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", size = 46.dp, onClick = onBack)
                        Column(Modifier.align(Alignment.Center).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            var logoFailed by remember(logo) { mutableStateOf(false) }
                            if (logo != null && !logoFailed) coil3.compose.AsyncImage(logo, r.name, Modifier.fillMaxWidth(0.86f).heightIn(max = if (low) 70.dp else 130.dp),
                                contentScale = ContentScale.Fit, onError = { logoFailed = true })
                            else Text(r.name, style = if (low) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.displayMedium, color = Color.White,
                                textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            Text(subtitleOf(s), style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center,
                                maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
                        }
                    }
                    val shape = RoundedCornerShape(topStart = 26.dp)
                    Box(Modifier.weight(0.6f).fillMaxHeight().background(Palette.background.copy(alpha = 0.82f), shape)) {
                        Sources(s, list, if (isTv) 28.dp else 18.dp, onLook, onAgain, onPick)
                    }
                }
            } else {
                val hero = (maxHeight * 0.36f).coerceIn(190.dp, 330.dp)
                Sources(s, list, 16.dp, onLook, onAgain, onPick, hero = {
                    Box(Modifier.fillMaxWidth().height(hero)) {
                        NetImage(art, Modifier.fillMaxSize(), r.posterHeaders, alignment = Alignment.TopCenter, placeholder = false)
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.35f to Color.Transparent,
                            1f to Palette.background.copy(alpha = 1f))).grain())
                        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 6.dp)) {
                            val p = s.playable
                            if (s.isEpisode) codeOf(p)?.let { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                            Text(if (s.isEpisode) p.name?.takeIf { it.isNotBlank() } ?: p.label else r.name, style = MaterialTheme.typography.headlineSmall, color = Palette.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(if (s.isEpisode) r.name else subtitleOf(s), style = MaterialTheme.typography.bodyMedium, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                })
                RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", Modifier.topSafe().padding(12.dp), size = 46.dp, onClick = onBack)
            }
        }
    }
}

private fun codeOf(p: Playable): String? = listOfNotNull(p.season?.let { "S$it" }, p.episode?.let { "E$it" }).joinToString(" ").ifBlank { null }

/** "S1 E1 · Long Day's Journey Into Night", or a film's year. */
private fun subtitleOf(s: SourceState): String =
    if (s.isEpisode) listOfNotNull(codeOf(s.playable), s.playable.name?.takeIf { it.isNotBlank() }).joinToString(" · ").ifBlank { s.playable.label }
    else s.response.year?.toString() ?: s.from

private fun headersOf(l: ExtractorLink) = l.headers + listOfNotNull(l.referer.takeIf { it.isNotBlank() }?.let { "Referer" to it })

/** What's chosen on the screen: it outlives the lists being drawn again. */
private class SourceList(val from: String) {
    /** Only this extension's sources; null: everything. */
    var only by mutableStateOf<String?>(null)
    var filters by mutableStateOf(false)
    var tags by mutableStateOf(emptySet<String>())
    var fastest by mutableStateOf(false)
    var open by mutableStateOf(emptySet<String>())
    var allPlaces by mutableStateOf(false)
}

private class SourceRow(val link: ExtractorLink, val tags: List<String>, val head: String, val detail: String?)

private fun rowOf(l: ExtractorLink): SourceRow {
    val q = MeasuredQuality.get(l.url) ?: l.quality
    // An add-on's stream is "its name · the file, size and seeders": the first part is the title, the rest under it.
    val name = l.name.trim()
    val cut = listOf(name.indexOf(" · "), name.indexOf('\n')).filter { it > 0 }.minOrNull()
    return SourceRow(l, SourceFilters.tags(name + " " + l.source, q), if (cut == null) name else name.take(cut).trim(), cut?.let { name.drop(it).trim(' ', '·', '\n') }?.ifBlank { null })
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun Sources(s: SourceState, list: SourceList, edge: Dp, onLook: (List<PlayerController.Place>) -> Unit, onAgain: () -> Unit, onPick: (ExtractorLink) -> Unit,
                    hero: (@Composable () -> Unit)? = null) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val cache = remember { HashMap<String, SourceRow>() }
    val rows = s.links.map { l -> cache.getOrPut(l.url + "|" + (MeasuredQuality.get(l.url) ?: l.quality)) { rowOf(l) } }
    val shown = rows.filter { r -> list.tags.all { it in r.tags } }.let { l -> if (list.fastest) l.sortedBy { Ping.order(it.link.url) } else l }
    val groups = shown.groupBy { s.extensionOf(it.link) }
    // Its own first, then a Stremio title's add-ons, then the other places, in the order they answered.
    val names = (listOf(s.from) + rows.map { s.extensionOf(it.link) }).distinct()
    val elsewhere = s.places.map { it.name }.toSet()
    val own = names.filter { it !in elsewhere && (it == s.from && (groups[it] != null || names.none { n -> n != s.from && n !in elsewhere }) || it != s.from) }
    val others = names.filter { it in elsewhere }
    if (list.only != null && list.only !in names) list.only = null

    // The remote starts on the first source when it comes, unless it has been moved meanwhile.
    val start = remember { FocusRequester() }; val again = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }; var moved by remember { mutableStateOf(false) }
    val startUrl = remember(shown.isNotEmpty()) { (s.last?.takeIf { l -> shown.any { it.link.url == l.url } } ?: own.firstNotNullOfOrNull { groups[it]?.firstOrNull()?.link })?.url }
    LaunchedEffect(startUrl) {
        if (!isTv || moved) return@LaunchedEffect
        kotlinx.coroutines.delay(40)
        runCatching { if (startUrl != null) start.requestFocus() else again.requestFocus() }
    }

    fun LazyListScope.source(r: SourceRow, group: String, last: Boolean = false) = item(key = group + "|" + r.link.url + if (last) "|last" else "", contentType = "source") {
        Row(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = null).padding(horizontal = edge, vertical = 4.dp).fillMaxWidth()
            .then(if (r.link.url == startUrl && (last || s.last?.url != startUrl)) Modifier.focusRequester(start) else Modifier)
            .card(RoundedCornerShape(14.dp), focusScale = 1.01f) { onPick(r.link) }
            .background(Palette.surfaceHigh.copy(alpha = 0.72f), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (last) Text("Last played", style = MaterialTheme.typography.labelSmall, color = Palette.accentText, modifier = Modifier.padding(bottom = 3.dp))
                Text(r.head, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                r.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(top = 3.dp)) }
                val extra = listOfNotNull(r.link.source.takeIf { it.isNotBlank() && it != r.head && it != group }, if (r.link.isM3u8) "HLS" else null, debridTag(r.link))
                if (r.tags.isNotEmpty() || extra.isNotEmpty()) FlowRow(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    (r.tags + extra).forEach { t ->
                        val on = t in list.tags
                        Text(t, style = MaterialTheme.typography.labelSmall, color = if (on) Palette.onAccent else Palette.text.copy(alpha = 0.85f), modifier = Modifier
                            .background(if (on) Palette.accent else Palette.text.copy(alpha = 0.1f), RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 3.dp))
                    }
                }
            }
            PingBadge(Ping.results[r.link.url], Modifier.padding(start = 10.dp), strict = true)
        }
    }

    fun LazyListScope.group(name: String, whole: Boolean) {
        val all = groups[name].orEmpty()
        val busy = s.placeStates[name] == PlayerController.PlaceState.SEARCHING || name == s.from && s.searching
        item(key = "head|$name", contentType = "head") {
            Row(Modifier.padding(start = edge + 2.dp, end = edge, top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (all.isNotEmpty()) Text("  ${all.size}", style = MaterialTheme.typography.titleMedium, color = Palette.muted)
                if (busy) CircularProgressIndicator(Modifier.padding(start = 10.dp).size(15.dp), color = Palette.accent, strokeWidth = 2.dp)
            }
        }
        if (all.isEmpty()) item(key = "none|$name") {
            Text(when {
                list.tags.isNotEmpty() && rows.any { s.extensionOf(it.link) == name } -> "None with these filters."
                busy -> "Looking for sources…"
                name == s.from -> s.error ?: "No sources found here."
                else -> "No sources found."
            }, style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.padding(horizontal = edge + 2.dp, vertical = 8.dp))
        }
        val cut = !whole && name !in list.open && all.size > FIRST + 2
        (if (cut) all.take(FIRST) else all).forEach { source(it, name) }
        if (cut) item(key = "more|$name") {
            Box(Modifier.padding(horizontal = edge, vertical = 6.dp)) { PillButton("Show all ${all.size}", null, primary = false, compact = true) { list.open += name } }
        }
    }

    LazyColumn(Modifier.fillMaxSize().onFocusChanged { if (inside && it.hasFocus) moved = moved || shown.isNotEmpty(); inside = it.hasFocus }, state = state,
        contentPadding = PaddingValues(top = if (hero == null) 8.dp else 0.dp, bottom = if (isTv) 40.dp else 56.dp)) {
        hero?.let { item(key = "hero") { it() } }
        stickyHeader(key = "bar") {
            // Phones: the bar stays at the top as the picture scrolls away, clear of the clock.
            val stuck by remember { androidx.compose.runtime.derivedStateOf { hero != null && state.firstVisibleItemIndex > 0 } }
            Column(Modifier.fillMaxWidth().then(if (stuck) Modifier.background(Palette.background.copy(alpha = 1f)).topSafe().padding(start = 62.dp) else Modifier)) {
                LazyRow(Modifier.fillMaxWidth().focusGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                    contentPadding = PaddingValues(start = if (stuck) 4.dp else edge, end = edge, top = 10.dp, bottom = 8.dp)) {
                    item(key = "\u0000again") {
                        Box(Modifier.focusRequester(again).card(RoundedCornerShape(50), focusScale = 1f) { onAgain() }.background(Palette.surfaceHigh, RoundedCornerShape(50))
                            .padding(horizontal = 16.dp, vertical = 10.dp)) { Icon(Icons.Filled.Refresh, "Look again", tint = Palette.text, modifier = Modifier.size(20.dp)) }
                    }
                    item(key = "\u0000all") { Chip("All", list.only == null) { list.only = null } }
                    val chips = (own + others).filter { n -> rows.any { s.extensionOf(it.link) == n } || n == s.from && own.size == 1 }
                    items(chips.size, key = { chips[it] }) { i -> Chip(chips[i], list.only == chips[i]) { list.only = if (list.only == chips[i]) null else chips[i] } }
                    if (rows.size > 1) item(key = "\u0000filter") {
                        Chip("Filter" + if (list.tags.isEmpty()) "" else " · ${list.tags.size}", list.filters || list.tags.isNotEmpty(), icon = Icons.Filled.FilterList) { list.filters = !list.filters }
                    }
                }
                if (list.filters) LazyRow(Modifier.fillMaxWidth().focusGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(start = edge, end = edge, bottom = 8.dp)) {
                    item(key = "\u0000fast") { Chip("⚡ Fastest first", list.fastest, compact = true) { list.fastest = !list.fastest } }
                    val tags = SourceFilters.chips(rows.map { it.tags })
                    items(tags.size, key = { tags[it] }) { i -> val t = tags[i]; Chip(t, t in list.tags, compact = true) { list.tags = if (t in list.tags) list.tags - t else list.tags + t } }
                }
            }
        }
        val only = list.only
        if (only != null) group(only, whole = true)
        else {
            s.last?.let { l -> rows.firstOrNull { it.link.url == l.url } }?.takeIf { it in shown }?.let { source(it, s.extensionOf(it.link), last = true) }
            own.forEach { group(it, whole = false) }
        }
        if (s.places.isNotEmpty()) item(key = "places") {
            PlacesToLook(s, rows, edge, list) { where ->
                // One place: when it already found something, its chip shows only that; else it's searched (again).
                val one = where.singleOrNull()?.name
                if (one != null && others.contains(one)) { list.only = one; scope.launch { state.scrollToItem(if (hero == null) 0 else 1) } }
                else { list.only = null; onLook(where) }
            }
        }
        if (only == null) others.forEach { group(it, whole = false) }
    }
}

/** The other extensions and add-ons: all of them at once, or one. Each shows how its search went. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlacesToLook(s: SourceState, rows: List<SourceRow>, edge: Dp, list: SourceList, onPick: (List<PlayerController.Place>) -> Unit) {
    val (extensions, addons) = s.places.partition { it.kind == PlayerController.Place.Kind.EXTENSION }
    val counts = rows.groupingBy { s.extensionOf(it.link) }.eachCount()
    val searching = s.places.count { s.placeStates[it.name] == PlayerController.PlaceState.SEARCHING }
    Column(Modifier.padding(start = edge, end = edge, top = 20.dp, bottom = 6.dp).fillMaxWidth().background(Palette.surfaceHigh.copy(alpha = 0.45f), RoundedCornerShape(18.dp)).padding(16.dp)) {
        Text("Look in more places", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (searching > 0) Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(13.dp), color = Palette.accent, strokeWidth = 2.dp)
            Text("  Searching $searching of ${s.places.count { it.name in s.placeStates }}…", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
        }
        @Composable
        fun part(title: String, all: String, where: List<PlayerController.Place>) {
            if (where.isEmpty()) return
            Text(title, style = MaterialTheme.typography.labelLarge, color = Palette.muted, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (where.size > 1) PillButton(all, Icons.Filled.Search, compact = true) { onPick(where) }
                val cut = !list.allPlaces && where.size > PLACES + 2
                (if (cut) where.take(PLACES) else where).forEach { p ->
                    val n = counts[p.name] ?: 0
                    val label = p.name + when {
                        n > 0 -> " · $n"
                        s.placeStates[p.name] == PlayerController.PlaceState.SEARCHING -> " …"
                        s.placeStates[p.name] == PlayerController.PlaceState.FAILED -> " · no answer"
                        s.placeStates[p.name] == PlayerController.PlaceState.DONE -> " · none"
                        else -> ""
                    }
                    Chip(label, list.only == p.name, compact = true, icon = if (n > 0) Icons.Filled.Check else null) { onPick(listOf(p)) }
                }
                if (cut) Chip("${where.size - PLACES} more…", false, compact = true) { list.allPlaces = true }
            }
        }
        part("Extensions", "Search all extensions", extensions)
        part("Add-ons", "Search all add-ons", addons)
    }
}
