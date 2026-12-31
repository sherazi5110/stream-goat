package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.Engine
import io.github.sherazi5110.cloudstream.yt.Yt
import io.github.sherazi5110.cloudstream.yt.YouTubeApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the YouTube tab shows: one of its sections, a search, a channel or a playlist. */
private sealed interface YtPage {
    data class Section(val name: String) : YtPage
    data class Search(val query: String) : YtPage
    data class Channel(val item: Yt.Item) : YtPage
    data class Playlist(val item: Yt.Item) : YtPage
    /** One of Home's topics (Music, Trending, Live…). */
    data class Topic(val name: String) : YtPage
}

/** A page's videos, loaded once and kept while you move around the app. */
private class YtFeed {
    val items = mutableStateListOf<Yt.Item>()
    var last: Yt.Row? = null
    /** Shelves with more pages, continued in turn. */
    val pending = ArrayDeque<Yt.Row>()
    /** YouTube's own shelves with a title (Live now, Top music videos…), shown as rows on TVs and tablets. */
    // Replaced whole (never changed in place): the screen can be drawing it while a page loads (crash on 14.0.4).
    var shelves by mutableStateOf<List<Yt.Row>>(emptyList())
    var loading by mutableStateOf(false)
    var done by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    /** Each page keeps its own place: one shared list state opened a channel already scrolled, and Back lost Home's. */
    val grid = androidx.compose.foundation.lazy.grid.LazyGridState()
    val list = androidx.compose.foundation.lazy.LazyListState()
}

private object YtTab {
    // No Shorts (not wanted): no section for them, and they're left out of every page.
    val sections = listOf("Home" to Icons.Filled.Home, "Subscriptions" to Icons.Filled.Subscriptions,
        "History" to Icons.Filled.History, "Playlists" to Icons.Filled.PlaylistPlay)
    val stack = mutableStateListOf<YtPage>(YtPage.Section("Home"))
    val feeds = HashMap<YtPage, YtFeed>()
    /** The channels' pages, by channel. */
    val channels = HashMap<String, YtChannelPage>()
    fun channel(p: YtPage.Channel) = channels.getOrPut(p.item.channelId ?: p.item.title) { YtChannelPage(p.item) }
    var query by mutableStateOf("")
    /** The account version the pages were loaded for. */
    var loadedFor = -1
    /** Goes up with Refresh: the page showing loads again. */
    var refreshes by mutableStateOf(0)
    fun refresh() {
        Yt.forgetPages()
        feeds.clear(); channels.clear(); homeChips.clear()
        refreshes++
    }

    /**
     * Home's row, as in MeeTube: All, your most-watched channels (from your history), then topics. The selected one
     * shows under Home (null: All).
     */
    val homeChips = mutableStateListOf<Pair<String, YtPage>>()
    var homeChip by mutableStateOf<YtPage?>(null)
    val topics = listOf("Music", "Bollywood", "Technology", "Live", "News", "Gaming", "Sports")
    fun loadChips(scope: CoroutineScope) {
        if (homeChips.isNotEmpty()) return
        homeChips += topics.map { it to YtPage.Topic(it) }
        if (!Yt.signedIn) return
        // On the main thread: the chip rows read this list while drawing, and a change from a background thread
        // closed the app (as Shelves did in 14.0.4). The history request moves itself off it.
        scope.launch(Dispatchers.Main) {
            val channels = runCatching { Yt.history().items }.getOrDefault(emptyList())
                .filter { it.channelId != null }.groupBy { it.channelId }.entries.sortedByDescending { it.value.size }.take(8)
                .map { (id, v) ->
                    val name = v.first().subtitle.substringBefore('•').trim()
                    name to YtPage.Channel(v.first().copy(videoId = null, playlistId = null, channelId = id, title = name,
                        type = com.liskovsoft.mediaserviceinterfaces.data.MediaItem.TYPE_CHANNEL))
                }.filter { it.first.isNotBlank() }
            homeChips.addAll(0, channels)
        }
    }
    /** "Can't find anything to watch?" and other rows that aren't videos. */
    private fun keep(r: Yt.Row) = r.items.any { it.isVideo || it.isChannel || it.isPlaylist } && !r.title.startsWith("Can't find")

