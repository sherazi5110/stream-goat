package io.github.sherazi5110.cloudstream.ui

import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.SearchResponse
import io.github.sherazi5110.cloudstream.Library
import io.github.sherazi5110.cloudstream.WatchEntry

@Composable
fun HomeScreen() {
    val state = rememberHomeState()
    if (state.providers.isEmpty()) {
        NoExtensions()
        return
    }
    if (isWide) WideHome(state) else {
        PhoneHome(state)
        if (state.editing) HomeEditor(state) { state.editing = false }
    }
}

@Composable
private fun NoExtensions() {
    val progress by io.github.sherazi5110.cloudstream.PluginManager.progress.collectAsState()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (progress.running) Spinner()
        else androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Installed, but none can fill Home: say why instead of welcoming (GitHub #99).
            val installed = io.github.sherazi5110.cloudstream.PluginManager.installed()
            if (installed.isNotEmpty()) {
                val failed = io.github.sherazi5110.cloudstream.PluginManager.failures
                val loaded = io.github.sherazi5110.cloudstream.Engine.allProviders().filter { it.hasMainPage }
                val hidden = loaded.filter { !io.github.sherazi5110.cloudstream.ContentFilter.allows(it) }
                val why = buildList {
                    if (failed.isNotEmpty()) add("${failed.size} couldn't load: " + failed.entries.take(3).joinToString("; ") { (n, e) -> "$n (${e.message ?: e.javaClass.simpleName})".take(120) })
                    if (hidden.isNotEmpty()) add("${hidden.size} are hidden by your extension languages or preferred media (Settings → Providers), or by this profile.")
                    if (failed.isEmpty() && hidden.isEmpty()) add("None of them has a Home page of its own (some extensions only search).")
                }
                EmptyState("${installed.size} extensions installed, none on Home", why.joinToString("\n"), button = "Extensions") { Nav.select(Tab.EXTENSIONS) }
                if (hidden.isNotEmpty()) PillButton("Show all languages and media", null, primary = false) {
                    io.github.sherazi5110.cloudstream.Settings.extensionLanguages = emptySet()
                    io.github.sherazi5110.cloudstream.Settings.mediaTypes = emptySet()
                    io.github.sherazi5110.cloudstream.PluginManager.bumpVersion()
                }
                if (failed.isNotEmpty()) PillButton("Try loading them again", null, primary = false, modifier = Modifier.padding(top = 8.dp)) {
                    io.github.sherazi5110.cloudstream.App.scope.launch { runCatching { io.github.sherazi5110.cloudstream.PluginManager.loadAll() }; io.github.sherazi5110.cloudstream.PluginManager.bumpVersion() }
                }
                return@Column
            }
            EmptyState(
                "Welcome to Stream Goat",
                "Add a repository and install an extension to fill Home. Extensions are the same ones the official app uses.",
                button = "Add extensions",
            ) { Nav.select(Tab.EXTENSIONS) }
            // After reinstalling (or on a new device): everything back from the Google Drive backup.
            if (io.github.sherazi5110.cloudstream.CloudBackup.configured) {
                PillButton("Restore from Google Drive", Icons.Filled.CloudDownload, primary = false) { CloudUi.restoreFromDrive() }
            }
        }
    }
}

// ---------------------------------------------------------------- phone

@Composable
internal fun PhoneHome(state: HomeState) {
    LazyColumn(Modifier.fillMaxSize(), state = state.phoneList, contentPadding = PaddingValues(bottom = 24.dp + LocalBottomInset.current)) {
        item(key = "header") { PhoneHeader() }
        item(key = "chips") { SectionChips() }
        item(key = "from") {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                // A long extension name gives way (…): on a small phone it pushed the three buttons off the edge.
                Row(Modifier.weight(1f).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("From", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    SourcePicker(state, Modifier.weight(1f, fill = false), plain = true)
                }
                HomeSearchButton(compact = true)
                Spacer(Modifier.width(8.dp))
                DiscoverButton()
                Spacer(Modifier.width(8.dp))
                EditCatalogsButton(state)
            }
        }
        item(key = "hero") { PhoneHero(state) }
        if (state.continueWatching.isNotEmpty()) item(key = "continue") {
            ContinueRow(state.continueWatching, cardWidth = 200.dp.poster)
        }
        item(key = "upnext") { UpNextRow(200.dp.poster) }
        uniqueItems(state.sections, key = { "${it.api.name}|${it.order}" }) { section ->
            CatalogRow(section, posterWidth = 112.dp.poster)
        }
        if (state.loading && state.sections.isEmpty()) item { Spinner(Modifier.fillMaxWidth().height(200.dp)) }
        if (state.offline && state.sections.isEmpty()) item { OfflineState(Modifier.fillMaxWidth()) { state.catalogVersion++ } }
        if (nothingCame(state)) item { NothingCame(state) }
    }
}

