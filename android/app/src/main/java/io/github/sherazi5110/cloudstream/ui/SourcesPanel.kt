// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.utils.ExtractorLink
import io.github.sherazi5110.cloudstream.player.PlayerController

/**
 * What the sources panel can filter on, read from each source's name: languages (Hindi, English, Tamil…, also
 * written "Hin", "Eng"), "Dual audio" / "Multi audio", and quality (4K, 1080p…).
 */
object SourceFilters {
    private val languages = linkedMapOf(
        "Hindi" to listOf("hindi", "hin"), "English" to listOf("english", "eng"), "Tamil" to listOf("tamil", "tam"),
        "Telugu" to listOf("telugu", "tel"), "Malayalam" to listOf("malayalam", "mal"), "Kannada" to listOf("kannada", "kan"),
        "Bengali" to listOf("bengali", "bangla", "ben"), "Urdu" to listOf("urdu"), "Punjabi" to listOf("punjabi"),
        "Marathi" to listOf("marathi"), "Gujarati" to listOf("gujarati"), "Japanese" to listOf("japanese", "jpn", "jap"),
        "Korean" to listOf("korean", "kor"), "Chinese" to listOf("chinese", "mandarin", "cantonese"), "Spanish" to listOf("spanish", "español", "latino", "spa"),
        "French" to listOf("french", "français", "fre", "fra"), "German" to listOf("german", "deutsch", "ger", "deu"),
        "Italian" to listOf("italian", "ita"), "Portuguese" to listOf("portuguese", "português", "por"), "Arabic" to listOf("arabic", "ara"),
        "Turkish" to listOf("turkish", "tur"), "Russian" to listOf("russian", "rus"), "Indonesian" to listOf("indonesian"),
        "Thai" to listOf("thai"), "Vietnamese" to listOf("vietnamese"), "Polish" to listOf("polish", "polski"),
    )
    private val flags = listOf("IN" to "Hindi", "GB" to "English", "US" to "English", "PK" to "Urdu", "JP" to "Japanese", "KR" to "Korean", "CN" to "Chinese",
        "ES" to "Spanish", "MX" to "Spanish", "FR" to "French", "DE" to "German", "IT" to "Italian", "PT" to "Portuguese", "BR" to "Portuguese", "SA" to "Arabic", "TR" to "Turkish",
        "RU" to "Russian", "ID" to "Indonesian", "TH" to "Thai", "VN" to "Vietnamese", "PL" to "Polish").map { (c, l) -> c.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") to l }
    private val wordsOf = Regex("[\\p{L}\\p{N}]+")
    private val qualityInName = Regex("(?i)\\b(4k|2160p|1440p|1080p|720p|576p|480p|360p)\\b")

    /** The filter tags of a source: its languages, audio kind and quality. */
    fun tags(name: String, quality: Int): List<String> {
        val words = wordsOf.findAll(name.lowercase()).map { it.value }.toSet()
        val out = mutableListOf<String>()
        languages.forEach { (lang, keys) -> if (keys.any { it in words }) out += lang }
        // Add-ons often say the languages with flags: "🇮🇳 / 🇬🇧".
        if ('\uD83C' in name) flags.forEach { (flag, lang) -> if (lang !in out && flag in name) out += lang }
        if ("dual" in words) out += "Dual audio"
        if ("multi" in words) out += "Multi audio"
        quality(name, quality)?.let { out += it }
        return out
    }

    fun quality(name: String, quality: Int): String? = when {
        quality >= 2160 -> "4K"
        quality > 0 && quality != 400 -> "${quality}p"   // 400: CloudStream's "unknown"
        else -> qualityInName.find(name)?.value?.lowercase()?.let { if (it == "4k" || it == "2160p") "4K" else it }
    }

    /** Every word of [query] appears somewhere in [text] (case ignored): "hindi 1080" finds "… Hindi … 1080p …". */
    fun matches(text: String, query: String): Boolean {
        val t = text.lowercase()
        return query.lowercase().split(' ').filter { it.isNotBlank() }.all { it in t }
    }

    /** Chips to offer: languages first (most sources first), then qualities best first. */
    fun chips(all: List<List<String>>): List<String> {
        val counts = all.flatten().groupingBy { it }.eachCount()
        val order = listOf("4K", "1440p", "1080p", "720p", "576p", "480p", "360p")
        val (q, other) = counts.keys.partition { it in order }
        return other.sortedByDescending { counts[it] } + q.sortedBy { order.indexOf(it) }
    }
}

/**
 * Sources, from the bottom of the screen: every source's whole name (nothing cut off), a search box ("hindi",
 * "1080", a server's name) and chips for the languages and qualities found in the names.
 */
@Composable
fun SourcesPanel(c: PlayerController, onClose: () -> Unit, onExternal: (() -> Unit)? = null) =
    SourcesPanel(c.ranked().filter { l -> c.onlyFrom == null || c.extensionOf(l) == c.onlyFrom }, c.current?.url, c.searching,
        onPick = { c.play(it) }, onClose = onClose, onExternal = onExternal.takeIf { c.current != null }) { OtherExtensions(c) }

/** Top of the source list: look for this title in every other extension, or one of them (fewer, so quicker). */
@Composable
private fun OtherExtensions(c: PlayerController) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton("Search all extensions", Icons.Filled.Search, primary = false, compact = true) { c.searchOthers(c.otherExtensions()) }
        Box {
            PillButton("From one extension ▾", null, primary = false, compact = true) { menu = true }
            androidx.compose.material3.DropdownMenu(menu, onDismissRequest = { menu = false }) {
                c.otherExtensions().forEach { api ->
                    androidx.compose.material3.DropdownMenuItem(text = { Text(api.name) }, onClick = { menu = false; c.searchOthers(listOf(api)) })
                }
            }
        }
        c.otherSearch?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.accentText, maxLines = 1, modifier = Modifier.weight(1f, fill = false)) }
    }
    // Once other extensions added sources: one chip per extension, to see only its sources.
    val names = (listOf(c.api.name) + c.links.map { c.extensionOf(it) }).distinct().filter { n -> c.links.any { c.extensionOf(it) == n } }
    if (names.size > 1) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(top = 8.dp)) {
        item { Chip("All", c.onlyFrom == null, compact = true) { c.onlyFrom = null; c.filterChosen = true } }
        items(names) { n ->
            val count = c.links.count { c.extensionOf(it) == n }
            Chip("$n · $count", c.onlyFrom == n, compact = true) { c.onlyFrom = if (c.onlyFrom == n) null else n; c.filterChosen = true }
        }
    }
}