    fun needsSignIn(p: YtPage) = p is YtPage.Section && p.name in setOf("Subscriptions", "History", "Playlists") && !Yt.signedIn

    fun load(scope: CoroutineScope, p: YtPage, f: YtFeed) {
        if (f.loading || f.done || needsSignIn(p)) return
        f.loading = true; f.error = null
        // Main thread: the pages' lists change only there (from a background thread they closed the app mid-scroll);
        // the requests themselves run on IO.
        scope.launch(Dispatchers.Main) {
            runCatching {
                if (f.last != null || f.pending.isNotEmpty()) {
                    // Every shelf with more pages continues in turn (only the last one did, so Home ended early),
                    // and a page that adds nothing new (all Shorts) asks the next one.
                    repeat(4) {
                        val row = f.pending.removeFirstOrNull() ?: f.last?.also { f.last = null } ?: run { f.done = true; return@runCatching }
                        // A page that fails stays to be asked again (Try again went back to the first page).
                        val next = try { Yt.more(row) } catch (e: Exception) { f.pending.addFirst(row); throw e }
                        if (next != null) { f.pending.addLast(next); if (add(f, next.items) > 0) return@runCatching }
                    }
                    return@runCatching
                }
                when (p) {
                    is YtPage.Section -> when (p.name) {
                        "Home" -> rows(f, Yt.home())
                        "Shorts" -> one(f, Yt.shorts())
                        "Subscriptions" -> one(f, Yt.subscriptions())
                        "History" -> one(f, Yt.history())
                        else -> one(f, Yt.playlists())
                    }
                    is YtPage.Search -> rows(f, Yt.search(p.query))
                    is YtPage.Channel -> rows(f, Yt.channel(p.item))
                    is YtPage.Playlist -> one(f, Yt.open(p.item))
                    // Live, News, Gaming and Sports are YouTube's own feeds; the others are searches (YouTube's Music
                    // and Trending feeds came back empty).
                    is YtPage.Topic -> rows(f, when (p.name) {
                        "Live" -> Yt.live(); "News" -> Yt.news(); "Gaming" -> Yt.gaming(); "Sports" -> Yt.sports()
                        "Music" -> Yt.search("new music videos"); "Bollywood" -> Yt.search("bollywood songs")
                        else -> Yt.search(p.name.lowercase())
                    })
                }
            }.onFailure { f.error = it.message ?: it.toString() }
            if (f.items.isEmpty() && f.error == null) f.done = true
            f.loading = false
        }
    }

    private fun add(f: YtFeed, list: List<Yt.Item>): Int {
        val have = f.items.mapNotNullTo(HashSet()) { it.videoId ?: it.playlistId ?: it.channelId }
        val fresh = list.filter { !it.shorts && (it.videoId ?: it.playlistId ?: it.channelId)?.let(have::add) == true }
        f.items += fresh
        return fresh.size
    }
    private fun one(f: YtFeed, r: Yt.Row) { f.last = r; add(f, r.items); if (r.items.isEmpty()) f.done = true }
    private suspend fun rows(f: YtFeed, flow: kotlinx.coroutines.flow.Flow<List<Yt.Row>>) {
        flow.collect { rows ->
            val kept = rows.filter(::keep); kept.forEach { add(f, it.items) }
            f.shelves = (kept.filter { r -> r.title.isNotBlank() && r.items.count { !it.shorts } >= 3 }
                .map { r -> r.copy(items = r.items.filter { !it.shorts }) })
            // Every shelf that has more pages, not only the last one.
            f.pending.clear(); f.pending.addAll(kept.filter { it.raw?.nextPageKey != null })
            f.last = null
        }
    }

    fun go(p: YtPage) { if (stack.lastOrNull() != p) stack += p }
    fun section(name: String) {
        if (stack.size == 1 && stack[0] == YtPage.Section(name)) { refresh(); return }
        stack.clear(); stack += YtPage.Section(name)
    }
    fun reloadAll() { feeds.clear(); channels.clear() }
}