/** The phone's hero: a large rounded poster card per top title (swipe for the next), its name and Watch now. */
@Composable
private fun PhoneHero(state: HomeState) {
    val featured = state.featured
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState { featured.size.coerceAtLeast(1) }
    val rowName = state.sections.firstOrNull()?.list?.name
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        if (featured.isEmpty()) { Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(440.dp).background(Palette.surface, RoundedCornerShape(30.dp))); return@Column }
        HorizontalPager(pager, Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp), pageSpacing = 12.dp) { page ->
            val item = featured[page]
            val details = rememberDetails(item.apiName, item.url)
            Box(Modifier.fillMaxWidth().height(460.dp).shadow(20.dp, RoundedCornerShape(30.dp)).clip(RoundedCornerShape(30.dp)).card(RoundedCornerShape(30.dp), focusScale = 1f) { openTitle(item) }) {
                NetImage(details?.posterUrl ?: item.posterUrl, Modifier.fillMaxSize(), details?.posterHeaders ?: item.posterHeaders)
                // The poster carries its own title: no second title written over it, only the details and Watch now.
                Box(Modifier.fillMaxSize().grain().background(Brush.verticalGradient(0f to Color.Transparent, 0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
                Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 18.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val facts = listOfNotNull(details?.year?.toString(), details?.duration?.takeIf { it > 0 }?.let { formatMinutes(it) },
                        (details?.score?.toString(10) ?: item.scoreText())?.takeIf { it != "0" }?.let { "★ $it" }, rowName?.let { "#${page + 1} in $it" })
                    if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.padding(top = 4.dp), maxLines = 1)
                    PillButton("Watch now", Icons.Filled.PlayArrow, Modifier.padding(top = 14.dp)) { Playback.playFrom(scope, item) }
                }
            }
        }
        if (featured.size > 1) Row(Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(featured.size) { i ->
                val selected = pager.currentPage == i
                Box(Modifier.size(width = if (selected) 18.dp else 6.dp, height = 6.dp)
                    .background(if (selected) Palette.accent else Color.White.copy(alpha = 0.35f), CircleShape))
            }
        }
    }
}

/** "2026 · 2h 4m · PG-13 · ★ 7.6" */
@Composable
fun MetaLine(item: SearchResponse?, details: LoadResponse?, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        details?.year?.let { Text("$it", style = MaterialTheme.typography.titleSmall) }
        details?.duration?.takeIf { it > 0 }?.let { Text(formatMinutes(it), style = MaterialTheme.typography.titleSmall) }
        details?.contentRating?.takeIf { it.isNotBlank() }?.let { Pill(it, outlined = true) }
        (details?.score?.toString(10) ?: item?.scoreText())?.takeIf { it != "0" }?.let {
            Text("★ $it", style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** The extension Home shows, as a dropdown chip. */
@Composable
fun SourcePicker(state: HomeState, modifier: Modifier = Modifier, plain: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.card(RoundedCornerShape(50)) { open = true }
                .then(if (plain) Modifier else Modifier.barGlass(RoundedCornerShape(50), elevation = 8))
                .padding(start = if (plain) 6.dp else 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The arrow keeps its room when the name is cut short.
            Text(state.api?.name ?: "Source", style = MaterialTheme.typography.labelLarge, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).widthIn(max = 180.dp))
            Icon(Icons.Filled.ArrowDropDown, null, tint = Color.White)
        }
        if (open) SourceList(state) { open = false }
    }
}

/**
 * The extension list: a scrolling panel (it was a drop-down menu, which jumped about with long lists) that opens
 * on the extension shown now, with a filter box when there are many. Tap: show it on Home. Hold: pin to the top.
 */
@Composable
private fun SourceList(state: HomeState, onClose: () -> Unit) {
    var filter by remember { mutableStateOf("") }
    // A media type to show (as the official app's chips: Movies, TV series, Anime, Livestreams…); null = all.
    var kind by remember { mutableStateOf<com.lagradost.cloudstream3.TvType?>(null) }
    val pins = io.github.sherazi5110.cloudstream.Settings.pinnedProviders
    val kinds = remember(state.providers) { pickerKinds.filter { k -> state.providers.any { k in it.supportedTypes } } }
    val shown = state.providers.filter { (filter.isBlank() || it.name.contains(filter.trim(), ignoreCase = true)) && (kind == null || kind in it.supportedTypes) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val start = state.providers.indexOfFirst { it == state.api }.coerceAtLeast(0)
    val list = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = (start - 2).coerceAtLeast(0))
    val current = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.ui.window.Dialog(onClose) {
        DialogGlass()
        Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().heightIn(max = 560.dp)
            .dialogGlass(RoundedCornerShape(20.dp)).padding(vertical = 12.dp).freshOkOnly()) {
            Text("Extensions", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
            if (state.providers.size > 8) androidx.compose.material3.OutlinedTextField(filter, { filter = it }, singleLine = true,
                placeholder = { Text("Find an extension") }, modifier = Modifier.tvKeyboard().fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).remoteStop())
            if (kinds.size > 1) androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)) {
                item { Chip("All", kind == null, compact = true) { kind = null } }
                items(kinds.size) { i -> val k = kinds[i]; Chip(kindLabel(k), kind == k, compact = true) { kind = if (kind == k) null else k } }
            }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f, fill = false), state = list) {
                // Two installed extensions can share a name (the same site from two repositories): the key also has the place (#110, #111).
                items(shown.size, key = { "${shown[it].name}|$it" }) { i ->
                    val api = shown[i]
                    val pinned = api.name in pins
                    // The row and its settings button side by side (ActionRow), so ▶ reaches the button: inside the
                    // row's own selection the remote couldn't get to it.
                    val settings = remember(api) { settingsOf(api) }
                    ActionRow(onClick = { onClose(); state.choose(api) },
                        modifier = Modifier.fillMaxWidth().then(if (api == state.api) Modifier.focusRequester(current) else Modifier),
                        shape = RoundedCornerShape(8.dp), focusScale = 1f, onLongClick = { state.togglePin(api) },
                        padding = PaddingValues(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                        actions = {
                            // The extension's own settings (its sources, which channels…), as the official app's button.
                            if (settings != null) IconAction(Icons.Filled.Tune, "${api.name} settings") {
                                runCatching { settings(ctx.findActivity() ?: ctx) }.onFailure { io.github.sherazi5110.cloudstream.App.toast("Couldn't open its settings: ${it.message ?: it}") }
                            }
                        }) {
                        Box(Modifier.size(22.dp)) { if (api == state.api) Icon(Icons.Filled.Check, null, tint = Palette.accent) }
                        // The name takes the row, so the buttons line up on the right whatever its length.
                        Text(api.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 10.dp).weight(1f).heightIn(min = 44.dp).wrapContentHeight(Alignment.CenterVertically))
                        if (pinned) Icon(Icons.Filled.Star, "Pinned", tint = Palette.accent, modifier = Modifier.padding(start = 10.dp).size(18.dp))
                    }
                }
            }
            // Installed extensions that aren't in this list, and why (one was installed but missing, with no reason given).
            val missing = remember(state.providers) { missingFromHome() }
            if (missing.isNotEmpty()) Text("Not here: " + missing.joinToString("; "), style = MaterialTheme.typography.bodySmall, color = Palette.muted,
                maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))
            Text("Hold an extension to pin it to the top", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
        }
    }
    // The remote starts on the extension shown now.
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { current.requestFocus() } }
}

