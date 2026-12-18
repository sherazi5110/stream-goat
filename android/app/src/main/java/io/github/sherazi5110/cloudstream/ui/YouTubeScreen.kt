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
    var loading by mutableStateOf(false)
    var done by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
}

private object YtTab {
    // No Shorts (not wanted): no section for them, and they're left out of every page.
    val sections = listOf("Home" to Icons.Filled.Home, "Subscriptions" to Icons.Filled.Subscriptions,
        "History" to Icons.Filled.History, "Playlists" to Icons.Filled.PlaylistPlay)
    val stack = mutableStateListOf<YtPage>(YtPage.Section("Home"))
    val feeds = HashMap<YtPage, YtFeed>()
    var query by mutableStateOf("")
    /** The account version the pages were loaded for. */
    var loadedFor = -1
    /** Goes up with Refresh: the page showing loads again. */
    var refreshes by mutableStateOf(0)
    fun refresh() {
        Yt.forgetPages()
        feeds.clear(); homeChips.clear()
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
        scope.launch {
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
        scope.launch {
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
    fun reloadAll() { feeds.clear() }
}

/** The YouTube tab, the same on phones, tablets and TVs: YouTube's videos as the app's own cards, played in the app's player. */
@Composable
fun YouTubeScreen() {
    val scope = rememberCoroutineScope()
    val page = YtTab.stack.last()
    BackHandler(enabled = YtTab.stack.size > 1) { YtTab.stack.removeAt(YtTab.stack.lastIndex) }
    LaunchedEffect(Unit) { Yt.init(App.context); Yt.refreshAccount() }
    var signingIn by remember { mutableStateOf(false) }
    val wide = isWide || isTv
    val edge = if (wide) 24.dp else 12.dp
    Row(Modifier.fillMaxSize().padding(start = edge, end = edge, top = 8.dp)) {
        if (wide) {
            Rail(page)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TopRow(onSignIn = { signingIn = true })
            if (!wide) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                YtTab.sections.forEach { (name, icon) ->
                    item { Chip(name, (page as? YtPage.Section)?.name == name, compact = true, icon = icon) { YtTab.section(name) } }
                }
            }
            val title = when (page) {
                is YtPage.Search -> "Results for \"${page.query}\""
                is YtPage.Channel -> page.item.title
                is YtPage.Playlist -> page.item.title
                is YtPage.Topic -> page.name
                is YtPage.Section -> null
            }
            if (page is YtPage.Playlist) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(page.item.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                // Play all: the first video, the playlist as Up next (autoplay goes through it).
                YtTab.feeds[page]?.items?.firstOrNull { it.isVideo }?.let { first ->
                    PillButton("Play all", androidx.compose.material.icons.Icons.Filled.PlayArrow, compact = true) {
                        Nav.open(Screen.YtWatch(first.copy(playlistId = page.item.playlistId ?: first.playlistId)))
                    }
                }
            } else title?.let { Text(it, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val onHome = page == YtPage.Section("Home")
            if (onHome) {
                LaunchedEffect(Yt.accountVersion, YtTab.refreshes) { YtTab.loadChips(App.scope) }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Chip("All", YtTab.homeChip == null, compact = true) { YtTab.homeChip = null } }
                    YtTab.homeChips.forEach { (label, p) -> item { Chip(label, YtTab.homeChip == p, compact = true) { YtTab.homeChip = p } } }
                }
            }
            if (YtTab.needsSignIn(page)) EmptyState("Sign in to see your ${(page as YtPage.Section).name.lowercase()}",
                "Sign in with your Google account: you get your own Home feed, subscriptions, history and playlists, here and in Music.",
                button = "Sign in") { signingIn = true }
            else Feed(if (onHome) YtTab.homeChip ?: page else page, scope, wide)
        }
    }
    if (signingIn) YouTubeSignIn { signingIn = false }
}

@Composable
private fun Rail(page: YtPage) {
    Column(Modifier.width(if (isTv) 96.dp else 80.dp).fillMaxHeight().padding(bottom = 12.dp)
        .background(Palette.pane(0.72f), RoundedCornerShape(20.dp)).border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
        .padding(vertical = 12.dp, horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        YtTab.sections.forEach { (name, icon) ->
            val on = (page as? YtPage.Section)?.name == name
            Column(Modifier.fillMaxWidth().card(RoundedCornerShape(14.dp), focusScale = 1.04f) { YtTab.section(name) }
                .background(if (on) Palette.accent.copy(alpha = 0.22f) else Color.Transparent, RoundedCornerShape(14.dp))
                .then(if (on) Modifier.border(1.dp, Palette.accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp)) else Modifier)
                .padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, null, tint = if (on) Palette.accent else Palette.text, modifier = Modifier.size(22.dp))
                Spacer(Modifier.height(4.dp))
                Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (on) Palette.text else Palette.muted)
            }
        }
    }
}

