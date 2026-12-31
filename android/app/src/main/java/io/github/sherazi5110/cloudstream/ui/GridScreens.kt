package io.github.sherazi5110.cloudstream.ui

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.filled.Mic
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponse
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.Catalogs
import io.github.sherazi5110.cloudstream.ContentFilter
import io.github.sherazi5110.cloudstream.Engine
import io.github.sherazi5110.cloudstream.Library
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow

/** A title bar with a back arrow, for pushed screens. */
@Composable
fun BackBar(title: String, modifier: Modifier = Modifier) {
    Row(modifier.topSafe().padding(horizontal = 8.dp, vertical = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White,
            modifier = Modifier.size(44.dp).card(CircleShape) { Nav.back() }.padding(10.dp))
        Text(title, style = if (smallPhone) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 6.dp))
    }
}

private val gridCells @Composable get() = if (isWide) GridCells.Adaptive(140.dp.poster) else GridCells.Adaptive(108.dp.poster)

/** "See all": a catalog's pages, loading the next one near the bottom until the extension says there are no more. */
@Composable
fun CatalogScreen(screen: Screen.Catalog) {
    val api = remember(screen) { Engine.provider(screen.apiName) }
    val section = remember(api) { api?.let { Catalogs.all(it).firstOrNull { e -> e.section.name == screen.sectionName }?.section } }
    // Kept while a title opened from here is on screen: back comes to the same titles at the same place.
    val kept = remember(screen) { CatalogMemory.of(screen) }
    val items = kept.items
    var page by kept.page
    var hasNext by kept.hasNext
    var loading by kept.loading
    val grid = kept.grid
    val nearEnd by remember { derivedStateOf { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 >= items.size - 12 } }

    // One loop per screen: wait until the user nears the end, load the next page, repeat until the
    // extension says there are no more. (Keying an effect on `loading` would cancel its own request.)
    LaunchedEffect(screen) {
        if (api == null || section == null) { hasNext = false; return@LaunchedEffect }
        loading = false   // a load stopped by leaving the page starts again
        while (hasNext) {
            snapshotFlow { nearEnd }.first { it }
            loading = true
            val response = Engine.homePage(api, section, page + 1)
            val list = response?.items?.firstOrNull { it.name == screen.title } ?: response?.items?.firstOrNull()
            val fresh = io.github.sherazi5110.cloudstream.Engine.withoutAdultAnime(screen.title,
                ContentFilter.filter(list?.list.orEmpty()).filter { n -> items.none { it.url == n.url } })
            items.addAll(fresh)
            hasNext = response?.hasNext == true && fresh.isNotEmpty()
            page++
            loading = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(screen.title)
        LazyVerticalGrid(gridCells, state = grid, contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalBottomInset.current),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            uniqueItems(items, key = { it.url }) { item -> PosterCard(item, 200.dp, Modifier.fillMaxWidth()) { openTitle(item) } }
            if (loading) item(span = { GridItemSpan(maxLineSpan) }) { Spinner(Modifier.fillMaxWidth().height(80.dp)) }
            if (!loading && !hasNext && items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState("Nothing here", "The extension returned no titles for this catalog.", Modifier.fillMaxWidth())
            }
        }
    }
}

/** Where Search's suggestions come from (tests put their own here). */
internal var searchSuggestions: suspend (String) -> List<String> = { io.github.sherazi5110.cloudstream.Metadata.suggestions(it) }