/**
 * Up next: the next episode of each show whose last episode you finished (newest first); OK plays it. Nothing shows
 * when there's none.
 */
@Composable
fun UpNextRow(cardWidth: androidx.compose.ui.unit.Dp) {
    var version by remember { mutableStateOf(0) }
    androidx.compose.runtime.DisposableEffect(Unit) { val off = Library.onChange { version++ }; onDispose { off() } }
    // Starts from the last answer, so the row is there at once when you come back to Home and the rows below it
    // don't shift (Home then reopened at the wrong place).
    val profile = io.github.sherazi5110.cloudstream.Profiles.current.id
    val items by androidx.compose.runtime.produceState(HomeRowsMemory.upNext.takeIf { it.first == profile }?.second.orEmpty(), version, profile) {
        value = runCatching { io.github.sherazi5110.cloudstream.UpNext.items() }.getOrDefault(value).also { HomeRowsMemory.upNext = profile to it }
    }
    if (items.isEmpty()) return
    val edge = if (isWide) 40.dp else 16.dp
    Column(Modifier.padding(top = 12.dp)) {
        SectionTitle("Up next", Modifier.padding(horizontal = edge))
        TvRowScroll { rowState -> LazyRow(state = rowState, contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            uniqueItems(items, key = { "up|${it.api.name}|${it.response.url}" }) { u ->
                val ep = listOfNotNull(u.next.season?.let { "S$it" }, u.next.episode?.let { "E$it" }).joinToString("").ifBlank { u.next.label }
                // OK opens the show's page (its episodes, More like this); holding marks this episode watched.
                WideCard(u.response.name, listOfNotNull(ep, u.next.name).joinToString(" · "), u.next.posterUrl ?: u.response.backgroundPosterUrl ?: u.response.posterUrl,
                    0f, cardWidth, onLongClick = {
                        Library.markWatched(u.api.name, u.entry.url, u.entry.name, u.entry.posterUrl, listOf(u.next.data to u.next.label))
                        io.github.sherazi5110.cloudstream.App.toast("${u.response.name} ${ep.ifBlank { u.next.label }} marked watched")
                    }) { Nav.open(Screen.Details(u.api.name, u.entry.url, u.entry.name, u.entry.posterUrl ?: u.response.posterUrl)) }
            }
        } }
    }
}

/** Home rows found to have wide (landscape) pictures, by extension and row name. */
internal object WideRows {
    val wide = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
}

/** Home's rows that load separately, as last shown. */
internal object HomeRowsMemory {
    /** With the profile it belongs to: another profile never sees it. */
    var upNext: Pair<String, List<io.github.sherazi5110.cloudstream.UpNext.Item>> = "" to emptyList()
    var mdb: Pair<String, List<io.github.sherazi5110.cloudstream.MdbList.Row>> = "" to emptyList()
}

