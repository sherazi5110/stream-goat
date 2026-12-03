package io.github.sherazi5110.cloudstream.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.SearchResponse
import io.github.sherazi5110.cloudstream.Engine
import io.github.sherazi5110.cloudstream.StremioApi
import kotlinx.coroutines.launch

/**
 * Discover: browse by genre. Movies or Series, then a genre and how to sort (the add-ons' own catalogs that filter by
 * genre: Cinemeta's Popular, New and Featured…). Under it, each CloudStream extension's own sections, which are often
 * genres themselves (extensions have no common genre filter).
 */
@Composable
fun DiscoverScreen() {
    BackHandler { Nav.back() }
    val apis = remember { Engine.providers() }
    val stremio = remember(apis) { apis.filterIsInstance<StremioApi>().flatMap { api -> api.genreCatalogs.map { api to it } } }
    var type by rememberSaveable { mutableStateOf("movie") }
    val forType = stremio.filter { it.second.type == type }
    var sort by rememberSaveable(type) { mutableStateOf(0) }
    val chosen = forType.getOrNull(sort.coerceIn(0, (forType.size - 1).coerceAtLeast(0)))
    var genre by rememberSaveable(type) { mutableStateOf<String?>(null) }
    val results = remember { mutableStateListOf<SearchResponse>() }
    var page by remember { mutableStateOf(1) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(chosen, genre) {
        results.clear(); page = 1
        val c = chosen ?: return@LaunchedEffect
        loading = true
        results += runCatching { c.first.discover(c.second, genre) }.getOrDefault(emptyList())
        loading = false
    }
    val edge = if (isWide) 40.dp else 16.dp
    val cols = if (isWide) GridCells.Adaptive(150.dp) else GridCells.Adaptive(110.dp)
    LazyVerticalGrid(cols, Modifier.fillMaxSize(), contentPadding = PaddingValues(start = edge, end = edge, bottom = 32.dp + LocalBottomInset.current),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", size = 44.dp) { Nav.back() }
                    Text("Discover", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 12.dp))
                }
                if (stremio.isEmpty()) Text("Genres come from Stremio add-ons such as Cinemeta: add one in Extensions → Stremio add-ons.",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
                else {
                    ChipRow(listOf("movie" to "Movies", "series" to "Series"), { it.second }, { it.first == type }) { type = it.first }
                    // How to sort: the catalogs that filter by genre ("Popular", "New", "Featured"…).
                    ChipRow(forType, { (api, c) -> if (stremio.map { it.first }.distinct().size > 1) "${c.name} · ${api.name}" else c.name },
                        { it == chosen }) { sort = forType.indexOf(it) }
                    ChipRow(listOf<String?>(null) + chosen?.second?.genres.orEmpty(), { it ?: "All genres" }, { it == genre }) { genre = it }
                }
            }
        }
        items(results.size, key = { "d|" + results[it].url }) { i ->
            val item = results[i]
            PosterCard(item, if (isWide) 150.dp else 110.dp) { openTitle(item) }
        }
        if (loading) item(span = { GridItemSpan(maxLineSpan) }) { Spinner(Modifier.fillMaxWidth().height(160.dp)) }
        if (!loading && results.isNotEmpty() && chosen != null) item(span = { GridItemSpan(maxLineSpan) }) {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            PillButton("Load more", null, primary = false, compact = true, modifier = Modifier.padding(vertical = 8.dp)) {
                loading = true
                scope.launchLoad {
                    page++
                    val more = runCatching { chosen.first.discover(chosen.second, genre, page) }.getOrDefault(emptyList())
                    results += more.filter { m -> results.none { it.url == m.url } }
                    loading = false
                }
            }
        }
        // The extensions' own sections (often genres): open one as a full catalog.
        apis.filter { it !is StremioApi && it.hasMainPage && it.mainPage.isNotEmpty() }.forEach { api ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "ext|" + api.name) {
                Column(Modifier.padding(top = 16.dp)) {
                    SectionTitle(api.name)
                    LazyRow(contentPadding = PaddingValues(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(api.mainPage) { s -> Chip(s.name, false, compact = true) { Nav.open(Screen.Catalog(api.name, s.name, s.name)) } }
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

private fun kotlinx.coroutines.CoroutineScope.launchLoad(block: suspend () -> Unit) { launch { block() } }
