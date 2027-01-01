package io.github.sherazi5110.cloudstream.ui

import androidx.compose.runtime.DisposableEffect
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sherazi5110.cloudstream.Discover
import kotlinx.coroutines.launch

/**
 * Discover: films and shows from TMDB (or IMDb through Cinemeta without a TMDB key), not from an extension. Movies
 * or Series; the lists (trending, popular, top rated, in cinemas, on each streaming service) and a row per genre; a
 * genre opens as a grid sorted by popularity, rating or date. Opening a title searches every extension for it.
 */
/** Discover as you left it (Ask, Movies/Series, genre, sort, scroll), for coming back from a title page. */
private object DiscoverMemory {
    val ask = mutableStateOf("")
    val asking = mutableStateOf(false)
    val answer = mutableStateOf<io.github.sherazi5110.cloudstream.AskAi.Answer?>(null)
    val asked = mutableStateOf("")
    val series = mutableStateOf(false)
    val genre = mutableStateOf<String?>(null)
    val genreName = mutableStateOf("")
    val sort = mutableStateOf(Discover.Sort.POPULAR)
    val grid = androidx.compose.foundation.lazy.grid.LazyGridState()
    var rows: List<Discover.Row>? = null
    var rowsKey = ""
    val results = androidx.compose.runtime.mutableStateListOf<Discover.Title>()
    val page = mutableStateOf(1)
    var resultsKey = ""
}