/** The YouTube tab, the same on phones, tablets and TVs: YouTube's videos as the app's own cards, played in the app's player. */
@Composable
fun YouTubeScreen() {
    val scope = rememberCoroutineScope()
    // Never empty: Back pressed twice quickly ran with the old "more than one page" and removed the last page (crash).
    val page = YtTab.stack.lastOrNull() ?: YtPage.Section("Home")
    // Back: the previous page, then from a topic chip to All, then from Subscriptions/History… to Home; then out.
    BackHandler(enabled = YtTab.stack.size > 1 || YtTab.homeChip != null || YtTab.stack.lastOrNull() != YtPage.Section("Home")) {
        when {
            YtTab.stack.size > 1 -> YtTab.stack.removeAt(YtTab.stack.lastIndex)
            YtTab.homeChip != null -> YtTab.homeChip = null
            else -> YtTab.section("Home")
        }
    }
    LaunchedEffect(Unit) { if (!ytOfflineForTests) { Yt.init(App.context); Yt.refreshAccount() } }
    var signingIn by remember { mutableStateOf(false) }
    val wide = isWide || isTv
    val edge = if (wide) 24.dp else 12.dp
    val onHome = page == YtPage.Section("Home")
    if (onHome) LaunchedEffect(Yt.accountVersion, YtTab.refreshes) { YtTab.loadChips(App.scope) }
    Row(Modifier.fillMaxSize().padding(start = edge, end = edge, top = 8.dp)) {
        if (wide) {
            Rail(page)
            Spacer(Modifier.width(18.dp))
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // A channel has a page of its own, with its own bar.
            if (page is YtPage.Channel) { ChannelPage(page, scope, wide) { signingIn = true }; return@Column }
            TopRow(onHome && wide, onSignIn = { signingIn = true })
            if (!wide) LazyRow(Modifier.bleed(edge), contentPadding = PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                YtTab.sections.forEach { (name, icon) ->
                    item { Chip(name, (page as? YtPage.Section)?.name == name, compact = true, icon = icon) { YtTab.section(name) } }
                }
            }
            val title = when (page) {
                is YtPage.Search -> "Results for \"${page.query}\""
                is YtPage.Channel -> null
                is YtPage.Playlist -> page.item.title
                is YtPage.Topic -> page.name
                // The rail shows only icons: the section's name heads the page (Home has its chips instead).
                is YtPage.Section -> page.name.takeIf { wide && page.name != "Home" }
            }
            if (page is YtPage.Playlist) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(page.item.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                // Play all: the first video, the playlist as Up next (autoplay goes through it).
                YtTab.feeds[page]?.items?.firstOrNull { it.isVideo }?.let { first ->
                    PillButton("Play all", androidx.compose.material.icons.Icons.Filled.PlayArrow, compact = true) {
                        Nav.open(Screen.YtWatch(first.copy(playlistId = page.item.playlistId ?: first.playlistId)))
                    }
                }
            } else title?.let { Text(it, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            // Phones: Home's chips under the search (TVs and tablets have them inside the search bar).
            if (onHome && !wide) LazyRow(Modifier.bleed(edge), contentPadding = PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Chip("All", YtTab.homeChip == null, compact = true) { YtTab.homeChip = null } }
                YtTab.homeChips.forEach { (label, p) -> item { Chip(label, YtTab.homeChip == p, compact = true) { YtTab.homeChip = p } } }
            }
            if (YtTab.needsSignIn(page)) EmptyState("Sign in to see your ${(page as YtPage.Section).name.lowercase()}",
                "Sign in with your Google account: you get your own Home feed, subscriptions, history and playlists, here and in Music.",
                button = "Sign in") { signingIn = true }
            else Feed(if (onHome) YtTab.homeChip ?: page else page, scope, wide)
        }
    }
    if (signingIn) YouTubeSignIn { signingIn = false }
}

/** The side bar of TVs and tablets: a tall glass pill of round icons, like YouTube's TV app; Settings at its foot. */
@Composable
private fun Rail(page: YtPage) {
    val shape = RoundedCornerShape(50)
    // A phone held sideways hasn't the height for every icon: there they scroll.
    val low = lowScreen
    Column(Modifier.width(if (isTv) 76.dp else 68.dp).fillMaxHeight().padding(bottom = if (low) 8.dp else 16.dp)
        .barGlass(shape).then(if (low) Modifier.clip(shape).verticalScroll(rememberScrollState()) else Modifier).padding(vertical = if (low) 10.dp else 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (low) 4.dp else 12.dp)) {
        YtTab.sections.forEach { (name, icon) ->
            RailIcon(icon, name, (page as? YtPage.Section)?.name == name) { YtTab.section(name) }
        }
        if (!low) Spacer(Modifier.weight(1f))
        RailIcon(Icons.Filled.Settings, "YouTube settings", false) {
            Nav.open(Screen.SettingsPage(Section.YOUTUBE.name))
        }
    }
}

@Composable
private fun RailIcon(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val size = if (isTv) 52.dp else 48.dp
    Box(Modifier.size(size).card(CircleShape, focusScale = 1.12f, onClick = onClick)
        .then(if (on) Modifier.background(Palette.accentBrush, CircleShape) else Modifier),
        contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (on) Palette.onAccent else Palette.text.copy(alpha = 0.9f), modifier = Modifier.size(24.dp))
    }
}

