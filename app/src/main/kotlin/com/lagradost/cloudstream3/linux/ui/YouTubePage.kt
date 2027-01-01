// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Os
import com.lagradost.cloudstream3.linux.yt.Yt
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.ProgressIndicator
import javafx.scene.control.ScrollPane
import javafx.scene.control.TextField
import javafx.scene.input.Clipboard
import javafx.scene.input.ClipboardContent
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the YouTube tab shows: one of its sections, one of Home's topics, a search, a channel or a playlist. */
sealed interface YtPlace {
    data class Section(val name: String) : YtPlace
    data class Topic(val name: String) : YtPlace
    data class Search(val query: String) : YtPlace
    data class Channel(val item: Yt.Item) : YtPlace
    data class Playlist(val item: Yt.Item) : YtPlace

    val title: String get() = when (this) {
        is Section -> name; is Topic -> name; is Search -> "Results for “$query”"; is Channel -> item.title; is Playlist -> item.title
    }
    val needsSignIn: Boolean get() = this is Section && name != "Home" && !Yt.signedIn
}

/** A page's videos: loaded bit by bit, YouTube's own shelves and everything else, more near the end. Runs on the UI thread. */
internal class YtFeed(val place: YtPlace, private val changed: () -> Unit) {
    val items = ArrayList<Yt.Item>()
    /** YouTube's shelves with a title (Live now, Top music videos…). */
    var shelves: List<Yt.Row> = emptyList()
        private set
    var loading = false
        private set
    var done = false
        private set
    var error: String? = null
        private set
    /** Shelves with more pages, continued in turn. */
    private val pending = ArrayDeque<Yt.Row>()
    private val have = HashSet<String>()
    private var job: Job? = null

    fun stop() { job?.cancel(); loading = false }

    fun load() {
        if (loading || done || place.needsSignIn || offlineForTests) return
        loading = true; error = null
        changed()
        job = ui.launch {
            runCatching { if (items.isEmpty() && pending.isEmpty()) first() else more() }
                .onFailure { if (it is CancellationException) throw it; error = it.message ?: it.toString() }
            if (items.isEmpty() && error == null) done = true
            loading = false
            changed()
        }
    }

    private suspend fun first() {
        Yt.init()
        when (val p = place) {
            is YtPlace.Section -> when (p.name) {
                "Home" -> rows(Yt.home())
                "Subscriptions" -> one(Yt.subscriptions())
                "History" -> one(Yt.history())
                else -> one(Yt.playlists())
            }
            is YtPlace.Search -> rows(Yt.search(p.query))
            is YtPlace.Channel -> rows(Yt.channel(p.item))
            is YtPlace.Playlist -> one(Yt.open(p.item))
            // Live, News, Gaming and Sports are YouTube's own feeds; the others are searches (YouTube's Music and
            // Trending feeds came back empty).
            is YtPlace.Topic -> rows(when (p.name) {
                "Live" -> Yt.live(); "News" -> Yt.news(); "Gaming" -> Yt.gaming(); "Sports" -> Yt.sports()
                "Music" -> Yt.search("new music videos"); "Bollywood" -> Yt.search("bollywood songs")
                else -> Yt.search(p.name.lowercase())
            })
        }
    }

    /** Every shelf with more pages continues in turn; a page that adds nothing new (all Shorts) asks the next one. */
    private suspend fun more() {
        repeat(4) {
            val row = pending.removeFirstOrNull() ?: run { done = true; return }
            // A page that fails stays, to be asked again.
            val next = try { Yt.more(row) } catch (e: Exception) { pending.addFirst(row); throw e }
            if (next != null) { pending.addLast(next); if (add(next.items) > 0) return }
        }
    }

    // No Shorts anywhere in the app.
    private fun add(list: List<Yt.Item>): Int {
        val fresh = list.filter { !it.shorts && it.key?.let(have::add) == true }
        items += fresh
        return fresh.size
    }

    private fun one(r: Yt.Row) { add(r.items); if (r.items.isEmpty()) done = true else if (r.raw?.nextPageKey != null) pending.addLast(r) }

    private suspend fun rows(flow: kotlinx.coroutines.flow.Flow<List<Yt.Row>>) = flow.collect { use(it) }

