package io.github.sherazi5110.cloudstream.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.yt.Yt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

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
    /** Each section and its name on screen. */
    val sections = listOf("Home" to "For you", "Subscriptions" to "Following", "History" to "History", "Playlists" to "Playlists")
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
    /** Your most-watched channels' pictures and followers, asked once each, one after another, when their row shows. */
    val heads = androidx.compose.runtime.mutableStateMapOf<String, io.github.sherazi5110.cloudstream.yt.YtChannel.Head>()
    private val asked = HashSet<String>()
    val watched: List<Yt.Item> get() = homeChips.mapNotNull { (it.second as? YtPage.Channel)?.item }
    suspend fun loadHeads(list: List<Yt.Item>) {
        for (c in list) { val id = c.channelId?.takeIf { it.startsWith("UC") && asked.add(it) } ?: continue
            try { io.github.sherazi5110.cloudstream.yt.YtChannel.head(id)?.let { heads[id] = it } ?: asked.remove(id) }
            catch (e: kotlinx.coroutines.CancellationException) { asked.remove(id); throw e } }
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
    /** Phones: the title row is the search field. */
    var searching by mutableStateOf(false)
    fun endSearch() {
        searching = false; query = ""
        while (stack.size > 1 && stack.last() is YtPage.Search) stack.removeAt(stack.lastIndex)
    }
    fun search() { query.trim().takeIf { it.isNotEmpty() }?.let { q -> feeds.remove(YtPage.Search(q)); go(YtPage.Search(q)) } }
    fun reloadAll() { feeds.clear(); channels.clear() }
}