/**
 * One glass pill across the top: search, then (TVs and tablets, on Home) All, your channels and topics, like YouTube's
 * TV app; refresh and your account beside it.
 */
@Composable
private fun TopRow(chips: Boolean, onSignIn: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.weight(1f).height(56.dp).barGlass(RoundedCornerShape(50)).padding(start = 6.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(YtTab.query, { YtTab.query = it }, singleLine = true, placeholder = { Text("Search YouTube", maxLines = 1) },
                leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(50),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                    YtTab.query.trim().takeIf { it.isNotEmpty() }?.let { q -> YtTab.feeds.remove(YtPage.Search(q)); YtTab.go(YtPage.Search(q)) }
                }),
                colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Color.Transparent, focusedContainerColor = Color.White.copy(alpha = 0.06f),
                    unfocusedBorderColor = Color.Transparent, focusedBorderColor = Palette.accent.copy(alpha = 0.7f)),
                modifier = Modifier.tvKeyboard().then(if (chips) Modifier.width(if (isTv) 280.dp else 250.dp) else Modifier.weight(1f)).dpadLeaves())
            if (chips) {
                Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(26.dp).background(Color.White.copy(alpha = 0.16f)))
                LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    item { PillTab("All", YtTab.homeChip == null) { YtTab.homeChip = null } }
                    YtTab.homeChips.forEach { (label, p) -> item { PillTab(label, YtTab.homeChip == p) { YtTab.homeChip = p } } }
                }
            }
        }
        // Refresh: the page showing (Home: new recommendations) loads again. Tapping the section you're on does it too.
        if (isWide || isTv) YtTopPill(Modifier.weight(0.42f, fill = false))
        RoundButton(Icons.Filled.Refresh, "Refresh", size = 48.dp) { YtTab.refresh() }
        Box {
            // A phone: the name would leave the search box no room.
            if (!isWide && !isTv && (Yt.signedIn || smallPhone)) RoundButton(Icons.Filled.AccountCircle, if (Yt.signedIn) Yt.accountName ?: "You" else "Sign in", size = 48.dp) { if (Yt.signedIn) menu = true else onSignIn() }
            else if (Yt.signedIn) Chip(Yt.accountName ?: "You", false, icon = Icons.Filled.AccountCircle) { menu = true }
            else Chip("Sign in", false, icon = Icons.Filled.AccountCircle) { onSignIn() }
            DropdownMenu(menu, { menu = false }) {
                if (!isWide && !isTv) Yt.accountName?.let { Text(it, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) }
                DropdownMenuItem(text = { Text("Your playlists (Watch later, Liked videos)") }, onClick = { menu = false; YtTab.section("Playlists") })
                DropdownMenuItem(text = { Text("Sign out") }, onClick = {
                    menu = false
                    App.scope.launch(Dispatchers.Main) { Yt.signOut(); YtTab.reloadAll(); YtTab.section("Home") }
                })
            }
        }
    }
}

