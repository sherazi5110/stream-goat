package io.github.sherazi5110.cloudstream.ui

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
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
@Composable
fun DiscoverScreen() {
    var series by rememberSaveable { mutableStateOf(false) }
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    var genreName by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(Discover.Sort.POPULAR) }
    BackHandler { if (genre != null) genre = null else Nav.back() }
    val source = Discover.source
    val genres by produceState(emptyList<Pair<String, String>>(), series, source) { value = runCatching { Discover.genres(series) }.getOrDefault(emptyList()) }
    val rows by produceState<List<Discover.Row>?>(null, series, source) { value = null; value = runCatching { Discover.rows(series) }.getOrDefault(emptyList()) }
    val results = remember { mutableStateListOf<Discover.Title>() }
    var page by remember { mutableStateOf(1) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(series, genre, sort, source) {
        results.clear(); page = 1
        val g = genre ?: return@LaunchedEffect
        loading = true
        results += runCatching { Discover.page(series, g, sort, 1) }.getOrDefault(emptyList())
        loading = false
    }
    val scope = rememberCoroutineScope()
    fun open(t: Discover.Title) = openTitle(t)
    // Ask: say or type what you feel like watching; a free AI suggests titles (see AskAi).
    var ask by rememberSaveable { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<io.github.sherazi5110.cloudstream.AskAi.Answer?>(null) }
    var asked by rememberSaveable { mutableStateOf("") }
    fun runAsk(text: String) {
        val q = text.trim().takeIf { it.isNotBlank() } ?: return
        ask = q; asked = q; asking = true; answer = null
        scope.launch {
            answer = runCatching { io.github.sherazi5110.cloudstream.AskAi.ask(q) }.getOrNull() ?: io.github.sherazi5110.cloudstream.AskAi.Answer(emptyList(), false)
            asking = false
        }
    }
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { runAsk(it) }
    }
    fun listen() {
        val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "What do you feel like watching?")
        runCatching { voice.launch(intent) }.onFailure { io.github.sherazi5110.cloudstream.App.toast("Voice input isn't available on this device: type it instead") }
    }
    fun pickGenre(id: String?, name: String) { genre = id; genreName = name }

    val edge = if (isWide) 40.dp else 16.dp
    val poster = if (isWide) 150.dp else 110.dp
    LazyVerticalGrid(GridCells.Adaptive(poster), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = edge, end = edge, bottom = 32.dp + LocalBottomInset.current),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "head") {
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", size = 44.dp) { if (genre != null) genre = null else Nav.back() }
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(if (genre != null) genreName else "Discover", style = MaterialTheme.typography.headlineSmall)
                        Text("From $source · opening a title searches all your extensions", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (genre == null) Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedTextField(ask, { ask = it }, Modifier.weight(1f).remoteStop(), singleLine = true,
                        placeholder = { Text("Ask: \"a funny space movie\", \"shows like Dark\"…") },
                        leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.AutoAwesome, null) },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { runAsk(ask) }))
                    RoundButton(androidx.compose.material.icons.Icons.Filled.Mic, "Say it", size = 48.dp, modifier = Modifier.padding(start = 8.dp)) { listen() }
                    if (ask.isNotBlank()) PillButton("Ask", null, compact = true, modifier = Modifier.padding(start = 8.dp)) { runAsk(ask) }
                }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Movies", !series, compact = true) { series = false; genre = null }
                    Chip("Series", series, compact = true) { series = true; genre = null }
                }
                ChipRow(listOf<Pair<String, String>?>(null) + genres, { it?.second ?: "All" }, { it?.first == genre }) { pickGenre(it?.first, it?.second.orEmpty()) }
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
                    items(a.titles, key = { "ask|${it.url}" }) { t -> PosterCard(t, poster) { open(t) } }
                } }
            }
        }
        if (genre == null) {
            val list = rows
            if (list == null) item(span = { GridItemSpan(maxLineSpan) }, key = "wait") { Spinner(Modifier.fillMaxWidth().height(200.dp)) }
            else if (list.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "none") {
                EmptyState("Nothing to show", "Couldn't reach $source. Check your connection and try again.", Modifier.fillMaxWidth())
            }
            else list.forEach { row ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "row|${row.title}") {
                    Column {
                        SectionTitle(row.title, action = row.genre?.let { "See all" }, onAction = row.genre?.let { id -> { pickGenre(id, row.title) } })
                        TvRowScroll { rowState -> LazyRow(state = rowState, contentPadding = PaddingValues(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(if (isWide) 14.dp else 10.dp)) {
                            items(row.items, key = { "d|${row.title}|${it.url}" }) { t -> PosterCard(t, poster) { open(t) } }
                        } }
                    }
                }
            }
        } else {
            items(results.size, key = { "g|" + results[it].url }) { i -> val t = results[i]; PosterCard(t, poster) { open(t) } }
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