    /** The page as sent so far (rows arrive in turn: each time, all of them). */
    internal fun use(rows: List<Yt.Row>) {
        // "Can't find anything to watch?" and other rows that aren't videos are left out.
        val kept = rows.filter { r -> r.items.any { it.isVideo || it.isChannel || it.isPlaylist } && !r.title.startsWith("Can't find") }
        kept.forEach { add(it.items) }
        shelves = kept.filter { r -> r.title.isNotBlank() && r.items.count { !it.shorts } >= 3 }.map { r -> r.copy(items = r.items.filter { !it.shorts }) }
        pending.clear(); pending.addAll(kept.filter { it.raw?.nextPageKey != null })
        changed()
    }

    /** Tests: everything there is. */
    internal fun finish() { done = true; changed() }
    companion object { internal var offlineForTests = false }
}

/** A feed on screen: YouTube's shelves as rows, every other video in a grid under them, more loading near the end. */
internal class YtFeedView(place: YtPlace) : StackPane() {
    val feed = YtFeed(place) { draw() }
    private val shelfBox = VBox(26.0)
    private val moreTitle = label("More for you", "yt-shelf-title")
    private val results = place is YtPlace.Search
    private val grid = if (results) CardGrid(340.0, 14.0, 12.0) else CardGrid()
    private val footer = hbox(12.0).apply { alignment = Pos.CENTER; minHeight = 40.0 }
    private val scroll: ScrollPane = pageScroll(VBox(18.0, shelfBox, moreTitle, grid, footer).pad(4.0, 24.0, 28.0, 0.0))
    private val cards = HashMap<String, Node>()
    private val rows = ArrayList<Shelf>()
    private var channelRow: Shelf? = null
    /** Home: the channels you watch most, a row of their own under the first one. */
    var channels: List<Yt.Item> = emptyList()
        set(list) { if (field == list) return; field = list; channelRow = null; draw() }
    private var filling: Job? = null
    private var wanted: List<Yt.Item> = emptyList()

    init {
        children += scroll
        scroll.vvalueProperty().addListener { _, _, _ -> nearEnd() }
        scroll.viewportBoundsProperty().addListener { _, _, _ -> nearEnd() }
        grid.heightProperty().addListener { _, _, _ -> nearEnd() }
        // The rows' cards are as wide as the grid's, whatever the window's width (after the layout, not inside it).
        shelfBox.widthProperty().addListener { _, _, _ -> javafx.application.Platform.runLater(::fitRows) }
        draw()
    }

    fun shown() { if (feed.items.isEmpty() && !feed.done) feed.load() }
    fun toTop() { scroll.vvalue = 0.0 }

    private fun nearEnd() {
        if (feed.items.isEmpty() || feed.loading || feed.done || feed.error != null || scene == null || filling?.isActive == true) return
        val below = ((scroll.content as Region).height - scroll.viewportBounds.height) * (1 - scroll.vvalue)
        if (below < scroll.viewportBounds.height * 1.2) feed.load()
    }

    private fun draw() {
        if (feed.items.isEmpty()) {
            val f = feed
            children.setAll(when {
                f.error != null -> emptyState(Icons.YOUTUBE, "Couldn't load YouTube", f.error!!, button("Try again", Icons.REFRESH, "btn-accent") { f.load() })
                f.done -> emptyState(Icons.YOUTUBE, "Nothing here", "YouTube sent nothing for this page.")
                else -> ProgressIndicator().apply { setMaxSize(42.0, 42.0) }
            })
            return
        }
        if (children.singleOrNull() !== scroll) children.setAll(scroll)
        val asRows = !results && feed.shelves.size >= 2
        val shelves = if (asRows) feed.shelves else emptyList()
        if (rows.size > shelves.size) rows.clear()
        for (i in rows.size until shelves.size) rows += shelf(shelves[i].title, shelves[i].items)
        if (asRows && channels.isNotEmpty() && channelRow == null) channelRow = shelf("Channels you watch", channels, ofChannels = true)
        val all = rows.take(1) + listOfNotNull(channelRow.takeIf { asRows }) + rows.drop(1)
        if (shelfBox.children != all) { shelfBox.children.setAll(all); fitRows() }
        shelfBox.isManaged = shelves.isNotEmpty()
        val inRows = shelves.flatMapTo(HashSet()) { r -> r.items.mapNotNull { it.key } }
        val rest = if (inRows.isEmpty()) feed.items.toList() else feed.items.filter { it.key !in inRows }
        if (results) moreTitle.text = "Results in YouTube"
        moreTitle.isVisible = (asRows || results) && rest.isNotEmpty(); moreTitle.isManaged = moreTitle.isVisible
        fill(rest)
        footer.children.setAll(when {
            feed.loading -> listOf(ProgressIndicator().apply { setMaxSize(26.0, 26.0); setPrefSize(26.0, 26.0) })
            // The next page couldn't load: said so (the list just stopped there otherwise).
            feed.error != null -> listOf(label("Couldn't load more: ${feed.error}", "muted"), button("Try again", Icons.REFRESH, "btn-ghost", "btn-small") { feed.load() })
            else -> emptyList()
        })
    }