/** A choice inside the top pill: the accent when chosen, plain text otherwise (YouTube TV's "All · Music · Gaming"). */
@Composable
private fun PillTab(label: String, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
        color = if (on) Palette.onAccent else Palette.text, maxLines = 1,
        modifier = Modifier.card(shape, focusScale = 1.04f, onClick = onClick)
            .then(if (on) Modifier.background(Palette.accentBrush, shape) else Modifier)
            .padding(horizontal = 16.dp, vertical = 9.dp))
}

@Composable
private fun ChannelPage(page: YtPage.Channel, scope: CoroutineScope, wide: Boolean, onSignIn: () -> Unit) {
    val account = Yt.accountVersion
    if (YtTab.loadedFor != account) { YtTab.loadedFor = account; YtTab.reloadAll() }
    val channel = remember(page, account, YtTab.refreshes) { YtTab.channel(page) }
    LaunchedEffect(channel) { if (!ytOfflineForTests) channel.load(App.scope) }
    YtChannelBar(channel, wide) { if (YtTab.stack.size > 1) YtTab.stack.removeAt(YtTab.stack.lastIndex) else YtTab.section("Home") }
    YtChannelView(channel, wide, { open(scope, it) }, onSignIn)
}

@Composable
private fun Feed(page: YtPage, scope: CoroutineScope, wide: Boolean) {
    // Signing in (or out) starts every page again, with the account's own feed.
    val account = Yt.accountVersion
    if (YtTab.loadedFor != account) { YtTab.loadedFor = account; YtTab.reloadAll() }
    val feed = remember(page, account, YtTab.refreshes) { YtTab.feeds.getOrPut(page) { YtFeed() } }
    LaunchedEffect(page, account, YtTab.refreshes) { if (feed.items.isEmpty()) YtTab.load(App.scope, page, feed) }
    val state = feed.grid
    val nearEnd by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 6 } }
    LaunchedEffect(nearEnd, feed.items.size) { if (nearEnd && feed.items.isNotEmpty()) YtTab.load(App.scope, page, feed) }
    val shorts = page == YtPage.Section("Shorts")
    val cells = when {
        shorts -> GridCells.Adaptive(if (wide) 180.dp else 150.dp)
        !wide -> GridCells.Fixed(1)
        isTv -> GridCells.Adaptive(300.dp)
        else -> GridCells.Adaptive(280.dp)
    }
    // TVs and tablets: YouTube's shelves (Live now, Top music videos…) as rows, the rest of the videos under them.
    if (wide && !shorts && feed.shelves.size >= 2) { Shelves(page, feed); return }
    when {
        feed.items.isEmpty() && feed.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
        feed.items.isEmpty() && feed.error != null -> EmptyState("Couldn't load YouTube", feed.error!!, button = "Try again") { YtTab.load(App.scope, page, feed) }
        feed.items.isEmpty() && feed.done -> EmptyState("Nothing here", "YouTube sent nothing for this page.")
        else -> LazyVerticalGrid(cells, state = state, contentPadding = PaddingValues(bottom = 24.dp, top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(feed.items, key = { i, it -> (it.videoId ?: it.playlistId ?: it.channelId ?: "") + i }) { _, item ->
                VideoCard(item, shorts) { open(scope, item) }
            }
            if (feed.loading) item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { Spinner() } }
            // The next page couldn't load: said so, with Try again (the list just stopped there before).
            val moreError = feed.error
            if (moreError != null && !feed.loading) item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text("Couldn't load more: $moreError", style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(end = 12.dp))
                    PillButton("Try again", Icons.Filled.Refresh, primary = false, compact = true) { YtTab.load(App.scope, page, feed) }
                }
            }
        }
    }
}