/** The YouTube tab, the same on phones, tablets and TVs: YouTube's videos as the app's own cards, played in the app's player. */
@Composable
fun YouTubeScreen() {
    val scope = rememberCoroutineScope()
    // Never empty: Back pressed twice quickly ran with the old "more than one page" and removed the last page (crash).
    val page = YtTab.stack.lastOrNull() ?: YtPage.Section("Home")
    // Back: the previous page, then from a topic chip to All, then from Subscriptions/History… to Home; then out.
    BackHandler(enabled = YtTab.searching || YtTab.stack.size > 1 || YtTab.homeChip != null || YtTab.stack.lastOrNull() != YtPage.Section("Home")) {
        when {
            YtTab.searching && (YtTab.stack.size < 2 || YtTab.stack.last() is YtPage.Search) -> YtTab.endSearch()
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
    if (!wide && page !is YtPage.Channel) { PhoneYouTube(page, scope) { signingIn = true }; if (signingIn) YouTubeSignIn { signingIn = false }; return }
    Column(Modifier.fillMaxSize().then(if (wide) Modifier else Modifier.topSafe()).padding(start = edge, end = edge, top = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // A channel has a page of its own, with its own bar.
        if (page is YtPage.Channel) { ChannelPage(page, scope, wide) { signingIn = true }; return@Column }
        val searching = YtTab.searching || page is YtPage.Search
        if (searching) SearchBar() else WideTop(page) { signingIn = true }
        if (page is YtPage.Playlist) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // The remote has its own Back.
            if (!isTv) RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", size = 44.dp) { if (YtTab.stack.size > 1) YtTab.stack.removeAt(YtTab.stack.lastIndex) else YtTab.section("Home") }
            Text(page.item.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            // Play all: the first video, the playlist as Up next (autoplay goes through it).
            YtTab.feeds[page]?.items?.firstOrNull { it.isVideo }?.let { first ->
                PillButton("Play all", androidx.compose.material.icons.Icons.Filled.PlayArrow, compact = true) {
                    Nav.open(Screen.YtWatch(first.copy(playlistId = page.item.playlistId ?: first.playlistId)))
                }
            }
        }
        when {
            searching && page !is YtPage.Search -> Text("Type a name and press Search.", style = MaterialTheme.typography.bodyLarge, color = Palette.muted, modifier = Modifier.padding(start = 4.dp))
            YtTab.needsSignIn(page) -> SignInFirst(page) { signingIn = true }
            else -> Feed(if (onHome) YtTab.homeChip ?: page else page, scope, wide)
        }
    }
    if (signingIn) YouTubeSignIn { signingIn = false }
}

@Composable
private fun SignInFirst(page: YtPage, onSignIn: () -> Unit) = EmptyState("Sign in to see your ${(page as YtPage.Section).name.lowercase()}",
    "Sign in with your Google account: you get your own Home feed, subscriptions, history and playlists, here and in Music.", button = "Sign in") { onSignIn() }

/** The upright phone's YouTube: its title, For you · Following · History · Playlists, your channels and topics, and the videos. */
@Composable
private fun PhoneYouTube(page: YtPage, scope: CoroutineScope, onSignIn: () -> Unit) {
    val searching = YtTab.searching || page is YtPage.Search
    val onHome = page == YtPage.Section("Home")
    val feed = if (onHome) YtTab.homeChip ?: page else page
    var more by remember { mutableStateOf(false) }
    PhonePage(listOf(feed, searching), header = {
        when {
            searching -> PhoneSearchRow(YtTab.query, { YtTab.query = it }, "Search YouTube", { YtTab.endSearch() }, onSearch = { YtTab.search() })
            page is YtPage.Playlist -> Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = phoneEdge, top = 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PhoneBack { if (YtTab.stack.size > 1) YtTab.stack.removeAt(YtTab.stack.lastIndex) else YtTab.section("Home") }
                Text(page.item.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                YtTab.feeds[page]?.items?.firstOrNull { it.isVideo }?.let { first ->
                    PillButton("Play all", androidx.compose.material.icons.Icons.Filled.PlayArrow, compact = true) { Nav.open(Screen.YtWatch(first.copy(playlistId = page.item.playlistId ?: first.playlistId))) }
                }
            }
            else -> {
                PhoneTitle("YouTube") {
                    HeadButton(PhoneIcons.Search, "Search YouTube") { YtTab.searching = true }
                    Box {
                        HeadButton(PhoneIcons.More, "More") { more = true }
                        DropdownMenu(more, { more = false }) {
                            if (Yt.signedIn) Yt.accountName?.let { Text(it, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) }
                            DropdownMenuItem(text = { Text("Refresh") }, onClick = { more = false; YtTab.refresh() })
                            DropdownMenuItem(text = { Text("YouTube settings") }, onClick = { more = false; ProfileUi.guarded { Nav.open(Screen.SettingsPage(Section.YOUTUBE.name)) } })
                            if (Yt.signedIn) DropdownMenuItem(text = { Text("Sign out") }, onClick = { more = false; signOut() })
                            else DropdownMenuItem(text = { Text("Sign in") }, onClick = { more = false; onSignIn() })
                        }
                    }
                }
                val names = YtTab.sections.map { it.first }
                Segments(YtTab.sections.map { it.second }, names.indexOf((page as? YtPage.Section)?.name)) { YtTab.section(names[it]) }
                if (onHome) PhoneChips(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
                    Chip("All", YtTab.homeChip == null, compact = true) { YtTab.homeChip = null }
                    YtTab.homeChips.forEach { (label, p) -> Chip(label, YtTab.homeChip == p, compact = true) { YtTab.homeChip = p } }
                }
            }
        }
    }) {
        Box(Modifier.fillMaxSize().padding(horizontal = phoneEdge)) {
            when {
                searching && page !is YtPage.Search -> Text("Type a name and press Search.", style = MaterialTheme.typography.bodyLarge, color = Palette.muted, modifier = Modifier.padding(top = 12.dp))
                YtTab.needsSignIn(page) -> SignInFirst(page, onSignIn)
                else -> Feed(feed, scope, wide = false)
            }
        }
    }
}

private fun signOut() { App.scope.launch(Dispatchers.Main) { Yt.signOut(); YtTab.reloadAll(); YtTab.section("Home") } }

/** TVs, tablets and sideways phones: search, For you · Following · History · Playlists, your channels and topics, Refresh and the account. */
@Composable
private fun WideTop(page: YtPage, onSignIn: () -> Unit) {
    val onHome = page == YtPage.Section("Home")
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Too narrow for both beside each other (a phone on its side): the sections scroll along with the chips.
        val roomy = maxWidth >= 880.dp
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (roomy) Sections(page)
            LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!roomy) item(key = "sections") { Sections(page) }
                if (onHome) {
                    item(key = "all") { PillTab("All", YtTab.homeChip == null, filled = true) { YtTab.homeChip = null } }
                    YtTab.homeChips.forEachIndexed { i, (label, p) -> item(key = "$i|$label") { PillTab(label, YtTab.homeChip == p, filled = true) { YtTab.homeChip = p } } }
                }
            }
            // The video that's playing.
            YtTopPill(Modifier.weight(0.6f, fill = false))
            // The page showing (Home: new recommendations) loads again. Choosing the section you're on does it too.
            RoundButton(Icons.Filled.Refresh, "Refresh", size = 46.dp) { YtTab.refresh() }
            Account(onSignIn)
        }
    }
}