    private fun shelf(title: String, items: List<Yt.Item>, ofChannels: Boolean = false) = Shelf(title).apply {
        styleClass += "yt-shelf"
        items.forEach { add(if (ofChannels || it.isChannel) YtChannelCard(it) else VideoCard(it, cardWidth, action = ::openYt)) }
    }

    private var cardWidth = 290.0
    private fun fitRows() {
        if (shelfBox.width <= 0) return
        cardWidth = grid.cardWidth(shelfBox.width)
        shelfBox.children.forEach { s -> (s as? Shelf)?.row?.children?.forEach { (it as? Region)?.apply { if (prefWidth != cardWidth) { minWidth = cardWidth; prefWidth = cardWidth; maxWidth = cardWidth } } } }
    }

    private fun card(v: Yt.Item): Node = (when { v.isChannel -> YtChannelCard(v); results -> YtResultCard(v); else -> VideoCard(v, action = ::openYt) }).apply { properties[KEY] = v.key }

    /** The grid's cards, a few at a time (forty at once held the window up for a moment); ones already there stay. */
    private fun fill(list: List<Yt.Item>) {
        if (list == wanted) return
        wanted = list
        filling?.cancel()
        // One that moved into a shelf is gone from here.
        val keys = list.mapTo(HashSet()) { it.key }
        grid.children.removeIf { it.properties[KEY] !in keys }
        cards.keys.retainAll(keys.filterNotNull().toSet())
        filling = ui.launch {
            list.filter { it.key !in cards }.chunked(8).forEach { some ->
                grid.children += some.map { v -> card(v).also { c -> v.key?.let { cards[it] = c } } }
                delay(16)
            }
            filling = null
            nearEnd()
        }
    }

    fun dispose() { feed.stop(); filling?.cancel() }

    private companion object { const val KEY = "yt.key" }
}

/** Your channels' pictures and followers, asked once each, one after another. Runs on the UI thread. */
internal object YtHeads {
    private val found = HashMap<String, com.lagradost.cloudstream3.linux.yt.YtChannel.Head>()
    private val asked = HashSet<String>()
    private val waiting = ArrayDeque<Pair<String, (com.lagradost.cloudstream3.linux.yt.YtChannel.Head) -> Unit>>()
    private var job: Job? = null

    fun of(id: String, then: (com.lagradost.cloudstream3.linux.yt.YtChannel.Head) -> Unit) {
        found[id]?.let { then(it); return }
        if (YtFeed.offlineForTests) return
        waiting += id to then
        if (job?.isActive == true) return
        job = ui.launch {
            while (true) {
                val (next, tell) = waiting.removeFirstOrNull() ?: break
                if (next !in found && asked.add(next)) runCatching { com.lagradost.cloudstream3.linux.yt.YtChannel.head(next) }.getOrNull()?.let { found[next] = it } ?: asked.remove(next)
                found[next]?.let(tell)
            }
        }
    }
}