@Composable
fun DiscoverScreen() {
    var series by DiscoverMemory.series
    var genre by DiscoverMemory.genre
    var genreName by DiscoverMemory.genreName
    var sort by DiscoverMemory.sort
    BackHandler { if (genre != null) genre = null else Nav.back() }
    val source = Discover.source
    val genres by produceState(emptyList<Pair<String, String>>(), series, source) { value = runCatching { Discover.genres(series) }.getOrDefault(emptyList()) }
    val rowsKey = "$series|$source"
    val rows by produceState(DiscoverMemory.rows.takeIf { DiscoverMemory.rowsKey == rowsKey }, rowsKey) {
        if (DiscoverMemory.rowsKey == rowsKey && DiscoverMemory.rows != null) return@produceState
        value = null
        value = runCatching { Discover.rows(series) }.getOrDefault(emptyList()).also { DiscoverMemory.rows = it; DiscoverMemory.rowsKey = rowsKey }
    }
    val results = DiscoverMemory.results
    var page by DiscoverMemory.page
    var loading by remember { mutableStateOf(false) }
    val resultsKey = "$series|$genre|$sort|$source"
    LaunchedEffect(resultsKey) {
        // Back from a title: the genre's titles (and pages loaded) are still here.
        if (DiscoverMemory.resultsKey == resultsKey && (results.isNotEmpty() || genre == null)) return@LaunchedEffect
        DiscoverMemory.resultsKey = resultsKey
        results.clear(); page = 1
        val g = genre ?: return@LaunchedEffect
        loading = true
        results += runCatching { Discover.page(series, g, sort, 1) }.getOrDefault(emptyList())
        loading = false
    }
    val scope = rememberCoroutineScope()
    fun open(t: Discover.Title) = openTitle(t)
    // Ask: say or type what you feel like watching; a free AI suggests titles (see AskAi).
    // Kept while the app runs: back from a title shows the same suggestions (and place) instead of an empty page.
    var ask by DiscoverMemory.ask
    var asking by DiscoverMemory.asking
    var answer by DiscoverMemory.answer
    var asked by DiscoverMemory.asked
    fun runAsk(text: String) {
        val q = text.trim().takeIf { it.isNotBlank() } ?: return
        ask = q; asked = q; asking = true; answer = null
        scope.launch {
            answer = runCatching { io.github.sherazi5110.cloudstream.AskAi.ask(q) }.getOrNull() ?: io.github.sherazi5110.cloudstream.AskAi.Answer(emptyList(), false)
            asking = false
        }
    }
    val voiceIn = rememberVoiceInput("What do you feel like watching?") { runAsk(it) }
    fun pickGenre(id: String?, name: String) { genre = id; genreName = name }

    val edge = if (isWide) 40.dp else phoneEdge
    val poster = if (isWide) 150.dp.poster else 110.dp.poster
    LazyVerticalGrid(GridCells.Adaptive(poster), Modifier.fillMaxSize(), state = DiscoverMemory.grid, contentPadding = PaddingValues(start = edge, end = edge, bottom = 32.dp + LocalBottomInset.current),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "head") {
            Column(Modifier.fillMaxWidth().topSafe().padding(top = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", size = 44.dp) { if (genre != null) genre = null else Nav.back() }
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(if (genre != null) genreName else "Discover", style = MaterialTheme.typography.headlineSmall)
                        Text("From $source · opening a title searches all your extensions", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (genre == null) Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedTextField(ask, { ask = it }, Modifier.tvKeyboard().weight(1f).remoteStop(), singleLine = true,
                        shape = if (isWide) androidx.compose.material3.OutlinedTextFieldDefaults.shape else androidx.compose.foundation.shape.RoundedCornerShape(50),
                        placeholder = { Text(if (isWide) "Ask: \"a funny space movie\", \"shows like Dark\"…" else "\"A funny space movie\"…", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                        leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.AutoAwesome, null) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { runAsk(ask) }))
                    RoundButton(androidx.compose.material.icons.Icons.Filled.Mic, if (voiceIn.listening) "Listening" else "Say it", size = 48.dp, selected = voiceIn.listening,
                        modifier = Modifier.padding(start = 8.dp)) { voiceIn.toggle() }
                    if (ask.isNotBlank()) PillButton("Ask", null, compact = true, modifier = Modifier.padding(start = 8.dp)) { runAsk(ask) }
                }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Movies", !series, compact = true) { series = false; genre = null }
                    Chip("Series", series, compact = true) { series = true; genre = null }
                }
                ChipRow(listOf<Pair<String, String>?>(null) + genres, { it?.second ?: "All" }, { it?.first == genre }) { pickGenre(it?.first, it?.second.orEmpty()) }
                // Streaming services: what's on each, in this country.
                if (Discover.fromTmdb) ChipRow(Discover.services, { it.first }, { Discover.SERVICE + it.second == genre }) { pickGenre(Discover.SERVICE + it.second, "On ${it.first}") }
                if (genre != null) ChipRow(Discover.sorts, { it.label }, { it == sort }) { sort = it }
                if (!Discover.fromTmdb && genre == null) Text("Tip: with a free TMDB key (Settings → Metadata & integrations) Discover also shows what's trending, in cinemas and on Netflix, Prime Video, Disney+ and more.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (genre == null && (asking || answer != null)) item(span = { GridItemSpan(maxLineSpan) }, key = "ask") {
            Column {
                val a = answer
                SectionTitle(when {
                    asking -> "Looking for \"$asked\"…"
                    a == null || a.titles.isEmpty() -> "Nothing found for \"$asked\""
                    a.byAi -> "Picked for \"$asked\""
                    else -> "Titles matching \"$asked\""
                }, action = if (!asking) "Clear" else null, onAction = { answer = null; ask = "" })
                if (asking) Spinner(Modifier.fillMaxWidth().height(120.dp))
                else if (a != null && !a.byAi && a.titles.isNotEmpty())
                    Text("The AI didn't answer, so these are title matches for your words.", style = MaterialTheme.typography.bodySmall)
                if (a != null && a.titles.isNotEmpty()) TvRowScroll { rowState -> LazyRow(state = rowState, contentPadding = PaddingValues(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(if (isWide) 14.dp else 10.dp)) {
                    // The AI can name a title twice: keys that can't repeat (a repeated key closed the app).
                    uniqueItems(a.titles, key = { "ask|${it.url}" }) { t -> PosterCard(t, poster) { open(t) } }
                } }
            }
        }
        if (genre == null) {
            val list = rows
            if (list == null) item(span = { GridItemSpan(maxLineSpan) }, key = "wait") { Spinner(Modifier.fillMaxWidth().height(200.dp)) }
            else if (list.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "none") {
                EmptyState("Nothing to show", "Couldn't reach $source. Check your connection and try again.", Modifier.fillMaxWidth())
            }
            else {
                // Two rows can have the same name, and a row the same title twice: keys that can't repeat (a repeated
                // key closed the app).
                val rowKeys = uniqueKeys(list) { "row|${it.title}" }
                list.forEachIndexed { i, row ->
                    item(span = { GridItemSpan(maxLineSpan) }, key = rowKeys[i]) {
                        Column {
                            SectionTitle(row.title, action = row.genre?.let { "See all" }, onAction = row.genre?.let { id -> { pickGenre(id, row.title) } })
                            TvRowScroll { rowState -> LazyRow(state = rowState, contentPadding = PaddingValues(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(if (isWide) 14.dp else 10.dp)) {
                                uniqueItems(row.items, key = { "d|${row.title}|${it.url}" }) { t -> PosterCard(t, poster) { open(t) } }
                            } }
                        }
                    }
                }
            }
        } else {
            uniqueItems(results, key = { "g|" + it.url }) { t -> PosterCard(t, poster) { open(t) } }
            if (loading) item(span = { GridItemSpan(maxLineSpan) }, key = "wait") { Spinner(Modifier.fillMaxWidth().height(160.dp)) }
            if (!loading && results.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "none") {
                EmptyState("Nothing found", "Couldn't load this genre from $source.", Modifier.fillMaxWidth())
            }
            if (!loading && results.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "more") {
                PillButton("Load more", null, primary = false, compact = true, modifier = Modifier.padding(vertical = 8.dp)) {
                    val g = genre ?: return@PillButton
                    loading = true
                    scope.launch {
                        page++
                        val more = runCatching { Discover.page(series, g, sort, page) }.getOrDefault(emptyList())
                        results += more.filter { m -> results.none { it.url == m.url } }
                        loading = false
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> ChipRow(options: List<T>, label: (T) -> String, selected: (T) -> Boolean, onPick: (T) -> Unit) {
    LazyRow(contentPadding = PaddingValues(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options.size) { i -> Chip(label(options[i]), selected(options[i]), compact = true) { onPick(options[i]) } }
    }
}