/** Your MDBList lists (Settings → Metadata & integrations), a row each. */
@Composable
fun MdbListRows(posterWidth: androidx.compose.ui.unit.Dp) {
    val key = io.github.sherazi5110.cloudstream.Profiles.current.id + "|" + io.github.sherazi5110.cloudstream.Settings.mdblistKey + io.github.sherazi5110.cloudstream.Settings.mdblistLinks
    val rows by androidx.compose.runtime.produceState(HomeRowsMemory.mdb.takeIf { it.first == key }?.second.orEmpty(), key) {
        value = runCatching { io.github.sherazi5110.cloudstream.MdbList.rows() }.getOrDefault(emptyList()).also { HomeRowsMemory.mdb = key to it }
    }
    val edge = if (isWide) 40.dp else 16.dp
    Column {
        rows.forEach { row ->
            Column(Modifier.padding(top = 12.dp)) {
                SectionTitle(row.title, Modifier.padding(horizontal = edge))
                TvRowScroll { rowState -> LazyRow(state = rowState, contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (isWide) 14.dp else 10.dp)) {
                    val ranks = if (isRankedRow(row.title)) row.items.take(10).mapIndexed { i, it -> it.url to i + 1 }.toMap() else emptyMap()
                    uniqueItems(row.items, key = { "mdb|${row.title}|${it.url}" }) { item ->
                        val card = @Composable {
                            PosterCard(item, posterWidth) { openTitle(item) }
                        }
                        ranks[item.url]?.let { RankedPoster(it, posterWidth, card) } ?: card()
                    }
                } }
            }
        }
    }
}

@Composable
fun ContinueRow(entries: List<WatchEntry>, cardWidth: androidx.compose.ui.unit.Dp, onFocus: ((WatchEntry) -> Unit)? = null) {
    val edge = if (isWide) 40.dp else 16.dp
    Column(Modifier.padding(top = 12.dp)) {
        SectionTitle("Continue Watching", Modifier.padding(horizontal = edge))
        val first = remember { androidx.compose.ui.focus.FocusRequester() }
        val firstKey = entries.firstOrNull()?.let { "${it.apiName}|${it.url}" }
        TvRowScroll(first) { rowState -> LazyRow(state = rowState,
            contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            uniqueItems(entries, key = { "${it.apiName}|${it.url}" }) { e ->
                var menu by remember { mutableStateOf(false) }
                // The remote's Menu key opens the same menu as a long press.
                Box(Modifier.onPreviewKeyEvent {
                    if (it.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_MENU && it.type == KeyEventType.KeyUp) { menu = true; true } else false
                }) {
                    WideCard(
                        e.name, e.leftText(), e.posterUrl, e.progress.toFloat(), cardWidth,
                        modifier = if ("${e.apiName}|${e.url}" == firstKey) Modifier.focusRequester(first) else Modifier,
                        onFocus = onFocus?.let { { it(e) } },
                        onLongClick = { menu = true },
                        onClick = { openTitle(e) },
                    )
                    WatchedMenu(menu, e) { menu = false }
                }
            }
        } }
    }
}

/** Long-press / Menu key on a Continue Watching card: ✓ watched or ✕ remove. */
@Composable
fun WatchedMenu(open: Boolean, e: WatchEntry, onDismiss: () -> Unit) {
    DropdownMenu(open, onDismissRequest = onDismiss, modifier = Modifier.freshOkOnly()) {
        DropdownMenuItem(text = { Text("Mark as watched") }, leadingIcon = { Icon(Icons.Filled.Check, null) },
            onClick = { onDismiss(); Library.markWatched(e) })
        DropdownMenuItem(text = { Text("Remove from Continue Watching") }, leadingIcon = { Icon(Icons.Filled.Close, null) },
            onClick = { onDismiss(); Library.removeHistory(e.apiName, e.url) })
    }
}

@Composable
fun CatalogRow(
    section: io.github.sherazi5110.cloudstream.Engine.HomeSection,
    posterWidth: androidx.compose.ui.unit.Dp,
    onFocus: ((SearchResponse) -> Unit)? = null,
) {
    val edge = if (isWide) 40.dp else 16.dp
    Column(Modifier.padding(top = 12.dp)) {
        val viewAll = { Nav.open(Screen.Catalog(section.api.name, section.section.name, section.list.name)) }
        // On TV the poster-sized tile at the end of the row is the way in; touch also gets the link.
        SectionTitle(
            section.list.name, Modifier.padding(horizontal = edge),
            action = if (isTv) null else "View all",
        ) { viewAll() }
        val first = remember { androidx.compose.ui.focus.FocusRequester() }
        val firstUrl = section.list.list.firstOrNull()?.url
        TvRowScroll(if (firstUrl != null) first else null) { rowState -> LazyRow(state = rowState,
            contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isWide) 14.dp else 10.dp),
        ) {
            val ranked = isRankedRow(section.list.name) || isRankedRow(section.section.name)
            val ranks = if (ranked) section.list.list.take(10).mapIndexed { i, it -> it.url to i + 1 }.toMap() else emptyMap()
            // Wide pictures: the extension says so for this row, or its first picture turned out wider than tall.
            val rowKey = section.api.name + "|" + section.list.name
            val wide = section.list.isHorizontalImages || WideRows.wide[rowKey] == true
            val width = if (wide) posterWidth * 1.8f else posterWidth
            uniqueItems(section.list.list, key = { it.url }) { item ->
                val card = @Composable {
                    PosterCard(item, width, modifier = if (item.url == firstUrl) Modifier.focusRequester(first) else Modifier,
                        onFocus = onFocus?.let { { it(item) } }, wide = wide,
                        onImageSize = if (item.url == firstUrl && !wide) { w, h -> if (w > h * 1.2f) WideRows.wide[rowKey] = true } else null) { openTitle(item) }
                }
                ranks[item.url]?.let { RankedPoster(it, width, card) } ?: card()
            }
            item(key = "view-all") { ViewAllTile(section.list.name, posterWidth) { viewAll() } }
        } }
    }
}