/** A channel: its picture, name and how many follow it, in a pill. */
private class YtChannelCard(item: Yt.Item) : HBox(14.0) {
    init {
        styleClass += "yt-channel-card"
        alignment = Pos.CENTER_LEFT
        val own = item.takeIf { it.videoId == null && it.raw.videoId == null }
        val numbers = label(own?.subtitle.orEmpty(), "muted", "small")
        val picture = StackPane(ytAvatar(item.title, own?.thumbnail?.let(::webAddress), 56.0)).apply { minWidth = Region.USE_PREF_SIZE }
        val words = javafx.scene.layout.VBox(2.0, label(item.title, "yt-card-title"), numbers).apply { alignment = Pos.CENTER_LEFT; minWidth = 0.0; setHgrow(this, Priority.ALWAYS) }
        fun fit() { numbers.isVisible = numbers.text.isNotBlank(); numbers.isManaged = numbers.isVisible }
        fit()
        children.addAll(picture, words)
        onClick { openYt(item) }
        item.channelId?.takeIf { it.startsWith("UC") && own == null }?.let { id -> YtHeads.of(id) { h ->
            h.numbers.firstOrNull()?.let { numbers.text = it; fit() }
            h.photo?.let { picture.children.setAll(ytAvatar(item.title, it, 56.0)) }
        } }
    }
}

/** A search's result: the picture beside the title, so more of them fit. */
private class YtResultCard(item: Yt.Item) : HBox(12.0) {
    init {
        styleClass += "yt-result"
        alignment = Pos.CENTER_LEFT
        val picture = VideoCard(item, 150.0, pictureOnly = true, action = ::openYt).apply { isMouseTransparent = true; isFocusTraversable = false }
        val words = javafx.scene.layout.VBox(3.0, label(item.title, "yt-card-title").apply { isWrapText = true; maxHeight = 40.0 }).apply { alignment = Pos.CENTER_LEFT; minWidth = 0.0; setHgrow(this, Priority.ALWAYS) }
        if (item.subtitle.isNotBlank()) words.children += label(item.subtitle, "muted", "small").apply { isWrapText = true; maxHeight = 34.0 }
        children.addAll(picture, words)
        onClick { openYt(item) }
    }
}

/** The search box across the whole page; its cross closes it. */
private class YtSearchBar(text: String, private val onSearch: (String) -> Unit, onClose: () -> Unit) : HBox(6.0) {
    val field = TextField(text).apply {
        styleClass.setAll("text-field", "yt-search")
        promptText = "Search YouTube"
        setOnAction { this.text.trim().takeIf { it.isNotEmpty() }?.let(onSearch) }
    }
    init {
        styleClass.addAll("nav-pill", "yt-top")
        alignment = Pos.CENTER_LEFT
        val magnifier = icon(Icons.SEARCH, 20.0)
        val box = StackPane(field, magnifier).apply { StackPane.setAlignment(magnifier, Pos.CENTER_LEFT); StackPane.setMargin(magnifier, javafx.geometry.Insets(0.0, 0.0, 0.0, 16.0)) }
        setHgrow(box, Priority.ALWAYS)
        children.addAll(box, StackPane(icon(Icons.CLOSE, 18.0)).apply { styleClass += "yt-round"; onClick { onClose() }; tooltip("Close the search (Esc)") })
    }
}

/** The top of a YouTube page: search and the sections in one pill, Home's chips, Refresh and the account. */
private class YtTop(chips: Node?, private val current: () -> String?, private val onSearch: () -> Unit, private val onRefresh: () -> Unit) : HBox(10.0) {
    private val account = StackPane()
    private val sections = HBox(2.0).apply { styleClass.addAll("nav-pill", "yt-top"); alignment = Pos.CENTER_LEFT; minWidth = Region.USE_PREF_SIZE }

    init {
        alignment = Pos.CENTER_LEFT
        val middle = chips ?: spacer()
        setHgrow(middle, Priority.ALWAYS)
        account.minWidth = Region.USE_PREF_SIZE
        children.addAll(sections, middle, StackPane(icon(Icons.REFRESH, 20.0)).apply { styleClass += "nav-round"; onClick { onRefresh() }; tooltip("Refresh") }, account)
        drawSections(); drawAccount()
    }