/** Shelves as rows of cards (as in YouTube's TV app), then every other video in a grid, loading more near the end. */
@Composable
private fun Shelves(page: YtPage, feed: YtFeed) {
    val scope = rememberCoroutineScope()
    // Copies: the lists can change while the page draws.
    val shelves = feed.shelves
    val inShelves = remember(shelves) { shelves.flatMap { r -> r.items.mapNotNull { it.videoId ?: it.playlistId ?: it.channelId } }.toHashSet() }
    val rest = remember(feed.items.size, inShelves) { feed.items.toList().filter { (it.videoId ?: it.playlistId ?: it.channelId) !in inShelves } }
    val state = feed.list
    val nearEnd by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 3 } }
    LaunchedEffect(nearEnd, feed.items.size) { if (nearEnd) YtTab.load(App.scope, page, feed) }
    val cardWidth = if (isTv) 268.dp else 290.dp
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = (maxWidth / (cardWidth + 14.dp)).toInt().coerceAtLeast(1)
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 24.dp + LocalBottomInset.current)) {
            shelves.forEachIndexed { i, shelf ->
                item(key = "shelf$i|${shelf.title}") {
                    Column {
                        Text(shelf.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (i == 0) 4.dp else 20.dp, bottom = 12.dp))
                        TvRowScroll { rowState ->
                            LazyRow(state = rowState, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                itemsIndexed2(shelf.items) { item -> VideoCard(item, false, Modifier.width(cardWidth)) { open(scope, item) } }
                            }
                        }
                    }
                }
            }
            if (rest.isNotEmpty()) item(key = "more") {
                Text("More for you", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 24.dp, bottom = 12.dp))
            }
            rest.chunked(cols).forEachIndexed { r, line ->
                item(key = "r$r|" + (line.first().videoId ?: line.first().playlistId ?: line.first().channelId)) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        line.forEach { item -> VideoCard(item, false, Modifier.weight(1f)) { open(scope, item) } }
                        repeat(cols - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            if (feed.loading) item(key = "loading") { Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { Spinner() } }
        }
    }
}

/** A shelf's cards, keyed by position too (YouTube can send the same video twice in a shelf). */
private fun androidx.compose.foundation.lazy.LazyListScope.itemsIndexed2(list: List<Yt.Item>, content: @Composable (Yt.Item) -> Unit) {
    items(list.size, key = { i -> (list[i].videoId ?: list[i].playlistId ?: list[i].channelId ?: "") + "|" + i }) { i -> content(list[i]) }
}

/**
 * The picture for a card: YouTube's own 16:9 thumbnail for a video (the address in the feed was often one the TV
 * couldn't show, which left most cards blank); the feed's picture for channels and playlists.
 */
private fun thumbnailOf(item: Yt.Item): String? =
    item.videoId?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" }
        ?: item.thumbnail?.let { if (it.startsWith("//")) "https:$it" else it }

private fun open(scope: CoroutineScope, item: Yt.Item) {
    when {
        item.isChannel -> YtTab.go(YtPage.Channel(item))
        // A mix (or a playlist that starts at a video): it plays, the whole list as Up next, as in MeeTube.
        // Before, it opened as a playlist page, which YouTube doesn't send for mixes ("fromNullable result is null").
        item.isPlaylist && item.videoId != null -> Nav.open(Screen.YtWatch(item))
        item.isPlaylist -> YtTab.go(YtPage.Playlist(item))
        else -> Nav.open(Screen.YtWatch(item))
    }
}