// ---------------------------------------------------------------- wide (landscape, TV)

/**
 * TV and tablet Home: the title's artwork fills the screen (under the floating top bar), its details over it (what
 * it's #1 in, title or logo, facts, plot, Play · More info · + My list), the extension picker and Catalogs under the
 * bar, then Continue watching and the catalog rows. The title slides by itself every 9 seconds.
 */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun WideHome(state: HomeState) {
    val list = state.wideList
    // Every top title can be swiped to (as on phones); the setting and memory saver only stop the automatic sliding.
    // Before, they cut the banner to one title, so tablets and TVs couldn't swipe it at all.
    val featured = state.featured
    val autoSlide = io.github.sherazi5110.cloudstream.Settings.heroSlider && !io.github.sherazi5110.cloudstream.Memory.saver
    val pager = rememberPagerState { featured.size.coerceAtLeast(1) }
    var holding by remember { mutableStateOf(false) }
    LaunchedEffect(featured.size, holding, autoSlide) {
        while (autoSlide && featured.size > 1 && !holding) {
            delay(9_000)
            pager.animateScrollToPage((pager.currentPage + 1) % featured.size)
        }
    }
    val current = featured.getOrNull(pager.currentPage.coerceIn(0, (featured.size - 1).coerceAtLeast(0)))
    // TV: the poster the remote is on, after a short pause (moving quickly along a row doesn't load each one). Its
    // artwork, title and plot show at the top while the rows are browsed.
    var browsing by remember { mutableStateOf<SearchResponse?>(null) }
    var shown by remember { mutableStateOf<SearchResponse?>(null) }
    LaunchedEffect(browsing) { if (browsing == null) shown = null else { delay(450); shown = browsing } }
    // The top bar steps aside while the rows scroll up under it.
    val scrolled by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf { list.firstVisibleItemIndex > 0 } }
    LaunchedEffect(scrolled) { TopNavState.hiddenOnHome = scrolled }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { TopNavState.hiddenOnHome = false } }
    val scope = rememberCoroutineScope()
    // TV: Play gets the first selection once per visit to Home. The banner's first page is drawn again each time the
    // banner slides round to it (and when the rows scroll back up), and it took the selection from the rows below.
    val firstFocus = remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heroHeight = (maxHeight * 0.7f).coerceIn(360.dp, 680.dp)
        // The background is always the banner's title: following each selected poster redrew the whole screen on
        // every move with the remote (slow, and busy to look at).
        val browsingInfo = false
        Backdrop(if (browsingInfo) shown else current, Modifier.fillMaxWidth().height(maxHeight * 0.92f), dim = scrolled && !browsingInfo)
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides if (isTv) LowerScroll else MinimalScroll) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = (if (io.github.sherazi5110.cloudstream.App.isTv) 96.dp else 32.dp) + LocalBottomInset.current)) {
            item(key = "banner") {
                Box(Modifier.onFocusChanged { f ->
                    holding = f.hasFocus
                    if (f.hasFocus) browsing = null
                    if (f.hasFocus && (list.firstVisibleItemIndex != 0 || list.firstVisibleItemScrollOffset != 0)) scope.launch { list.animateScrollToItem(0) }
                }) { HeroInfo(state, featured, pager, heroHeight, firstFocus) }
            }
            if (state.continueWatching.isNotEmpty()) item(key = "continue") { ContinueRow(state.continueWatching, 280.dp.poster, onFocus = { browsing = null }) }
            item(key = "upnext") { UpNextRow(280.dp.poster) }
            uniqueItems(state.sections, key = { "${it.api.name}|${it.order}" }) { section ->
                CatalogRow(section, 140.dp.poster, onFocus = null)
            }
            if (state.loading && state.sections.isEmpty()) item { Spinner(Modifier.fillMaxWidth().height(200.dp)) }
            if (state.offline && state.sections.isEmpty()) item { OfflineState(Modifier.fillMaxWidth()) { state.catalogVersion++ } }
            if (nothingCame(state)) item { NothingCame(state) }
        }
        }
        if (browsingInfo) shown?.let { FocusInfo(it, Modifier.align(Alignment.TopStart).fillMaxWidth(0.62f).height(maxHeight * 0.42f)) }
    }
    if (state.editing) HomeEditor(state) { state.editing = false }
}