/** One pill: the search button and the tab's four sections. */
@Composable
private fun Sections(page: YtPage) {
    Row(Modifier.height(50.dp).barGlass(RoundedCornerShape(50)).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).card(CircleShape, focusScale = 1.08f) { YtTab.searching = true }, contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Search, "Search YouTube", tint = Palette.text, modifier = Modifier.size(21.dp))
        }
        YtTab.sections.forEach { (name, label) -> PillTab(label, (page as? YtPage.Section)?.name == name) { YtTab.section(name) } }
    }
}

/** Your account: its playlists, YouTube's settings, signing in and out. */
@Composable
private fun Account(onSignIn: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Chip(if (Yt.signedIn) Yt.accountName ?: "You" else "Sign in", false, Modifier.widthIn(max = 190.dp), icon = Icons.Filled.AccountCircle) { menu = true }
        DropdownMenu(menu, { menu = false }, Modifier.freshOkOnly()) {
            if (Yt.signedIn) DropdownMenuItem(text = { Text("Your playlists (Watch later, Liked videos)") }, onClick = { menu = false; YtTab.section("Playlists") })
            else DropdownMenuItem(text = { Text("Sign in to YouTube") }, onClick = { menu = false; onSignIn() })
            DropdownMenuItem(text = { Text("YouTube settings") }, onClick = { menu = false; ProfileUi.guarded { Nav.open(Screen.SettingsPage(Section.YOUTUBE.name)) } })
            if (Yt.signedIn) DropdownMenuItem(text = { Text("Sign out") }, onClick = { menu = false; signOut() })
        }
    }
}

/** The search box across the whole page; the cross (or Back) closes it. */
@Composable
private fun SearchBar() {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    val fm = androidx.compose.ui.platform.LocalFocusManager.current
    val drawn = androidx.compose.ui.platform.LocalInspectionMode.current
    val fresh = YtTab.query.isEmpty()
    LaunchedEffect(Unit) { if (fresh && !drawn) { androidx.compose.runtime.withFrameNanos { }; runCatching { focus.requestFocus() } } }
    Row(Modifier.fillMaxWidth().height(56.dp).barGlass(RoundedCornerShape(50)).padding(start = 6.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(YtTab.query, { YtTab.query = it }, singleLine = true, placeholder = { Text("Search YouTube", maxLines = 1) },
            leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(50),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { YtTab.search() }),
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Color.Transparent, focusedContainerColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent, focusedBorderColor = if (isTv) Palette.accent.copy(alpha = 0.7f) else Color.Transparent),
            // With nothing typed there's no text for the caret to go through: ▶ goes to the cross.
            modifier = Modifier.onPreviewKeyEvent { e -> YtTab.query.isEmpty() && e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight && fm.moveFocus(androidx.compose.ui.focus.FocusDirection.Right) }
                .tvKeyboard().weight(1f).focusRequester(focus).dpadLeaves())
        Box(Modifier.size(44.dp).card(CircleShape) { YtTab.endSearch() }, contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Close, "Close the search", tint = Palette.text, modifier = Modifier.size(20.dp))
        }
    }
}

/** A section, channel or topic: a white pill when chosen; [filled] ones have a pill of their own otherwise too. */
@Composable
private fun PillTab(label: String, on: Boolean, filled: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
        color = if (on) Palette.onChosen else Palette.text, maxLines = 1,
        modifier = Modifier.card(shape, focusScale = 1.04f, onClick = onClick)
            .background(if (on) Palette.chosen else if (filled) Palette.surfaceHigh else Color.Transparent, shape)
            .padding(horizontal = 16.dp, vertical = 11.dp))
}