private fun time(ms: Long): String {
    val s = ms / 1000; val h = s / 3600; val m = s % 3600 / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/**
 * A video as on YouTube's TV app: the picture with rounded corners (its length or LIVE on it), then the title and the
 * channel under it, the channel's initial beside them; no box around it, the remote's ring shows the selection.
 */
@Composable
internal fun VideoCard(item: Yt.Item, tall: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), /** On the channel's own page: its name isn't repeated. */ ofChannel: String? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.card(shape, focusScale = 1.04f, onLongClick = item.channelId?.takeIf { ofChannel == null }?.let { id ->
        { YtTab.go(YtPage.Channel(item.copy(videoId = null, playlistId = null, type = com.liskovsoft.mediaserviceinterfaces.data.MediaItem.TYPE_CHANNEL, channelId = id, title = item.subtitle.substringBefore('•').trim()))) }
    }, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (tall) 9f / 16f else 16f / 9f).clip(shape).background(Palette.pane(0.6f))) {
            NetImage(if (tall) item.thumbnail else thumbnailOf(item), Modifier.fillMaxSize())
            val badge = when {
                item.live -> "LIVE"
                item.isPlaylist -> "Playlist"
                item.durationMs > 0 -> time(item.durationMs)
                else -> item.badge
            }
            badge?.takeIf { it.isNotBlank() }?.let {
                Row(Modifier.align(Alignment.BottomEnd).padding(8.dp)
                    .background(if (item.live) Palette.live else Color.Black.copy(alpha = 0.78f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (item.live) Box(Modifier.padding(end = 4.dp).size(6.dp).background(Color.White, CircleShape))
                    Text(it, style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
            if (item.watched in 1..100) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(item.watched / 100f).height(3.dp).background(Palette.accent))
        }
        Row(Modifier.padding(top = 10.dp, start = 2.dp, end = 2.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!tall && ofChannel == null) {
                val initial = item.subtitle.trim().firstOrNull()?.uppercase() ?: "▶"
                Box(Modifier.size(32.dp).background(Palette.accentBrush, CircleShape), contentAlignment = Alignment.Center) {
                    Text(initial, style = MaterialTheme.typography.labelLarge, color = Palette.onAccent, fontWeight = FontWeight.Bold)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val under = if (ofChannel == null) item.subtitle else item.subtitle.split(" • ").filter { !it.trim().equals(ofChannel, ignoreCase = true) }.joinToString(" • ")
                if (under.isNotBlank()) Text(under, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Sign in like YouTube's TV app: a code to enter at youtube.com/activate on any phone or computer. */
@Composable
internal fun YouTubeSignIn(onClose: () -> Unit) {
    var code by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { Yt.signIn().collect { code = it } }
            .onSuccess { Yt.refreshAccount(); if (Yt.signedIn) { YtTab.reloadAll(); MusicUi.ytLists = emptyList(); App.toast("Signed in to YouTube"); onClose() } }
            .onFailure { error = it.message ?: it.toString() }
    }
    androidx.compose.material3.AlertDialog(onDismissRequest = onClose, confirmButton = {
        if (!isTv) androidx.compose.material3.TextButton(onClick = {
            runCatching { App.context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.youtube.com/activate"))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }) { Text("Open youtube.com/activate") }
    }, dismissButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text("Cancel") } },
        title = { Text("Sign in to YouTube") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("On your phone or computer, go to youtube.com/activate, sign in with Google and enter this code. " +
                    "The same account is used in YouTube and Music.", color = Palette.muted)
                when {
                    error != null -> Text("Couldn't start sign-in: $error", color = Palette.error)
                    code == null -> Spinner()
                    else -> Text(code!!, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = Palette.accentText)
                }
            }
        })
}

/** Opens a channel in the YouTube tab (from the watch page). */
internal fun YtOpenChannel(item: Yt.Item) {
    // The video can have been opened from Music: its page is in the YouTube tab.
    if (Nav.tab != Tab.YOUTUBE) Nav.select(Tab.YOUTUBE)
    YtTab.go(YtPage.Channel(item))
}

/** Tests: the YouTube tab with this channel's page, without the internet. */
internal fun ytChannelForTests(page: YtChannelPage) {
    YtTab.stack.clear(); YtTab.stack += YtPage.Section("Home"); YtTab.stack += YtPage.Channel(page.item)
    YtTab.loadedFor = Yt.accountVersion
    YtTab.channels.clear(); YtTab.channels[page.item.channelId ?: page.item.title] = page
}

/** Screenshot tests: YouTube's Home with these rows, without the internet. */
internal fun ytHomeForTests(rows: List<Yt.Row>) {
    val f = YtFeed()
    rows.forEach { r -> f.items += r.items; if (r.title.isNotBlank()) f.shelves = f.shelves + r }
    f.done = true
    YtTab.stack.clear(); YtTab.stack += YtPage.Section("Home")
    YtTab.feeds.clear(); YtTab.feeds[YtPage.Section("Home")] = f
    YtTab.homeChips.clear(); YtTab.homeChips += listOf("Majid Goraya", "PakWheels.com").map { it to YtPage.Channel(rows.first().items.first()) } + YtTab.topics.map { it to YtPage.Topic(it) }
    YtTab.homeChip = null
    YtTab.loadedFor = Yt.accountVersion
}

/** Screenshot tests: the YouTube tab draws without starting YouTube's engine. */
internal var ytOfflineForTests = false