/** TV, browsing the rows: the selected poster's title, facts and plot, over its artwork at the top. */
@Composable
private fun FocusInfo(item: SearchResponse, modifier: Modifier) {
    val details = rememberDetails(item.apiName, item.url)
    val info = rememberMetadata(details)
    Column(modifier.padding(start = 48.dp, top = 28.dp, end = 24.dp), verticalArrangement = Arrangement.Bottom) {
        Text(item.apiName.uppercase(), style = MaterialTheme.typography.labelMedium, color = Palette.accent)
        Text(item.name, style = MaterialTheme.typography.displayMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 6.dp))
        MetaLine(item, details)
        (details?.plot?.takeIf { it.isNotBlank() } ?: info?.overview)?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, color = Palette.text.copy(alpha = 0.8f), maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/**
 * The selected title's artwork behind Home: it fills the screen and fades into the page on the left and at the
 * bottom (film grain over it). Dims while the rows are scrolled up. With "Colours from artwork" on, its colour
 * becomes the accent.
 */
@Composable
private fun Backdrop(item: SearchResponse?, modifier: Modifier, dim: Boolean) {
    val shade by androidx.compose.animation.core.animateFloatAsState(if (dim) 0.72f else 0f, label = "dim")
    // Holding the remote moves over many cards a second: change the full-screen picture only once the selection
    // stops, so scrolling doesn't load, decode and fade a new picture for every card it passes (smoother on TVs).
    var settled by remember { mutableStateOf(item) }
    LaunchedEffect(item) {
        if (settled != null && item != null) kotlinx.coroutines.delay(260)
        settled = item
    }
    androidx.compose.animation.Crossfade(settled, modifier, label = "backdrop") { it ->
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().then(Modifier.graphicsLayerAlpha(1f - shade)).artworkFade(
                listOf(0f to 1f, 0.30f to 0.88f, 0.55f to 0.35f, 0.8f to 0f),
                listOf(0f to 0.5f, 0.18f to 0f, 0.5f to 0f, 0.78f to 0.9f, 1f to 1f))) {
            if (it != null) {
                val details = rememberDetails(it.apiName, it.url)
                val info = rememberMetadata(details)
                val art = io.github.sherazi5110.cloudstream.Metadata.artwork
                val url = info?.backdrop?.takeIf { art } ?: details?.backgroundPosterUrl ?: details?.posterUrl ?: it.posterUrl
                NetImage(url, Modifier.fillMaxSize(), details?.posterHeaders ?: it.posterHeaders, alignment = Alignment.TopCenter, placeholder = false,
                    onImage = if (ThemeState.fromArtwork) { img -> ArtworkColour.of(url ?: "", img)?.let { c -> ThemeState.artwork = c } } else null)
            }
            }
            Box(Modifier.fillMaxSize().grain())
        }
    }
}

/** Over the backdrop: the extension picker and Catalogs (under the bar), then the title's details and buttons. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun HeroInfo(state: HomeState, featured: List<SearchResponse>, pager: androidx.compose.foundation.pager.PagerState, height: androidx.compose.ui.unit.Dp,
    firstFocus: androidx.compose.runtime.MutableState<Boolean>) {
    val rowName = state.sections.firstOrNull()?.list?.name
    Box(Modifier.fillMaxWidth().height(height)) {
        // Drawn after the pager (below), so they're on top of it: the pager covered them and took their taps.
        val pickers: @Composable () -> Unit = {
            Row(Modifier.statusBarsPadding().padding(start = 48.dp, top = TopNavHeight - 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SourcePicker(state)
                HomeSearchButton()
                EditCatalogsButton(state)
                DiscoverButton()
            }
        }
        if (featured.isEmpty()) { pickers(); return@Box }
        // A pager with no picture of its own: swiping (tablets) changes the title; the backdrop follows it.
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            Box(Modifier.fillMaxSize()) { TitleInfo(featured[page], page, rowName, Modifier.align(Alignment.BottomStart), compact = height < 460.dp, firstFocus = firstFocus) }
        }
        pickers()
        if (featured.size > 1) Row(Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 30.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            repeat(featured.size) { i ->
                val selected = pager.currentPage == i
                Box(Modifier.size(width = if (selected) 30.dp else 9.dp, height = 9.dp)
                    .background(if (selected) Palette.text else Color.White.copy(alpha = 0.35f), CircleShape))
            }
        }
    }
}

@Composable
private fun TitleInfo(item: SearchResponse, rank: Int, rowName: String?, modifier: Modifier, compact: Boolean,
    firstFocus: androidx.compose.runtime.MutableState<Boolean>) {
    val details = rememberDetails(item.apiName, item.url)
    val info = rememberMetadata(details)
    val art = io.github.sherazi5110.cloudstream.Metadata.artwork
    val scope = rememberCoroutineScope()
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!isTv || rank != 0 || firstFocus.value) return@LaunchedEffect
        // The startup intro has the remote: Play is selected once it has gone. The once-per-visit mark is set only
        // after that wait (a banner reloaded meanwhile, after "Who's watching?", still gets it).
        androidx.compose.runtime.snapshotFlow { FocusKeeper.introFocused }.first { !it }
        if (firstFocus.value) return@LaunchedEffect
        firstFocus.value = true
        // Not when Back brings the last card back, nor when a card on the page already has the selection (the remote
        // moved into the rows before the banner had loaded).
        val elsewhere = FocusKeeper.current?.let { it.alive && it.focused && !it.area.nav } == true
        if (!FocusKeeper.returning && !elsewhere) runCatching { playFocus.requestFocus() }
    }
    var bookmarked by remember(item.url) { mutableStateOf(Library.isBookmarked(item.apiName, item.url)) }
    Column(modifier.padding(start = 48.dp, bottom = if (compact) 16.dp else 28.dp, end = 24.dp).widthIn(max = if (compact) 600.dp else 720.dp)) {
        val kicker = listOfNotNull(rowName?.let { "#${rank + 1} in $it" }, details?.tags?.take(3)?.takeIf { it.isNotEmpty() }?.joinToString(", "))
        if (kicker.isNotEmpty()) Text(kicker.joinToString("  ·  "), style = MaterialTheme.typography.titleMedium, color = Palette.accent.copy(alpha = 0.95f), maxLines = 1)
        val logo = details?.logoUrl ?: info?.logo?.takeIf { art }
        if (logo != null) NetImage(logo, Modifier.padding(vertical = if (compact) 6.dp else 12.dp).height(if (compact) 64.dp else 110.dp).widthIn(max = 520.dp).fillMaxWidth(),
            contentScale = ContentScale.Fit, alignment = Alignment.CenterStart, placeholder = false)
        else Text(item.name, style = MaterialTheme.typography.displayLarge.copy(
            fontSize = androidx.compose.ui.unit.TextUnit(if (compact) 34f else 52f, androidx.compose.ui.unit.TextUnitType.Sp),
            lineHeight = androidx.compose.ui.unit.TextUnit(if (compact) 38f else 56f, androidx.compose.ui.unit.TextUnitType.Sp)),
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = if (compact) 6.dp else 10.dp))
        MetaLine(item, details)
        (details?.plot?.takeIf { it.isNotBlank() } ?: info?.overview)?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, color = Palette.text.copy(alpha = 0.78f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = if (compact) 6.dp else 12.dp))
        }
        Row(Modifier.padding(top = if (compact) 12.dp else 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton("Play", Icons.Filled.PlayArrow, Modifier.focusRequester(playFocus), compact = compact) { Playback.playFrom(scope, item) }
            PillButton("More info", Icons.Filled.Info, primary = false, compact = compact) { openTitle(item) }
            PillButton(if (bookmarked) "In My list" else "My list", if (bookmarked) Icons.Filled.Check else Icons.Filled.Add, primary = false, compact = compact) {
                bookmarked = Library.toggleBookmark(io.github.sherazi5110.cloudstream.Bookmark(item.apiName, item.url, item.name, item.posterUrl,
                    item.type?.name, System.currentTimeMillis()))
            }
        }
    }
}

/** The last "poster" of every row: opens the whole catalog (easy to reach with a remote). */
@Composable
private fun ViewAllTile(title: String, width: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Column(Modifier.width(width)) {
        Column(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f).card(selectFirst = true, onClick = onClick)
                .background(Palette.surfaceHigh, RoundedCornerShape(10.dp))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(48.dp).background(Palette.accent.copy(alpha = 0.2f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Palette.accent)
            }
            Text("View all", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        }
        Text(title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp))
    }
}