/** Search across every extension; each extension's results appear as soon as it answers. */
@Composable
fun SearchScreen() {
    val typed = Nav.searchQuery
    val query = Nav.searchSubmitted
    // Kept while a title opened from here is on screen: back comes to the same results at the same place
    // (before, they were searched again and the list started at the top).
    val run = remember(query, Nav.searchScope, SearchMemory.fresh) { SearchMemory.of(query, Nav.searchScope) }
    val results = run.results
    var searching by run.searching
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // Suggestions while typing, like the official app (TMDB with the user's key, else Cinemeta).
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(typed) {
        suggestions = emptyList()
        if (typed.trim().length < 2 || typed.trim() == query.trim()) return@LaunchedEffect
        delay(220)
        val found = searchSuggestions(typed)
        // Searched meanwhile (Enter on the keyboard): they came back after the search and covered its results (#161).
        if (typed.trim() != Nav.searchSubmitted.trim()) suggestions = found
    }
    // Scrolling the results is choosing among them: the suggestions over them go away (#161).
    LaunchedEffect(run) {
        androidx.compose.runtime.snapshotFlow { run.list.isScrollInProgress || run.grid.isScrollInProgress }.collect { if (it) suggestions = emptyList() }
    }
    // TV: the first result takes the selection when it arrives after a search, unless you moved away meanwhile
    // (the selection used to fall back onto the box or the microphone, and ▼ had to find the results).
    var toFirstResult by remember { mutableStateOf(false) }
    var topFocused by remember { mutableStateOf(false) }
    val firstResult = remember { FocusRequester() }
    val scopeButton = remember { FocusRequester() }
    val submit: (String) -> Unit = { q -> SearchMemory.forget(); Nav.searchQuery = q; Nav.searchSubmitted = q.trim(); suggestions = emptyList(); toFirstResult = isTv; focusManager.clearFocus() }
    // Back from the suggestions or results selects the box first; Back there leaves Search (it went Home at once).
    val (belowBox, boxArea) = backToHeaderPair(focus)

    // Home's Search button searches only the extension Home shows; the Search tab searches all of them.
    val scope = Nav.searchScope
    val scopedApi = remember(scope) { scope?.let { name -> Engine.providers().firstOrNull { it.name == name } } }
    LaunchedEffect(run, scopedApi) {
        if (query.isBlank() || run.finished) return@LaunchedEffect
        if (run.answered.isEmpty()) io.github.sherazi5110.cloudstream.SearchHistory.add(query)
        // Left before every extension answered: ask only the ones that hadn't.
        val apis = (scopedApi?.let { listOf(it) } ?: Engine.providers()).filter { it.name !in run.answered }
        searching = apis.size
        Engine.search(query.trim(), apis).collect { batch ->
            searching--
            run.answered += batch.api.name
            if (batch.results.isNotEmpty() && results.none { it.first.name == batch.api.name }) results.add(batch.api to batch.results)
        }
        searching = 0
        run.finished = true
    }
    LaunchedEffect(Unit) { if (!isTv && query.isBlank()) runCatching { focus.requestFocus() } }
    val hasResults = results.isNotEmpty()
    LaunchedEffect(hasResults) {
        if (!hasResults || !toFirstResult) return@LaunchedEffect
        try {
            // About 1.5 s: a slow TV box needs a while to draw the first results.
            repeat(25) {
                if (!topFocused && FocusKeeper.rootHasFocus) return@LaunchedEffect
                if (firstResult.took()) return@LaunchedEffect
                delay(60)
            }
        } finally { toFirstResult = false }
    }

    // Say it instead of typing: the words become the search.
    val voice = rememberVoiceInput("Say a film or show") { said -> submit(said) }
    Column(Modifier.fillMaxSize().topSafe()) {
        Column(Modifier.onFocusChanged { topFocused = it.hasFocus }) {
        OutlinedTextField(
            // The text being typed (the search that ran is Nav.searchSubmitted).
            value = typed,
            onValueChange = { Nav.searchQuery = it; if (it.isBlank()) Nav.searchSubmitted = "" },
            placeholder = { Text(scopedApi?.let { "Search in ${it.name}…" } ?: "Search films, series, anime…") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (typed.isNotEmpty()) Icon(Icons.Filled.Close, "Clear", Modifier.card(CircleShape) { Nav.searchQuery = ""; Nav.searchSubmitted = "" }.padding(6.dp))
                else Icon(androidx.compose.material.icons.Icons.Filled.Mic, if (voice.listening) "Listening" else "Say it",
                    Modifier.card(CircleShape) { voice.toggle() }.padding(6.dp), tint = if (voice.listening) Palette.accent else androidx.compose.material3.LocalContentColor.current)
            },
            singleLine = true,
            shape = RoundedCornerShape(50),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit(typed) }),
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Palette.surface, focusedContainerColor = Palette.surface,
                unfocusedBorderColor = Color.Transparent, focusedBorderColor = Palette.accent),
            // remoteStop: ▼ from the top bar lands on the box itself (it went to the microphone inside it).
            // ▼ from the box: the "Search in" button just under it (the wide box skipped it for the list below, and
            // nothing else reached it).
            modifier = boxArea.tvKeyboard().fillMaxWidth().padding(16.dp).remoteStop().focusRequester(focus)
                .focusProperties { down = scopeButton },
        )
        // Where to search: every extension, or one you pick.
        var picking by remember { mutableStateOf(false) }
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Search in", style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
            PillButton(scopedApi?.name ?: "All extensions", Icons.Filled.ArrowDropDown, Modifier.focusRequester(scopeButton), primary = false, compact = true) { picking = true }
            if (scopedApi != null) PillButton("All", null, primary = false, compact = true) { SearchMemory.forget(); Nav.searchScope = null }
        }
        if (picking) SearchScopeDialog(onPick = { name -> picking = false; SearchMemory.forget(); Nav.searchScope = name }, onClose = { picking = false })
        }
        Column(belowBox.weight(1f)) {
        if (suggestions.isNotEmpty()) Column(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().background(Palette.surfaceHigh, RoundedCornerShape(14.dp)).padding(6.dp),
        ) {
            suggestions.forEach { s ->
                Row(Modifier.fillMaxWidth().card(RoundedCornerShape(10.dp), focusScale = 1.02f) { submit(s) }.padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Filled.Search, null, tint = Palette.muted, modifier = Modifier.size(18.dp))
                    Text(s, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
        when {
            query.isBlank() -> if (suggestions.isEmpty()) RecentSearches(submit) {
                EmptyState("Search", if (scopedApi != null) "Type a title and press Search to look for it in ${scopedApi.name}."
                    else "Type a title and press Search, or pick a suggestion; every installed extension is searched at once.", Modifier.fillMaxWidth())
            }
            results.isEmpty() && searching > 0 -> Spinner(Modifier.fillMaxWidth().height(200.dp))
            results.isEmpty() && !App.online() -> OfflineState(Modifier.fillMaxWidth()) { submit(query) }
            results.isEmpty() -> EmptyState("Nothing found", (scopedApi?.let { "${it.name} had" } ?: "No extension had") + " results for \"$query\".", Modifier.fillMaxWidth())
            // One extension: its results as a grid.
            scopedApi != null -> LazyVerticalGrid(GridCells.Adaptive(if (isWide) 140.dp.poster else 112.dp.poster), state = run.grid,
                contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalBottomInset.current), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val firstUrl = results.firstOrNull()?.second?.firstOrNull()?.url
                uniqueItems(results.flatMap { it.second }, key = { it.url }) { item ->
                    PosterCard(item, 200.dp, Modifier.fillMaxWidth().then(if (item.url == firstUrl) Modifier.focusRequester(firstResult) else Modifier)) { openTitle(item) }
                }
            }
            else -> androidx.compose.foundation.lazy.LazyColumn(state = run.list, contentPadding = PaddingValues(bottom = 24.dp + LocalBottomInset.current)) {
                uniqueItems(results, key = { it.first.name }) { (api, list) ->
                    val firstRow = results.firstOrNull()?.first?.name == api.name
                    Column(Modifier.padding(top = 8.dp)) {
                        SectionTitle("${api.name} · ${list.size}", Modifier.padding(horizontal = 16.dp))
                        LazyRow(state = run.row(api.name), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            uniqueItems(list, key = { it.url }) { item ->
                                PosterCard(item, if (isWide) 140.dp.poster else 112.dp.poster,
                                    if (firstRow && item.url == list.first().url) Modifier.focusRequester(firstResult) else Modifier) { openTitle(item) }
                            }
                        }
                    }
                }
                if (searching > 0) item { Text("Still searching $searching extension(s)…", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp)) }
            }
        }
        }
    }
}