    fun drawSections() {
        sections.children.setAll(StackPane(icon(Icons.SEARCH, 20.0)).apply { styleClass.addAll("yt-round", "yt-find"); onClick { onSearch() }; tooltip("Search YouTube") })
        SECTIONS.forEach { (name, shown) -> sections.children += label(shown, "nav-tab").apply {
            minWidth = Region.USE_PREF_SIZE
            if (current() == name) styleClass += "active"
            onClick { Nav.window.youTubeSection(name) }
        } }
    }

    fun drawAccount() {
        val chip = label(if (Yt.signedIn) Yt.accountName ?: "You" else "Sign in", "yt-account").apply {
            graphic = if (Yt.signedIn && Yt.accountAvatar != null) ytAvatar(Yt.accountName, Yt.accountAvatar, 28.0) else icon(Icons.ACCOUNT, 22.0)
            graphicTextGap = 8.0; maxWidth = 190.0
        }
        chip.onClick {
            val settings = Popover.row(icon(Icons.SETTINGS, 18.0), "YouTube settings") { Nav.window.openSettings("youtube") }
            Popover.show(chip, if (!Yt.signedIn) Popover.panel(Popover.row(icon(Icons.ACCOUNT, 18.0), "Sign in to YouTube") { YtSignInSheet.open() }, settings)
            else Popover.panel(
                Popover.row(icon(Icons.PLAYLIST_PLAY, 18.0), "Your playlists (Watch later, Liked videos)") { Nav.window.youTubeSection("Playlists") },
                settings,
                Popover.row(icon(Icons.ACCOUNT, 18.0), "Sign out") { ui.launch { Yt.signOut(); Nav.window.youTubeSection("Home") } }))
        }
        account.children.setAll(chip)
    }

    companion object {
        /** Each section and its name on screen. */
        val SECTIONS = listOf("Home" to "For you", "Subscriptions" to "Following", "History" to "History", "Playlists" to "Playlists")
    }
}

/** What every page of the YouTube tab has over its videos: search, the sections and the account. */
sealed class YtFrame : javafx.scene.layout.VBox(14.0), Refreshable, Disposable {
    private val top: YtTop by lazy { YtTop(chips(), { section }, ::openSearch, ::refresh) }
    private var bar: YtSearchBar? = null
    protected val column get() = this
    protected val body = StackPane().apply { setVgrow(this, Priority.ALWAYS); minHeight = 0.0 }
    private val account = Yt.watchAccount { top.drawAccount(); accountChanged() }

    /** The section that's marked (null on a search, a channel or a playlist). */
    protected abstract val section: String?
    protected open fun chips(): Node? = null
    protected abstract fun refresh()
    protected abstract fun accountChanged()

    protected fun build() {
        pad(6.0, 24.0, 0.0, 24.0)
        children.setAll(top, body)
    }

    protected fun drawSections() = keepFocus(this) { top.drawSections() }

    /** The search box takes the top row's place. */
    fun openSearch() {
        if (bar == null) showSearch("") { closeSearch() }
        bar?.field?.requestFocus()
    }
    protected fun showSearch(text: String, close: () -> Unit) {
        bar = YtSearchBar(text, { q -> if (this is YouTubePage) closeSearch(); Nav.window.push(YouTubeListPage(YtPlace.Search(q))) }, close)
        children[0] = bar
    }
    protected fun closeSearch(): Boolean { if (bar == null) return false; bar = null; children[0] = top; return true }

    protected fun signInFirst(p: YtPlace) = emptyState(Icons.ACCOUNT, "Sign in to see your ${p.title.lowercase()}",
        "Sign in with your Google account: you get your own Home feed, subscriptions, history and playlists, here and in Music.",
        button("Sign in", Icons.ACCOUNT, "btn-accent") { YtSignInSheet.open() })

    override fun dispose() { account.close() }
}

/**
 * The YouTube tab, as on Android tablets and TVs: search, For you, Following, History and Playlists in one pill, your
 * channels and topics beside it, and YouTube's videos as cards, played in the app's own player.
 */
