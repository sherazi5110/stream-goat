// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liskovsoft.mediaserviceinterfaces.data.CommunityPost
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.yt.Yt
import io.github.sherazi5110.cloudstream.yt.YtChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** One of a channel's tabs: its videos, its Shorts, or a playlist by its name; more of them load near the end. */
internal class YtChannelTab(val title: String, first: Yt.Row?) {
    val items = mutableStateListOf<Yt.Item>()
    private var next: Yt.Row? = null
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** Latest, Popular, Oldest in YouTube's words; null: not asked for yet. */
    var orders by mutableStateOf<List<Yt.Row>?>(null)
    var order by mutableStateOf<String?>(null)
        private set
    /** Goes up when the order changes: what was still on its way for the old one is dropped. */
    private var turn = 0
    val shorts get() = items.isNotEmpty() && items.all { it.shorts }

    init { first?.let(::add) }

    private fun add(r: Yt.Row): Int {
        val have = items.mapNotNullTo(HashSet()) { it.key }
        val fresh = r.items.filter { (it.isVideo || it.isChannel || it.isPlaylist) && it.key?.let(have::add) == true }
        items += fresh
        next = r.takeIf { it.raw?.nextPageKey != null }
        return fresh.size
    }

    /** The next page; a page with nothing new asks for the one after it. */
    suspend fun more() {
        if (loading || next == null) return
        val mine = turn
        loading = true; error = null
        try {
            repeat(3) {
                val from = next ?: return
                val page = Yt.more(from)
                if (mine != turn) return
                if (page == null) { next = null; return }
                if (add(page) > 0) return
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { if (mine == turn) error = e.message ?: e.toString() }
        finally { if (mine == turn) loading = false }
    }

    suspend fun sort(by: Yt.Row) {
        if (by.title == order) return
        val mine = ++turn
        loading = true; error = null
        val page = try { Yt.more(by) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        if (mine != turn) return
        loading = false
        // What's there stays when YouTube doesn't answer.
        if (page == null) { App.toast("YouTube didn't send them in that order"); return }
        items.clear(); order = by.title; add(page)
    }

    fun failed(message: String) { error = message }
}

/** A channel's page: kept while you go to a video and come back. Its lists change only on the main thread. */
internal class YtChannelPage(val item: Yt.Item) {
    val id: String? = item.channelId?.takeIf { it.isNotBlank() } ?: item.raw.channelId?.takeIf { it.isNotBlank() }
    var head by mutableStateOf<YtChannel.Head?>(null)
    var known by mutableStateOf<YtChannel.Known?>(null)
    var subscribed by mutableStateOf(false)
    var tabs by mutableStateOf<List<YtChannelTab>>(emptyList())
    /** What's shown under the tabs: one of them, or a search; null with [postsOpen]. */
    var open by mutableStateOf<YtChannelTab?>(null)
    var found by mutableStateOf<YtChannelTab?>(null)
    var postsOpen by mutableStateOf(false)
    val posts = mutableStateListOf<CommunityPost>()
    var postsNext by mutableStateOf<String?>(null)
    var postsLoading by mutableStateOf(false)
    var postsError by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false)
    var done by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    val grid = LazyGridState()

    val name get() = head?.name ?: item.title.ifBlank { "Channel" }
    val photo get() = head?.photo ?: known?.photo ?: item.thumbnail?.takeIf { item.raw.videoId == null }

    fun load(scope: CoroutineScope) {
        if (loading || done) return
        loading = true; error = null
        val top = scope.launch(Dispatchers.Main) { if (head == null) id?.takeIf { it.startsWith("UC") }?.let { head = YtChannel.head(it) } }
        scope.launch(Dispatchers.Main) {
            try { Yt.channel(item).collect(::use) }
            catch (e: CancellationException) { throw e } catch (e: Exception) { if (tabs.isEmpty()) error = e.message ?: e.toString() }
            loading = false
            done = error == null
            top.join()
            // Whether you're subscribed (and, when the page's head didn't come, the photo and how many are).
            val video = tabs.firstNotNullOfOrNull { t -> t.items.firstOrNull { it.isVideo } }?.videoId
            if (id != null && video != null && (Yt.signedIn || head == null)) YtChannel.known(id, video)?.let { known = it; subscribed = it.subscribed }
        }
    }

    /** The page as sent so far: tabs that are there already stay as they are (you may have scrolled or sorted them). */
    fun use(rows: List<Yt.Row>) {
        val kept = rows.filter { r -> r.items.any { it.isVideo || it.isChannel || it.isPlaylist } }
        tabs = kept.mapIndexed { i, r -> tabs.getOrNull(i) ?: YtChannelTab(r.title.ifBlank { if (i == 0) "Videos" else "More" }, r) }
        if (open == null && !postsOpen) open = tabs.firstOrNull()
    }

    fun show(tab: YtChannelTab) { postsOpen = false; open = tab }

    /** The channel's videos are its first tab that isn't Shorts: only those and the Shorts can be sorted. */
    val canSort: Boolean get() = id != null && !postsOpen && open.let { it != null && it !== found && (it.shorts || it === tabs.firstOrNull { t -> !t.shorts && t.items.any { v -> v.isVideo } }) }

    suspend fun orders(tab: YtChannelTab) {
        if (tab.orders != null || id == null) return
        tab.orders = try { YtChannel.orders(id, tab.shorts) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            ?: run { App.toast("YouTube didn't send the orders"); null }
    }

    suspend fun search(words: String) {
        val channel = id ?: return
        val title = "“$words”"
        val wait = YtChannelTab(title, null)
        found = wait; show(wait)
        val row = try { YtChannel.search(channel, words) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        if (found !== wait) return
        val answer = if (row != null && row.items.isNotEmpty()) YtChannelTab(title, row) else YtChannelTab(title, null).apply {
            failed(if (row == null) "YouTube didn't answer." else "No videos of this channel match.") }
        found = answer
        if (open === wait) open = answer
    }

    suspend fun morePosts() {
        val channel = id ?: return
        if (postsLoading || (posts.isNotEmpty() && postsNext == null)) return
        postsLoading = true; postsError = null
        try {
            val page = YtChannel.posts(channel, postsNext)
            val have = posts.mapTo(HashSet()) { it.id }
            val fresh = page?.posts.orEmpty().filter { have.add(it.id) }
            posts += fresh
            postsNext = page?.nextPageToken?.takeIf { it.isNotBlank() && it != postsNext && fresh.isNotEmpty() }
            if (posts.isEmpty()) postsError = "This channel has no posts to show."
        } catch (e: CancellationException) { throw e } catch (e: Exception) { postsError = e.message ?: e.toString() }
        finally { postsLoading = false }
    }
}

internal val Yt.Item.key: String? get() = videoId ?: playlistId ?: channelId

/** The top of a channel's page: back, its name, and search, posts and the order at the end (as in MeeTube). */
@Composable
internal fun YtChannelBar(page: YtChannelPage, wide: Boolean, onBack: () -> Unit) {
    var searching by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // The remote has its own Back.
        if (!isTv) RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", size = 44.dp) { onBack() }
        // A small phone has no room for it beside Search, Posts and Sort; it heads the page right below.
        if (smallPhone && page.canSort) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        else Text(page.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (page.id != null) RoundButton(Icons.Filled.Search, "Search this channel", size = 44.dp) { searching = true }
        if (page.head?.hasPosts == true || page.posts.isNotEmpty()) Chip("Posts", page.postsOpen, compact = !wide) {
            page.postsOpen = !page.postsOpen
            if (!page.postsOpen) page.open = page.open ?: page.tabs.firstOrNull()
            else if (page.posts.isEmpty()) App.scope.launch(Dispatchers.Main) { page.morePosts() }
        }
        if (page.canSort) page.open?.let { tab -> SortChip(page, tab, compact = !wide) }
    }
    // The video that's playing, as on the tab's other pages.
    if (wide) YtBar(Modifier.padding(top = 10.dp))
    if (searching) {
        var words by remember { mutableStateOf("") }
        fun go() { words.trim().takeIf { it.isNotEmpty() }?.let { w -> searching = false; App.scope.launch(Dispatchers.Main) { page.search(w) } } }
        SimpleDialog("Search ${page.name}", { searching = false }, confirm = "Search", onConfirm = ::go) {
            OutlinedTextField(words, { words = it }, singleLine = true, placeholder = { Text("Words in the title") }, modifier = Modifier.tvKeyboard().fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { go() }))
        }
    }
}

@Composable
private fun SortChip(page: YtChannelPage, tab: YtChannelTab, compact: Boolean) {
    var menu by remember(tab) { mutableStateOf(false) }
    Box {
        Chip(tab.order ?: "Sort", tab.order != null, compact = compact) { menu = true; App.scope.launch(Dispatchers.Main) { page.orders(tab); if (tab.orders.isNullOrEmpty()) menu = false } }
        DropdownMenu(menu && tab.orders != null, { menu = false }, Modifier.freshOkOnly()) {
            tab.orders.orEmpty().forEachIndexed { i, order ->
                DropdownMenuItem(text = { Text(order.title) }, onClick = { menu = false; App.scope.launch(Dispatchers.Main) { tab.sort(order) } },
                    trailingIcon = if (tab.order == order.title || (tab.order == null && i == 0)) { { Icon(Icons.Filled.Check, "Chosen") } } else null)
            }
        }
    }
}

/** A channel's page, as in MeeTube: banner, photo, name, subscribers, Subscribe, then its tabs and their videos. */
@Composable
internal fun YtChannelView(page: YtChannelPage, wide: Boolean, onOpen: (Yt.Item) -> Unit, onSignIn: () -> Unit) {
    val tab = page.open
    val state = page.grid
    val nearEnd by remember(state) { derivedStateOf { state.layoutInfo.totalItemsCount.let { n -> n > 0 && (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= n - 6 } } }
    if (page.postsOpen) LaunchedEffect(nearEnd, page.posts.size) { if (nearEnd && page.posts.isNotEmpty() && page.postsError == null) App.scope.launch(Dispatchers.Main) { page.morePosts() } }
    else if (tab != null) LaunchedEffect(tab, nearEnd, tab.items.size) { if (nearEnd && tab.error == null) App.scope.launch(Dispatchers.Main) { tab.more() } }
    val tall = !page.postsOpen && tab?.shorts == true
    LazyVerticalGrid(when {
        tall -> GridCells.Adaptive(if (wide) 180.dp else 150.dp)
        !wide -> GridCells.Fixed(1)
        // Four next to each other on a tablet, three on a TV.
        isTv -> GridCells.Adaptive(230.dp)
        else -> GridCells.Fixed(if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840) 4 else 3)
    }, Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp + LocalBottomInset.current),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        page.head?.banner?.let { b -> wideItem("banner") {
            NetImage(b, Modifier.fillMaxWidth().aspectRatio(6.2f).clip(RoundedCornerShape(if (wide) 20.dp else 14.dp)).background(Palette.pane(0.6f)))
        } }
        wideItem("head") { ChannelHead(page, wide, onSignIn) }
        if (page.tabs.size + (if (page.found != null) 1 else 0) > 1 || page.postsOpen) wideItem("tabs") {
            LazyRow(if (wide) Modifier else Modifier.bleed(12.dp), contentPadding = PaddingValues(horizontal = if (wide) 0.dp else 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                page.found?.let { f -> item(key = "found") { Chip(f.title, tab === f && !page.postsOpen, icon = Icons.Filled.Search, compact = !wide) { page.show(f) } } }
                itemsIndexed(page.tabs, key = { i, _ -> i }) { _, t -> Chip(t.title, tab === t && !page.postsOpen, compact = !wide) { page.show(t) } }
            }
        }
        if (page.postsOpen) {
            itemsIndexed(page.posts, key = { _, p -> "post" + p.id }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { _, p -> PostCard(p, page, onOpen) }
            if (page.postsLoading) busy() else page.postsError?.let { e -> problem(e, page.posts.isNotEmpty() || page.head?.hasPosts == true) { App.scope.launch(Dispatchers.Main) { page.morePosts() } } }
        } else if (tab != null) {
            itemsIndexed(tab.items, key = { i, it -> it.key + "|" + i }) { _, item -> VideoCard(item, tall, ofChannel = page.name) { onOpen(item) } }
            if (tab.loading || (tab === page.found && tab.items.isEmpty() && tab.error == null)) busy()
            else tab.error?.let { e -> problem(e, tab !== page.found) { App.scope.launch(Dispatchers.Main) { tab.more() } } }
        } else when {
            page.loading -> busy()
            page.error != null -> problem("Couldn't load this channel: ${page.error}", true) { page.load(App.scope) }
            page.done -> problem("YouTube sent no videos for this channel.", true) { page.done = false; page.load(App.scope) }
        }
    }
}

private fun LazyGridScope.wideItem(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
private fun LazyGridScope.busy() = wideItem("busy") { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Spinner() } }
private fun LazyGridScope.problem(text: String, retry: Boolean, again: () -> Unit) = wideItem("problem") {
    Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.muted, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(end = 12.dp))
        if (retry) PillButton("Try again", Icons.Filled.Refresh, primary = false, compact = true, onClick = again)
    }
}

@Composable
private fun ChannelHead(page: YtChannelPage, wide: Boolean, onSignIn: () -> Unit) {
    val head = page.head
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (wide) 18.dp else 12.dp)) {
            Box(Modifier.size(if (wide) 88.dp else 64.dp).clip(CircleShape).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
                val photo = page.photo
                if (photo != null) NetImage(photo, Modifier.fillMaxSize())
                else Text(page.name.removePrefix("@").take(1).uppercase(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Palette.text)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(page.name, style = if (wide) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                head?.handle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.text.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                val numbers = head?.numbers?.takeIf { it.isNotEmpty() } ?: listOfNotNull(page.known?.subscribers)
                if (numbers.isNotEmpty()) Text(numbers.joinToString(" • "), style = MaterialTheme.typography.bodyMedium, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        head?.about?.let { about ->
            var whole by remember(about) { mutableStateOf(false) }
            var cut by remember(about) { mutableStateOf(false) }
            // Only one that's cut off opens: the remote doesn't stop on it otherwise.
            Text(about, style = MaterialTheme.typography.bodyMedium, color = Palette.text.copy(alpha = 0.8f), maxLines = if (whole) 24 else 2, overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!whole) cut = it.hasVisualOverflow },
                modifier = if (cut || whole) Modifier.fillMaxWidth().card(RoundedCornerShape(8.dp), focusScale = 1f) { whole = !whole }.padding(2.dp) else Modifier.fillMaxWidth().padding(2.dp))
        }
        if (page.id != null) {
            val on = page.subscribed
            val shape = RoundedCornerShape(50)
            Box(Modifier.fillMaxWidth().card(shape, focusScale = 1f) {
                if (!Yt.signedIn) { App.toast("Sign in to YouTube to subscribe"); onSignIn(); return@card }
                page.subscribed = !on
                App.scope.launch(Dispatchers.Main) {
                    runCatching { YtChannel.subscribe(page.id, !on) }.onFailure { page.subscribed = on; App.toast("YouTube didn't take that; try again") }
                }
            }.background(if (on) Color.White.copy(alpha = 0.14f) else Palette.text, shape).padding(vertical = 11.dp), contentAlignment = Alignment.Center) {
                Text(if (on) "Subscribed" else "Subscribe", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    color = if (on) Palette.text else Palette.background)
            }
        }
    }
}

/** One of the channel's posts: what it says, its picture, video or poll. OK shows all of a long one, or opens its video. */
@Composable
private fun PostCard(p: CommunityPost, page: YtChannelPage, onOpen: (Yt.Item) -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val said = remember(p) { YtChannel.words(p) }
    var whole by remember(p) { mutableStateOf(false) }
    var cut by remember(p) { mutableStateOf(false) }
    Column(Modifier.widthIn(max = 860.dp).fillMaxWidth().card(shape, focusScale = 1f) { if (cut || whole) whole = !whole }
        .background(Palette.pane(0.72f), shape).border(1.dp, Color.White.copy(alpha = 0.1f), shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(Palette.surfaceHigh)) { NetImage(p.avatarUrl ?: page.photo, Modifier.fillMaxSize()) }
            Text(listOfNotNull(p.author ?: page.name, p.timeText).filter { it.isNotBlank() }.joinToString(" • "), style = MaterialTheme.typography.labelLarge, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (said.isNotEmpty()) Text(said, style = MaterialTheme.typography.bodyLarge, maxLines = if (whole) 40 else 6, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!whole) cut = it.hasVisualOverflow })
        if (cut) Text(if (whole) "Show less" else "Read more", style = MaterialTheme.typography.labelMedium, color = Palette.muted, fontWeight = FontWeight.Bold)
        p.attachment?.images.orEmpty().firstOrNull()?.let { i ->
            NetImage(i.url, Modifier.fillMaxWidth().heightIn(max = 340.dp).aspectRatio((if (i.width > 0 && i.height > 0) i.width / i.height.toFloat() else 1f).coerceIn(0.6f, 3f), matchHeightConstraintsFirst = true)
                .clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit)
            if (p.attachment.images.size > 1) Text("1 of ${p.attachment.images.size} pictures", style = MaterialTheme.typography.labelMedium, color = Palette.muted)
        }
        p.attachment?.video?.takeIf { !it.id.isNullOrBlank() }?.let { v ->
            Row(Modifier.fillMaxWidth().card(RoundedCornerShape(12.dp), focusScale = 1f) { onOpen(Yt.videoItem(v.id, v.title.orEmpty(), v.author ?: page.name, v.thumbnailUrl, 0)) }
                .background(Palette.pane(0.6f), RoundedCornerShape(12.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NetImage("https://i.ytimg.com/vi/${v.id}/mqdefault.jpg", Modifier.size(width = 150.dp, height = 84.dp).clip(RoundedCornerShape(10.dp)))
                Text(v.title.orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }
        p.attachment?.poll?.let { poll ->
            poll.choices.orEmpty().forEach { c -> Text(c, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().border(1.dp, Palette.outline.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 8.dp)) }
            poll.totalVotesText?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Palette.muted) }
        }
        p.likeCountText?.takeIf { it.isNotBlank() }?.let { Text("👍 $it", style = MaterialTheme.typography.labelMedium, color = Palette.muted) }
    }
}