/** A channel: its picture, name and how many follow it, in a pill. */
@Composable
private fun ChannelPill(item: Yt.Item, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val head = item.channelId?.let { YtTab.heads[it] }
    val photo = head?.photo ?: item.thumbnail?.takeIf { item.raw.videoId == null }?.let { if (it.startsWith("//")) "https:$it" else it }
    Row(modifier.card(shape, focusScale = 1.04f, onClick = onClick).background(Palette.surface, shape).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
            Text(item.title.trim().take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = Palette.text)
            if (photo != null) NetImage(photo, Modifier.fillMaxSize())
        }
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            (head?.numbers?.firstOrNull() ?: item.subtitle.takeIf { item.raw.videoId == null })?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A search's result: the picture beside the title, so more of them fit. */
@Composable
private fun ResultCard(item: Yt.Item, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth().card(shape, focusScale = 1.03f, onClick = onClick).background(Palette.surface, shape).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Picture(item, false, RoundedCornerShape(12.dp), Modifier.width(150.dp))
        Column(Modifier.weight(1f).padding(end = 6.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.subtitle.isNotBlank()) Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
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
    val results = wide && page is YtPage.Search
    val cells = when {
        shorts -> GridCells.Adaptive(if (wide) 180.dp else 150.dp)
        !wide -> if (Palette.phone) GridCells.Fixed(1) else GridCells.Adaptive(280.dp)
        results -> GridCells.Adaptive(if (isTv) 290.dp else 340.dp)
        else -> WideColumns
    }
    // TVs and tablets: YouTube's shelves (Live now, Top music videos…) as rows, the rest of the videos under them.
    if (wide && !shorts && !results && feed.shelves.size >= 2) { Shelves(page, feed); return }
    when {
        feed.items.isEmpty() && feed.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
        feed.items.isEmpty() && feed.error != null -> EmptyState("Couldn't load YouTube", feed.error!!, button = "Try again") { YtTab.load(App.scope, page, feed) }
        feed.items.isEmpty() && feed.done -> EmptyState("Nothing here", "YouTube sent nothing for this page.")
        else -> LazyVerticalGrid(cells, state = state, contentPadding = PaddingValues(bottom = 24.dp + LocalBottomInset.current, top = if (wide) 4.dp else 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(if (wide) 14.dp else 20.dp)) {
            if (results) item(span = { GridItemSpan(maxLineSpan) }, key = "results") { Text("Results in YouTube", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
            itemsIndexed(feed.items, key = { i, it -> (it.videoId ?: it.playlistId ?: it.channelId ?: "") + i }) { _, item ->
                when {
                    wide && item.isChannel -> ChannelPill(item, Modifier.fillMaxWidth()) { open(scope, item) }
                    results -> ResultCard(item) { open(scope, item) }
                    else -> VideoCard(item, shorts) { open(scope, item) }
                }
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

/** How many videos fit across a page [width] wide: four on a TV and on most tablets. */
private fun ytColumns(width: androidx.compose.ui.unit.Dp): Int = if (isTv) 4 else (width / 270.dp).toInt().coerceIn(3, 6)
private object WideColumns : GridCells {
    override fun androidx.compose.ui.unit.Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val n = ytColumns(availableSize.toDp()); val room = availableSize - spacing * (n - 1)
        return List(n) { room / n + if (it < room % n) 1 else 0 }
    }
}

/** A heading and its cards, side by side. */
@Composable
private fun ShelfRow(title: String, items: List<Yt.Item>, first: Boolean, card: @Composable (Yt.Item) -> Unit) = Column {
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1,
        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (first) 2.dp else 20.dp, bottom = 12.dp))
    TvRowScroll { rowState ->
        LazyRow(state = rowState, horizontalArrangement = Arrangement.spacedBy(16.dp)) { itemsIndexed2(items) { card(it) } }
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
    // Home: the channels you watch most, in a row of their own under the first one.
    val watched = if (page == YtPage.Section("Home")) YtTab.watched else emptyList()
    LaunchedEffect(watched) { if (!ytOfflineForTests) YtTab.loadHeads(watched) }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = ytColumns(maxWidth)
        val cardWidth = (maxWidth - 16.dp * (cols - 1)) / cols
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 24.dp + LocalBottomInset.current)) {
            shelves.forEachIndexed { i, shelf ->
                item(key = "shelf$i|${shelf.title}") {
                    ShelfRow(shelf.title, shelf.items, i == 0) { item ->
                        if (item.isChannel) ChannelPill(item, Modifier.width(cardWidth)) { open(scope, item) } else VideoCard(item, false, Modifier.width(cardWidth)) { open(scope, item) }
                    }
                }
                if (i == 0 && watched.isNotEmpty()) item(key = "channels") {
                    ShelfRow("Channels you watch", watched, false) { c -> ChannelPill(c, Modifier.width(cardWidth)) { open(scope, c) } }
                }
            }
            if (rest.isNotEmpty()) item(key = "more") {
                Text("More for you", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 24.dp, bottom = 12.dp))
            }
            rest.chunked(cols).forEachIndexed { r, line ->
                item(key = "r$r|" + (line.first().videoId ?: line.first().playlistId ?: line.first().channelId)) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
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

/** A video's picture: its length or LIVE on it, how far you watched along its foot. */
@Composable
private fun Picture(item: Yt.Item, tall: Boolean, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier) {
    Box(modifier.aspectRatio(if (tall) 9f / 16f else 16f / 9f).clip(shape).background(Palette.pane(0.6f))) {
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
}

/**
 * A video as on YouTube's TV app: the picture with rounded corners (its length or LIVE on it), then the title and the
 * channel under it (on phones the channel's initial beside them); no box around it, the remote's ring shows the selection.
 */
@Composable
internal fun VideoCard(item: Yt.Item, tall: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), /** On the channel's own page: its name isn't repeated. */ ofChannel: String? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val toChannel: (() -> Unit)? = item.channelId?.takeIf { ofChannel == null && !item.isChannel }?.let { id ->
        { YtTab.go(YtPage.Channel(item.copy(videoId = null, playlistId = null, type = com.liskovsoft.mediaserviceinterfaces.data.MediaItem.TYPE_CHANNEL, channelId = id, title = item.subtitle.substringBefore('•').trim()))) }
    }
    Column(modifier.card(shape, focusScale = if (Palette.phone) 1f else 1.04f, onLongClick = toChannel, onClick = onClick)) {
        Picture(item, tall, shape, Modifier.fillMaxWidth())
        Row(Modifier.padding(top = 10.dp, start = 2.dp, end = 2.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!tall && ofChannel == null && !isWide) {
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
            if (!isWide && !tall && (toChannel != null || item.videoId != null)) VideoMenu(item, toChannel)
        }
    }
}

/** ⋮ on a phone's video: its channel, and sending the link to someone. */
@Composable
private fun VideoMenu(item: Yt.Item, toChannel: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    Box {
        Icon(PhoneIcons.More, "More", tint = Palette.muted, modifier = Modifier.size(36.dp).card(CircleShape) { open = true }.padding(8.dp))
        DropdownMenu(open, { open = false }) {
            toChannel?.let { DropdownMenuItem(text = { Text("Go to channel") }, onClick = { open = false; it() }) }
            item.videoId?.let { id -> DropdownMenuItem(text = { Text("Share") }, onClick = {
                open = false
                runCatching { context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_TEXT, "https://youtu.be/$id"), null)) }
            }) }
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
    YtTab.stack.clear(); YtTab.stack += YtPage.Section("Home"); YtTab.searching = false; YtTab.query = ""
    YtTab.feeds.clear(); YtTab.feeds[YtPage.Section("Home")] = f
    YtTab.homeChips.clear(); YtTab.homeChips += listOf("Majid Goraya", "PakWheels.com").map { it to YtPage.Channel(rows.first().items.first().copy(title = it)) } + YtTab.topics.map { it to YtPage.Topic(it) }
    YtTab.homeChip = null
    YtTab.loadedFor = Yt.accountVersion
}

/** Screenshot tests: the YouTube tab draws without starting YouTube's engine. */
internal var ytOfflineForTests = false

/** Pictures and tests: a search for [query] that found [items]. */
internal fun ytResultsForTests(query: String, items: List<Yt.Item>) {
    val p = YtPage.Search(query)
    YtTab.query = query; YtTab.searching = true
    YtTab.feeds[p] = YtFeed().apply { this.items += items; done = true }
    YtTab.stack += p
}