class YouTubePage : YtFrame(), OwnBack, GlitchNamed {
    override val glitchName get() = "YouTube: ${place.title}"
    private var place: YtPlace = YtPlace.Section("Home")
    /** The channel or topic picked on Home (null: All). */
    private var chip: YtPlace? = null
    private val chipRow by lazy { HBox(8.0).apply { alignment = Pos.CENTER_LEFT } }
    private var channels: List<Pair<String, YtPlace>> = emptyList()
    private var channelsFor = -1
    /** The last few pages, with their videos and where they're scrolled to. */
    private val views = object : LinkedHashMap<YtPlace, YtFeedView>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<YtPlace, YtFeedView>) =
            (size > 5 && eldest.value.scene == null).also { if (it) eldest.value.dispose() }
    }
    init { build(); drawChips() }

    override val section get() = (place as? YtPlace.Section)?.name
    override fun chips(): Node = chipLine(chipRow)
    private val current: YtPlace get() = chip?.takeIf { section == "Home" } ?: place

    override fun onShow() {
        if (!YtFeed.offlineForTests) ui.launch(kotlinx.coroutines.Dispatchers.IO) { Yt.init(); Yt.refreshAccount() }
        show()
    }

    private fun show() {
        val p = current
        val home = section == "Home"
        chipRow.isVisible = home
        if (p.needsSignIn) { body.children.setAll(signInFirst(p)); return }
        val view = views.getOrPut(p) { YtFeedView(p) }
        if (body.children.singleOrNull() !== view) body.children.setAll(view)
        view.shown()
        if (home) { view.channels = if (chip == null) channels.mapNotNull { (it.second as? YtPlace.Channel)?.item } else emptyList(); loadChannels() }
    }

    fun section(name: String) {
        val p = YtPlace.Section(name)
        // The section that's open already: its newest videos.
        if (place == p && chip == null) { refresh(); return }
        place = p; chip = null
        drawSections(); drawChips(); show()
    }

    override fun ownBack(): Boolean {
        if (closeSearch()) return true
        if (section == "Home" && chip == null) return false
        if (section == "Home") { chip = null; drawChips(); show() } else section("Home")
        return true
    }

    override fun refresh() {
        Yt.forgetPages()
        views.values.forEach { it.dispose() }; views.clear()
        channelsFor = -1
        show()
    }

    override fun accountChanged() {
        views.values.forEach { it.dispose() }; views.clear()
        channels = emptyList(); chip = null
        drawChips()
        if (scene != null) show()
    }

    // ---------- Home's chips ----------

    private fun drawChips(): Unit = keepFocus(this) {
        chipRow.children.setAll((listOf<Pair<String, YtPlace?>>("All" to null) + channels + TOPICS.map { it to YtPlace.Topic(it) }).map { (name, p) ->
            label(name, "nav-tab", "yt-topic").apply {
                minWidth = Region.USE_PREF_SIZE
                if (p == chip && section == "Home") styleClass += "active"
                onClick {
                    if (p == chip && section == "Home") { views[current]?.toTop(); return@onClick }
                    chip = p; place = YtPlace.Section("Home"); drawSections(); drawChips(); show()
                }
            }
        })
    }

    /** Your most-watched channels, from your history, in front of the topics. */
    private fun loadChannels() {
        if (!Yt.signedIn || channelsFor == Yt.accountVersion) return
        channelsFor = Yt.accountVersion
        ui.launch {
            val seen = runCatching { Yt.history().items }.getOrDefault(emptyList()).filter { it.channelId != null }
            channels = seen.groupBy { it.channelId }.values.sortedByDescending { it.size }.take(8)
                .mapNotNull { v -> v.first().channel()?.takeIf { it.title.isNotBlank() }?.let { it.title to YtPlace.Channel(it) } }
            if (channels.isNotEmpty()) { drawChips(); views[YtPlace.Section("Home")]?.channels = channels.mapNotNull { (it.second as? YtPlace.Channel)?.item } }
        }
    }

    override fun dispose() { super.dispose(); views.values.forEach { it.dispose() }; views.clear() }

    /** Pictures and tests: Home with these rows, without the internet. */
    internal fun homeForTests(rows: List<Yt.Row>, names: List<String>) {
        val p = YtPlace.Section("Home")
        views[p] = YtFeedView(p).apply { feed.use(rows); feed.finish() }
        channels = names.map { n -> n to YtPlace.Channel(rows.first().items.first().copy(title = n)) }
        channelsFor = Yt.accountVersion
        drawChips(); show()
    }

    private companion object { val TOPICS = listOf("Music", "Bollywood", "Technology", "Live", "News", "Gaming", "Sports") }
}