/** Next to the extension picker: search only the extension Home shows (Search can then switch to all). */
@Composable
private fun HomeSearchButton(compact: Boolean = false) {
    Row(
        Modifier.card(RoundedCornerShape(50)) { Nav.searchHome() }
            .barGlass(RoundedCornerShape(50), elevation = 8)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, "Search here", tint = Palette.text, modifier = Modifier.size(18.dp))
        if (!compact) Text("Search here", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
    }
}

/** Next to the extension picker: Discover (browse by genre). */
@Composable
private fun DiscoverButton() {
    Row(
        Modifier.card(RoundedCornerShape(50)) { Nav.open(Screen.Discover) }
            .barGlass(RoundedCornerShape(50), elevation = 8)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Explore, "Discover", tint = Color.White, modifier = Modifier.size(18.dp))
        if (isWide) Text("Discover", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
    }
}

/** Next to the extension picker: opens the Home screen editor. */
@Composable
private fun EditCatalogsButton(state: HomeState) {
    Row(
        Modifier.card(RoundedCornerShape(50)) { state.editing = true }
            .barGlass(RoundedCornerShape(50), elevation = 8)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Tune, "Edit catalogs", tint = Color.White, modifier = Modifier.size(18.dp))
        if (isWide) Text("Catalogs", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
    }
}

/**
 * Home screen editor (like the Linux app's): pick an extension, then turn its catalogs on or off and
 * reorder them. "Show on Home" also switches Home to that extension.
 */