/** My list (bookmarks) and history. Phase 2 adds profiles and watched controls here. */
@Composable
fun LibraryScreen() {
    var bookmarks by remember { mutableStateOf(Library.bookmarks()) }
    var history by remember { mutableStateOf(Library.history()) }
    var lists by remember { mutableStateOf(Library.lists()) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val off = Library.onChange { bookmarks = Library.bookmarks(); history = Library.history(); lists = Library.lists() }
        onDispose { off() }
    }
    // Saved with the tab: playing a download and coming back shows Downloads again, not My list.
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    if (openLibraryDownloads) { openLibraryDownloads = false; tab = 2 }
    // Back inside the list goes to the tabs (My list · History · Downloads) first, then Home.
    val tabFocus = remember { FocusRequester() }
    // The tabs say when the selection is back on them: else Back, pressed there after a visit to the list, did nothing
    // the first time.
    val (content, header) = backToHeaderPair(tabFocus)
    Column(Modifier.fillMaxSize().topSafe()) {
        Row(header.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // Local files: phones and tablets with the 64-bit app only (not on TVs or the armeabi-v7a APK).
            (listOf("My list", "History", "Downloads") + listOfNotNull("Local files".takeIf { io.github.sherazi5110.cloudstream.LocalLibrary.available })).forEachIndexed { i, label ->
                Chip(label, tab == i, if (tab == i) Modifier.focusRequester(tabFocus) else Modifier) { tab = i }
            }
            // The debrid account's own files (opens its page).
            if (io.github.sherazi5110.cloudstream.Debrid.active) Chip("☁ Cloud library", false) { Nav.open(Screen.CloudLibrary) }
        }
        Box(content.weight(1f)) {
        if (tab == 3 && io.github.sherazi5110.cloudstream.LocalLibrary.available) LocalFilesTab()
        else if (tab == 2) DownloadsTab()
        else if (tab == 0) Column {
            // My list, then your own lists (issue #90): hold a list's chip to rename or delete it.
            var listId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
            val chosen = lists.firstOrNull { it.id == listId }
            var editing by remember { mutableStateOf<io.github.sherazi5110.cloudstream.UserList?>(null) }
            var creating by remember { mutableStateOf(false) }
            androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "all") { ListChip("My list · ${bookmarks.size}", chosen == null) { listId = null } }
                uniqueItems(lists, key = { "list|${it.id}" }) { l -> ListChip("${l.name} · ${l.items.size}", chosen?.id == l.id, onLongClick = { editing = l }) { listId = l.id } }
                item(key = "new") { ListChip("+ New list", false) { creating = true } }
            }
            if (creating) NameDialog("New list", "") { name -> creating = false; name?.let { listId = io.github.sherazi5110.cloudstream.Library.createList(it).id } }
            editing?.let { l -> ListEditDialog(l, onClose = { editing = null }, onDeleted = { if (listId == l.id) listId = null }) }
            val shown = chosen?.items ?: bookmarks
            if (shown.isEmpty()) EmptyState(if (chosen == null) "Your list is empty" else "${chosen.name} is empty",
                if (chosen == null) "Tap + My list on a title page to keep it here." else "Tap Lists on a title page to add it here.", Modifier.fillMaxWidth())
            else LazyVerticalGrid(gridCells, contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalBottomInset.current),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                uniqueItems(shown, key = { "${it.apiName}|${it.url}" }) { b ->
                    Column {
                        Box(Modifier.fillMaxWidth().height(if (isWide) 210.dp else 160.dp).card { Nav.open(Screen.Details(b.apiName, b.url, b.name, b.posterUrl)) }) {
                            NetImage(b.posterUrl, Modifier.fillMaxSize())
                        }
                        Text(b.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        } else {
            if (history.isEmpty()) EmptyState("No history yet", "Titles you watch appear here.", Modifier.fillMaxWidth())
            else LazyVerticalGrid(if (isWide) GridCells.Adaptive(260.dp) else GridCells.Adaptive(170.dp), contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalBottomInset.current),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                uniqueItems(history, key = { "${it.apiName}|${it.url}" }) { e ->
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        WideCard(e.name, if (e.finished) "Watched" else e.leftText(), e.posterUrl, e.progress.toFloat(), 400.dp,
                            Modifier.fillMaxWidth(), onLongClick = { menu = true }) { openTitle(e) }
                        WatchedMenu(menu, e) { menu = false }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun ListChip(label: String, on: Boolean, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) =
    Chip(label, on, compact = true, onLongClick = onLongClick, onClick = onClick)

/** A name for a list: null when cancelled. */
@Composable
internal fun NameDialog(title: String, initial: String, onDone: (String?) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    SimpleDialog(title, { onDone(null) }, confirm = "Save", onConfirm = { onDone(name.trim().ifBlank { null }) }) {
        androidx.compose.material3.OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name, e.g. Anime or With family") },
            modifier = Modifier.tvKeyboard().fillMaxWidth())
    }
}

@Composable
private fun ListEditDialog(l: io.github.sherazi5110.cloudstream.UserList, onClose: () -> Unit, onDeleted: () -> Unit) {
    var renaming by remember { mutableStateOf(false) }
    if (renaming) { NameDialog("Rename list", l.name) { n -> renaming = false; n?.let { Library.renameList(l.id, it) }; onClose() }; return }
    SimpleDialog(l.name, onClose) {
        PillButton("Rename", null, primary = false, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) { renaming = true }
        PillButton("Delete list (${l.items.size} titles)", null, primary = false, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Confirm.ask("Delete ${l.name}?", "The list and its ${l.items.size} titles are removed. The titles themselves aren't affected.") { Library.deleteList(l.id); onDeleted(); onClose() }
        }
    }
}

/** Which of your lists [b] is in: tap a list to add or take it out, or make a new one. */
@Composable
internal fun ListsDialog(b: io.github.sherazi5110.cloudstream.Bookmark, onClose: () -> Unit) {
    var lists by remember { mutableStateOf(Library.lists()) }
    var inLists by remember { mutableStateOf(Library.listsWith(b.apiName, b.url)) }
    var creating by remember { mutableStateOf(false) }
    if (creating) { NameDialog("New list", "") { n -> creating = false
        n?.let { val l = Library.createList(it); Library.toggleInList(l.id, b); lists = Library.lists(); inLists = Library.listsWith(b.apiName, b.url) } }; return }
    SimpleDialog("Add ${b.name} to…", onClose, confirm = "Done", onConfirm = onClose) {
        lists.forEach { l ->
            val on = l.id in inLists
            ActionRow(onClick = { Library.toggleInList(l.id, b); inLists = Library.listsWith(b.apiName, b.url) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), padding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                background = if (on) Palette.accent.copy(alpha = 0.25f) else Palette.surfaceHigh, actions = {}) {
                Text((if (on) "✓  " else "") + l.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text("${l.items.size}", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
            }
        }
        PillButton("+ New list", null, primary = false, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { creating = true }
    }
}

/** Set before opening the Library tab to show its Downloads (from the offline screen). */
var openLibraryDownloads = false

/** Recent searches (this profile's), to search again with one tap; [empty] when there are none. */
@Composable
internal fun RecentSearches(
    onSearch: (String) -> Unit,
    initial: List<String> = io.github.sherazi5110.cloudstream.SearchHistory.all(),
    empty: @Composable () -> Unit,
) {
    var recent by remember { mutableStateOf(initial) }
    if (recent.isEmpty()) { empty(); return }
    androidx.compose.foundation.lazy.LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Recent searches", Modifier.weight(1f))
                PillButton("Clear", null, primary = false, compact = true) {
                    io.github.sherazi5110.cloudstream.SearchHistory.clear(); recent = emptyList()
                }
            }
        }
        uniqueItems(recent, key = { "recent|$it" }) { q ->
            // × sits beside the search (→ from it), not inside it, where the remote couldn't reach it.
            ActionRow(onClick = { onSearch(q) }, modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                actions = {
                    Icon(Icons.Filled.Close, "Remove $q", tint = Palette.muted, modifier = Modifier.size(32.dp).card(CircleShape) {
                        io.github.sherazi5110.cloudstream.SearchHistory.remove(q); recent = io.github.sherazi5110.cloudstream.SearchHistory.all()
                    }.padding(6.dp))
                }) {
                Icon(Icons.Filled.History, null, tint = Palette.muted, modifier = Modifier.size(20.dp))
                Text(q, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 12.dp))
            }
        }
    }
}

/** "View all" pages you opened lately: their titles, pages loaded and scroll position (the last 6). */
/** The last search's results and scroll positions, kept while you look at a title from it. */
internal object SearchMemory {
    class Run(val key: String) {
        val results = mutableStateListOf<Pair<MainAPI, List<SearchResponse>>>()
        val searching = mutableStateOf(0)
        /** Extensions that have answered (with or without results). */
        val answered = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        @Volatile var finished = false
        val list = androidx.compose.foundation.lazy.LazyListState()
        val grid = androidx.compose.foundation.lazy.grid.LazyGridState()
        private val rows = HashMap<String, androidx.compose.foundation.lazy.LazyListState>()
        /** Each extension's row keeps how far it was scrolled sideways. */
        fun row(name: String) = rows.getOrPut(name) { androidx.compose.foundation.lazy.LazyListState() }
    }
    private var current: Run? = null

    fun of(query: String, scope: String?): Run {
        val key = "${scope.orEmpty()}|${query.trim()}"
        return current?.takeIf { it.key == key } ?: Run(key).also { current = it }
    }

    /** A new search (Search pressed, a suggestion or a voice search) asks the extensions again. */
    fun forget() { current = null; fresh++ }
    /** Changes on every new search, so pressing Search (or Retry) on the same words searches again. */
    var fresh by mutableStateOf(0)
}

internal object CatalogMemory {
    class Page {
        val items = mutableStateListOf<SearchResponse>()
        val page = mutableStateOf(0)
        val hasNext = mutableStateOf(true)
        val loading = mutableStateOf(false)
        val grid = androidx.compose.foundation.lazy.grid.LazyGridState()
    }
    private val pages = object : LinkedHashMap<String, Page>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Page>) = size > 6
    }
    fun of(s: Screen.Catalog): Page = pages.getOrPut("${s.apiName}|${s.sectionName}|${s.title}") { Page() }
}


/** Pick the extension Search looks in (or all of them). A filter box when there are many. */
@Composable
private fun SearchScopeDialog(onPick: (String?) -> Unit, onClose: () -> Unit) {
    val all = remember { Engine.providers().filter { it !is io.github.sherazi5110.cloudstream.WeTrakrApi && it !is io.github.sherazi5110.cloudstream.MdbListApi &&
        it !is io.github.sherazi5110.cloudstream.DiscoverApi && it !is io.github.sherazi5110.cloudstream.LocalApi }.map { it.name }.distinct().sortedBy { it.lowercase() } }
    var filter by remember { mutableStateOf("") }
    SimpleDialog("Search in", onClose) {
        if (all.size > 8) OutlinedTextField(filter, { filter = it }, singleLine = true, placeholder = { Text("Find an extension") },
            leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(50), modifier = Modifier.tvKeyboard().fillMaxWidth().padding(bottom = 8.dp))
        val shown = all.filter { filter.isBlank() || it.contains(filter.trim(), ignoreCase = true) }
        Column(Modifier.heightIn(max = 420.dp)) {
            if (filter.isBlank()) Text("All extensions", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth().card(RoundedCornerShape(10.dp), focusScale = 1.02f) { onPick(null) }.padding(12.dp))
            androidx.compose.foundation.lazy.LazyColumn {
                items(shown, key = { it }) { name ->
                    Text(name, style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().card(RoundedCornerShape(10.dp), focusScale = 1.02f) { onPick(name) }.padding(12.dp))
                }
            }
        }
    }
}