/** A search, a channel or a playlist, opened on top of the tab. */
class YouTubeListPage(private val place: YtPlace) : YtFrame(), GlitchNamed {
    override val glitchName get() = "YouTube: " + when (place) { is YtPlace.Search -> "search"; is YtPlace.Channel -> "channel"; else -> "playlist" }
    override val section: String? = null
    private var view = YtFeedView(place)
    private val playAll = button("Play all", Icons.PLAY, "btn-accent", "btn-small") {
        // The first video, with the playlist as Up next (autoplay goes through it).
        view.feed.items.firstOrNull { it.isVideo }?.let { Nav.window.watchYt(it.copy(playlistId = (place as? YtPlace.Playlist)?.item?.playlistId ?: it.playlistId)) }
    }

    init {
        build()
        // A search keeps its words in the box, to change them; a playlist says which it is.
        if (place is YtPlace.Search) showSearch(place.query) { Nav.window.back() } else children.add(1, hbox(12.0, label(place.title, "h2"), playAll))
        body.children.setAll(view)
        view.shown()
    }

    override fun onShow() = view.shown()
    internal fun resultsForTests(items: List<Yt.Item>) { view.feed.use(listOf(Yt.Row("", items, null))); view.feed.finish() }
    override fun refresh() { Yt.forgetPages(); view.dispose(); view = YtFeedView(place); body.children.setAll(view); view.shown() }
    override fun accountChanged() { if (scene != null) refresh() }
    override fun dispose() { super.dispose(); view.dispose() }
}

/** Sign in like YouTube's TV app: a code to enter at youtube.com/activate on this computer or a phone. */
class YtSignInSheet : StackPane(), Disposable {
    private val content = VBox(12.0, label("Getting a code from YouTube…", "muted"))
    private var job: Job? = null

    init {
        val scrim = Region().apply { styleClass += "scrim"; onClick(false) { Nav.window.closeOverlay() } }
        val header = hbox(14.0, label("Sign in to YouTube", "h2"), spacer(), button(null, Icons.CLOSE, "btn-ghost") { Nav.window.closeOverlay() }.apply { tooltip("Close") })
        val sheet = VBox(16.0, header, content).apply {
            styleClass += "sheet"; pad(24.0, 26.0); maxWidth = 620.0; maxHeight = Region.USE_PREF_SIZE; setOnMouseClicked { it.consume() }
        }
        children.addAll(scrim, sheet)
        job = ui.launch {
            runCatching {
                Yt.init()
                Yt.signIn().collect { code -> showCode(code) }
            }.onFailure {
                if (it is CancellationException) throw it
                content.children.setAll(label("Couldn't start sign-in: ${it.message ?: it}", "error-text").apply { isWrapText = true })
                return@launch
            }
            Yt.refreshAccount()
            if (!Yt.signedIn) { content.children.setAll(label("That didn't work. Close this and try again.", "muted")); return@launch }
            Toasts.show("Signed in to YouTube")
            if (Nav.window.isTopOverlay(this@YtSignInSheet)) Nav.window.closeOverlay()
        }
    }

    private fun showCode(code: String) { content.children.setAll(
        label("Open this page on this computer or your phone, and sign in with Google:", "muted"),
        hbox(10.0, label("youtube.com/activate", "h3"), button("Open the page", Icons.OPEN, "btn-accent", "btn-small") { Os.open("https://www.youtube.com/activate") }),
        label("and enter this code:", "muted"),
        hbox(10.0, label(code, "h1").apply { style = "-fx-font-family: monospace; -fx-text-fill: -cs-accent-text;" }, button("Copy", Icons.COPY, "btn-ghost", "btn-small") {
            Clipboard.getSystemClipboard().setContent(ClipboardContent().apply { putString(code) }); Toasts.show("Code copied")
        }),
        label("The same account is used in YouTube and Music. This moves on by itself.", "muted").apply { isWrapText = true }) }

    override fun dispose() { job?.cancel() }

    companion object { fun open() { Nav.window.showOverlay(YtSignInSheet()) } }
}