@Composable
private fun HomeEditor(state: HomeState, onClose: () -> Unit) {
    var api by remember { mutableStateOf(state.api ?: state.providers.firstOrNull()) }
    val entries = remember(api) { androidx.compose.runtime.mutableStateListOf<io.github.sherazi5110.cloudstream.Catalogs.Entry>().apply {
        api?.let { addAll(io.github.sherazi5110.cloudstream.Catalogs.all(it)) }
    } }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        DialogGlass()
        Column(
            Modifier.padding(24.dp).widthIn(max = 640.dp).fillMaxWidth().fillMaxHeight(0.9f)
                .glassPanel(RoundedCornerShape(22.dp), blur = false).padding(20.dp),
        ) {
            Text("Home screen", style = MaterialTheme.typography.headlineSmall)
            Text("Pick an extension, then choose and order its catalogs.", style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                uniqueItems(state.providers, key = { it.name }) { p ->
                    val selected = p == api
                    Chip(p.name, selected, compact = true) { api = p }
                }
            }
            LazyColumn(Modifier.weight(1f).padding(top = 10.dp)) {
                val entryKeys = uniqueKeys(entries) { it.section.name }
                items(entries.size, key = { entryKeys[it] }) { i ->
                    val e = entries[i]
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).card(RoundedCornerShape(8.dp), focusScale = 1.02f) { entries[i] = e.copy(enabled = !e.enabled) }
                            .padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (e.enabled) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank, null,
                                tint = if (e.enabled) Palette.accent else Palette.muted)
                            Text(e.section.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 12.dp), color = if (e.enabled) Color.White else Palette.muted)
                        }
                        IconAction(Icons.Filled.KeyboardArrowUp, "Move up") { if (i > 0) { entries.removeAt(i); entries.add(i - 1, e) } }
                        IconAction(Icons.Filled.KeyboardArrowDown, "Move down") { if (i < entries.lastIndex) { entries.removeAt(i); entries.add(i + 1, e) } }
                    }
                }
            }
            // Wraps onto a second line on a small phone (Save & show was cut off).
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Reset", null, primary = false, compact = true) {
                    api?.let { a -> io.github.sherazi5110.cloudstream.Catalogs.reset(a); entries.clear(); entries.addAll(io.github.sherazi5110.cloudstream.Catalogs.all(a)) }
                }
                PillButton("Cancel", null, primary = false, compact = true) { onClose() }
                PillButton("Save & show", Icons.Filled.Check, compact = true) {
                    api?.let { a ->
                        io.github.sherazi5110.cloudstream.Catalogs.save(a, entries.toList())
                        if (a != state.api) state.choose(a)
                    }
                    onClose()
                }
            }
        }
    }
}

/** Online, finished loading, and the extension gave Home nothing (its site down or blocked, or every catalog off). */
private fun nothingCame(state: HomeState) = !state.loading && !state.offline && state.sections.isEmpty() && state.api != null

/** Instead of an empty, black Home: what happened and what to do. */
@Composable
private fun NothingCame(state: HomeState) {
    val api = state.api ?: return
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Nothing came from ${api.name}", style = MaterialTheme.typography.titleLarge)
        Text("Its website may be down or blocked on this network, or all its catalogs are switched off (Catalogs, top left). " +
            "Try again, or pick another extension at the top left.",
            style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = Palette.muted)
        io.github.sherazi5110.cloudstream.Engine.homeErrors[api.name]?.let {
            Text("Last problem: $it", style = MaterialTheme.typography.bodySmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = Palette.muted)
        }
        PillButton("Try again", Icons.Filled.Refresh, compact = true, modifier = Modifier.padding(top = 6.dp)) {
            io.github.sherazi5110.cloudstream.Engine.homeErrors.remove(api.name)
            state.catalogVersion++
        }
    }
}

/** Each installed extension with nothing in Home's list, with the reason: failed to load, hidden, or no Home page. */
private fun missingFromHome(): List<String> {
    val pm = io.github.sherazi5110.cloudstream.PluginManager
    return pm.installed().mapNotNull { data ->
        val name = data.name ?: data.internalName
        pm.failures[data.internalName]?.let { return@mapNotNull "$name couldn't load (${(it.message ?: it.javaClass.simpleName).take(80)})" }
        val plugin = pm.loaded.values.firstOrNull { it.data.internalName == data.internalName } ?: return@mapNotNull null
        val apis = plugin.providers
        when {
            apis.isEmpty() -> "$name added no source (open its settings in Extensions)"
            apis.none { it.hasMainPage } -> null // search-only extensions are expected here
            apis.none { it.hasMainPage && io.github.sherazi5110.cloudstream.ContentFilter.allows(it) } ->
                "$name is hidden by Settings → Providers (preferred media or languages) or this profile"
            else -> null
        }
    }
}

private val pickerKinds: List<com.lagradost.cloudstream3.TvType> = listOf("Movie", "TvSeries", "Anime", "AsianDrama", "Cartoon", "Documentary", "Live", "Others")
    .map { com.lagradost.cloudstream3.TvType.valueOf(it) }

private fun kindLabel(t: com.lagradost.cloudstream3.TvType) = when (t) {
    com.lagradost.cloudstream3.TvType.Movie -> "Movies"; com.lagradost.cloudstream3.TvType.TvSeries -> "TV series"
    com.lagradost.cloudstream3.TvType.AsianDrama -> "Asian drama"; com.lagradost.cloudstream3.TvType.Cartoon -> "Cartoons"
    com.lagradost.cloudstream3.TvType.Documentary -> "Documentaries"; com.lagradost.cloudstream3.TvType.Live -> "Livestreams"
    else -> t.name
}

/** The settings screen of the extension that added [api], if it has one. */
private fun settingsOf(api: com.lagradost.cloudstream3.MainAPI): ((android.content.Context) -> Unit)? =
    io.github.sherazi5110.cloudstream.PluginManager.loaded.values.firstOrNull { it.instance.filename == api.sourcePlugin }
        ?.let { (it.instance as? com.lagradost.cloudstream3.plugins.Plugin)?.openSettings }