@Composable
private fun TopRow(onSignIn: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(YtTab.query, { YtTab.query = it }, singleLine = true, placeholder = { Text("Search YouTube") },
            leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(50),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = {
                YtTab.query.trim().takeIf { it.isNotEmpty() }?.let { q -> YtTab.feeds.remove(YtPage.Search(q)); YtTab.go(YtPage.Search(q)) }
            }),
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Palette.pane(0.72f), focusedContainerColor = Palette.surface,
                unfocusedBorderColor = Color.White.copy(alpha = 0.12f), focusedBorderColor = Palette.accent),
            modifier = Modifier.tvKeyboard().weight(1f).widthIn(max = 720.dp).dpadLeaves())
        // Refresh: the page showing (Home: new recommendations) loads again. Tapping the section you're on does it too.
        IconAction(Icons.Filled.Refresh, "Refresh") { YtTab.refresh() }
        Box {
            if (Yt.signedIn) Chip(Yt.accountName ?: "You", false, icon = Icons.Filled.AccountCircle) { menu = true }
            else Chip("Sign in", false, icon = Icons.Filled.AccountCircle) { onSignIn() }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem(text = { Text("Your playlists (Watch later, Liked videos)") }, onClick = { menu = false; YtTab.section("Playlists") })
                DropdownMenuItem(text = { Text("Sign out") }, onClick = {
                    menu = false
                    App.scope.launch { Yt.signOut(); YtTab.reloadAll(); YtTab.section("Home") }
                })
            }
        }
    }
}

@Composable
private fun Feed(page: YtPage, scope: CoroutineScope, wide: Boolean) {
    // Signing in (or out) starts every page again, with the account's own feed.
    val account = Yt.accountVersion
    if (YtTab.loadedFor != account) { YtTab.loadedFor = account; YtTab.reloadAll() }
    val feed = remember(page, account, YtTab.refreshes) { YtTab.feeds.getOrPut(page) { YtFeed() } }
    LaunchedEffect(page, account, YtTab.refreshes) { if (feed.items.isEmpty()) YtTab.load(App.scope, page, feed) }
    val state = rememberLazyGridState()
    val nearEnd by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 6 } }
    LaunchedEffect(nearEnd, feed.items.size) { if (nearEnd && feed.items.isNotEmpty()) YtTab.load(App.scope, page, feed) }
    val shorts = page == YtPage.Section("Shorts")
    val cells = when {
        shorts -> GridCells.Adaptive(if (wide) 180.dp else 150.dp)
        !wide -> GridCells.Fixed(1)
        isTv -> GridCells.Adaptive(300.dp)
        else -> GridCells.Adaptive(280.dp)
    }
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

/** A video as the prototype's glass card: picture with its length, the channel's initial, title and details. */
@Composable
private fun VideoCard(item: Yt.Item, tall: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().card(shape, focusScale = 1.03f, onLongClick = item.channelId?.let { id ->
        { YtTab.go(YtPage.Channel(item.copy(videoId = null, playlistId = null, type = com.liskovsoft.mediaserviceinterfaces.data.MediaItem.TYPE_CHANNEL, channelId = id, title = item.subtitle.substringBefore('•').trim()))) }
    }, onClick = onClick)
        .background(Palette.pane(0.72f), shape).border(1.dp, Color.White.copy(alpha = 0.12f), shape)) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (tall) 9f / 16f else 16f / 9f).clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))) {
            NetImage(item.thumbnail, Modifier.fillMaxSize())
            val badge = when {
                item.live -> "LIVE"
                item.isPlaylist -> "Playlist"
                item.durationMs > 0 -> time(item.durationMs)
                else -> item.badge
            }
            badge?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                        .background(if (item.live) Palette.live else Color.Black.copy(alpha = 0.75f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
            if (item.watched in 1..100) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(item.watched / 100f).height(3.dp).background(Palette.accent))
        }
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!tall) {
                val initial = item.subtitle.trim().firstOrNull()?.uppercase() ?: "▶"
                Box(Modifier.size(34.dp).background(Palette.accentBrush, CircleShape), contentAlignment = Alignment.Center) {
                    Text(initial, style = MaterialTheme.typography.labelLarge, color = Palette.onAccent, fontWeight = FontWeight.Bold)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (item.subtitle.isNotBlank()) Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                    else -> Text(code!!, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = Palette.accent)
                }
            }
        })
}

/** Opens a channel in the YouTube tab (from the watch page). */
internal fun YtOpenChannel(item: Yt.Item) { YtTab.go(YtPage.Channel(item)) }