/** For a torrent with a debrid service signed in: "⚡ Cached" (plays at once), "Not ready" (downloading there first) or the service's name. */
@Composable
internal fun debridTag(l: ExtractorLink): String? {
    val d = io.github.sherazi5110.cloudstream.Debrid
    @Suppress("UNUSED_VARIABLE") val redraw = d.cacheVersion
    if (!d.active || !io.github.sherazi5110.cloudstream.Torrents.isTorrent(l)) return null
    return when (d.hashOf(l.url)?.let { d.isCached(it) }) {
        true -> "⚡ Cached"
        false -> "Not ready on ${d.kind?.label}"
        null -> d.kind?.label
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SourcesPanel(all: List<ExtractorLink>, currentUrl: String?, searching: Boolean, onPick: (ExtractorLink) -> Unit, onClose: () -> Unit,
                 /** "Another app": hands the source playing now to another player. */
                 onExternal: (() -> Unit)? = null,
                 header: @Composable () -> Unit = {}) {
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    data class Row(val link: ExtractorLink, val tags: List<String>, val text: String)
    val rows = remember(all.size, all.firstOrNull()?.url) {
        all.map { l ->
            // A source that already played here shows the quality the player measured, not the extension's label.
            val q = io.github.sherazi5110.cloudstream.MeasuredQuality.get(l.url) ?: l.quality
            Row(l, SourceFilters.tags(l.name + " " + l.source, q), listOf(l.name, l.source, SourceFilters.quality(l.name, q).orEmpty()).joinToString(" "))
        }
    }
    val chips = remember(rows) { SourceFilters.chips(rows.map { it.tags }) }
    // How fast each stream answers (#156), measured while the list is open, a few at a time.
    LaunchedEffect(rows.size) {
        io.github.sherazi5110.cloudstream.Ping.start(rows.map { r ->
            r.link.url to (r.link.headers + listOfNotNull(r.link.referer.takeIf { it.isNotBlank() }?.let { "Referer" to it }))
        }, limit = 200, stream = true)
    }
    // "Fastest first": by ping, as the stream apps do; off, the usual ranking (quality, your languages…).
    var fastest by remember { mutableStateOf(false) }
    val shown = rows.filter { r -> picked.all { it in r.tags } && SourceFilters.matches(r.text, query) }
        .let { l -> if (fastest) l.sortedBy { io.github.sherazi5110.cloudstream.Ping.order(it.link.url) } else l }
    val first = remember { FocusRequester() }   // where the remote starts: the source playing now, else the top one
    val top = remember { FocusRequester() }     // the top source (↓ from the search box and the chips)
    val close = remember { FocusRequester() }
    // While no source has been found yet the remote waits on Close, and goes to the first source when one comes
    // (unless you've moved it yourself). Typing a search never moves it.
    val startUrl = remember { currentUrl?.takeIf { u -> rows.any { it.link.url == u } } }
    var inside by remember { mutableStateOf(false) }
    var parked by remember { mutableStateOf(false) }
    LaunchedEffect(shown.isNotEmpty()) {
        kotlinx.coroutines.delay(30)
        runCatching {
            when {
                !inside -> if (shown.isNotEmpty()) first.requestFocus() else { close.requestFocus(); parked = true }
                parked && shown.isNotEmpty() -> { parked = false; first.requestFocus() }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { onClose() } })
    FocusOverlay("sources") { trap ->
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.onFocusChanged { inside = it.hasFocus }.then(trap)
            .onPreviewKeyEvent { if (inside && it.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) parked = false; false }
            .fillMaxWidth().fillMaxHeight(0.8f).glassPanel(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp), blur = false)
            .playerSafe(androidx.compose.foundation.layout.WindowInsetsSides.Horizontal + androidx.compose.foundation.layout.WindowInsetsSides.Bottom)
            .pointerInput(Unit) { detectTapGestures { } }.padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(44.dp).padding(bottom = 10.dp).background(Palette.muted.copy(alpha = 0.5f), RoundedCornerShape(3.dp)).padding(vertical = 2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sources", style = MaterialTheme.typography.headlineSmall)
                Text(if (shown.size == rows.size) "  ${rows.size}" else "  ${shown.size} of ${rows.size}", style = MaterialTheme.typography.titleMedium, color = Palette.muted)
                if (searching) Text("   still looking…", style = MaterialTheme.typography.bodySmall, color = Palette.accentText)
                Spacer(Modifier.weight(1f))
                Box(Modifier.focusRequester(close)) { IconAction(Icons.Filled.Close, "Close") { onClose() } }
            }
            header()
            val chipsFocus = remember { FocusRequester() }
            val searchFocus = remember { FocusRequester() }
            OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Search: hindi, english, 1080p, a server's name…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(50),
                colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Palette.surfaceHigh, focusedContainerColor = Palette.surfaceHigh,
                    unfocusedBorderColor = Color.Transparent, focusedBorderColor = Palette.accent),
                modifier = Modifier.tvKeyboard().fillMaxWidth().padding(top = 8.dp).focusRequester(searchFocus)
                    .focusProperties { down = chipsFocus })
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 10.dp),
                modifier = Modifier.focusRequester(chipsFocus).focusProperties { up = searchFocus; down = top }.focusGroup()) {
                item(key = "\u0000fastest") { Chip("⚡ Fastest first", fastest) { fastest = !fastest } }
                item(key = "\u0000ping") {
                    Chip("↻ Ping again", false) {
                        io.github.sherazi5110.cloudstream.Ping.start(rows.map { r ->
                            r.link.url to (r.link.headers + listOfNotNull(r.link.referer.takeIf { it.isNotBlank() }?.let { "Referer" to it }))
                        }, force = true, limit = 200, stream = true)
                    }
                }
                if (onExternal != null) item(key = "\u0000external") { Chip("↗ Play in another app", false) { onClose(); onExternal() } }
                // Keyed by name: chips arriving with new sources don't change the one you're on.
                items(chips, key = { it }) { tag ->
                    val on = tag in picked
                    Chip(tag, on) { picked = if (on) picked - tag else picked + tag }
                }
            }
            if (shown.isEmpty()) Text(
                when { rows.isEmpty() && searching -> "Looking for sources…"; rows.isEmpty() -> "No sources found"; else -> "No source matches. Clear the search or a chip." },
                style = MaterialTheme.typography.bodyLarge, color = Palette.muted, modifier = Modifier.padding(vertical = 20.dp))
            val listState = remember { androidx.compose.foundation.lazy.LazyListState(shown.indexOfFirst { it.link.url == startUrl }.coerceAtLeast(0)) }
            LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Keyed by the source itself (not its place): while sources are still being found they're re-ranked,
                // and the one you're on keeps the selection instead of it jumping to another row.
                val keys = run { val seen = HashMap<String, Int>(); shown.map { r -> val n = seen.merge(r.link.url, 1, Int::plus)!!; r.link.url + "#" + n } }
                val startIndex = shown.indexOfFirst { it.link.url == startUrl }.coerceAtLeast(0)
                items(shown.size, key = { i -> keys[i] }) { i ->
                    val r = shown[i]
                    val playing = r.link.url == currentUrl
                    Row(Modifier.fillMaxWidth()
                        .then(if (i == startIndex) Modifier.focusRequester(first) else Modifier)
                        .then(if (i == 0) Modifier.focusRequester(top).focusProperties { up = chipsFocus } else Modifier)
                        .card(RoundedCornerShape(12.dp), focusScale = 1.01f) { onPick(r.link); onClose() }
                        .background(if (playing) Palette.accent.copy(alpha = 0.18f) else Palette.surfaceHigh, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            // The whole name, on as many lines as it takes.
                            Text(r.link.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            val extra = listOfNotNull(r.link.source.takeIf { it != r.link.name }, if (r.link.isM3u8) "HLS" else null, debridTag(r.link))
                            androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                (r.tags + extra).forEach { t ->
                                    Text(t, style = MaterialTheme.typography.labelSmall, color = if (t in picked) Palette.onAccent else Palette.muted, modifier = Modifier
                                        .background(if (t in picked) Palette.accent else Palette.surface, RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 3.dp))
                                }
                            }
                        }
                        PingBadge(io.github.sherazi5110.cloudstream.Ping.results[r.link.url], Modifier.padding(start = 10.dp), strict = true)
                        if (playing) Icon(Icons.Filled.Check, "Playing", tint = Palette.accent, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
        }
    }
    }
}

/** A stream's or site's answer time: green when quick, amber when slow, red when it didn't answer. */
@Composable
fun PingBadge(r: io.github.sherazi5110.cloudstream.Ping.Result?, modifier: Modifier = Modifier, strict: Boolean = false) {
    val label = io.github.sherazi5110.cloudstream.Ping.label(r, strict) ?: return
    val color = when {
        strict && io.github.sherazi5110.cloudstream.Ping.failed(r) -> Palette.error
        r is io.github.sherazi5110.cloudstream.Ping.Answered && r.ms < 400 -> Palette.watched
        r is io.github.sherazi5110.cloudstream.Ping.Answered && r.ms < 1200 -> Palette.warning
        r is io.github.sherazi5110.cloudstream.Ping.Answered -> Palette.error.copy(alpha = 0.85f)
        r == io.github.sherazi5110.cloudstream.Ping.NoAnswer -> Palette.error
        else -> Palette.muted
    }
    Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = color, modifier = modifier
        .background(color.copy(alpha = 0.14f), RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 3.dp))
}
