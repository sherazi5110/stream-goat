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
    private val grid = CardGrid()
    private val footer = hbox(12.0).apply { alignment = Pos.CENTER; minHeight = 40.0 }
    private val scroll: ScrollPane = pageScroll(VBox(18.0, shelfBox, moreTitle, grid, footer).pad(4.0, 24.0, 28.0, 0.0))
    private val cards = HashMap<String, VideoCard>()
    private var filling: Job? = null
    private var wanted: List<Yt.Item> = emptyList()

    init {
        children += scroll
        scroll.vvalueProperty().addListener { _, _, _ -> nearEnd() }
        scroll.viewportBoundsProperty().addListener { _, _, _ -> nearEnd() }
        grid.heightProperty().addListener { _, _, _ -> nearEnd() }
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
        val asRows = feed.shelves.size >= 2
        val shelves = if (asRows) feed.shelves else emptyList()
        if (shelfBox.children.size > shelves.size) shelfBox.children.clear()
        for (i in shelfBox.children.size until shelves.size) shelfBox.children += Shelf(shelves[i].title).apply {
            styleClass += "yt-shelf"
            shelves[i].items.forEach { add(VideoCard(it, SHELF_CARD, action = ::openYt)) }
        }
        shelfBox.isManaged = shelves.isNotEmpty()
        val inRows = shelves.flatMapTo(HashSet()) { r -> r.items.mapNotNull { it.key } }
        val rest = if (inRows.isEmpty()) feed.items.toList() else feed.items.filter { it.key !in inRows }
        moreTitle.isVisible = asRows && rest.isNotEmpty(); moreTitle.isManaged = moreTitle.isVisible
        fill(rest)
        footer.children.setAll(when {
            feed.loading -> listOf(ProgressIndicator().apply { setMaxSize(26.0, 26.0); setPrefSize(26.0, 26.0) })
            // The next page couldn't load: said so (the list just stopped there otherwise).
            feed.error != null -> listOf(label("Couldn't load more: ${feed.error}", "muted"), button("Try again", Icons.REFRESH, "btn-ghost", "btn-small") { feed.load() })
            else -> emptyList()
        })
    }

    /** The grid's cards, a few at a time (forty at once held the window up for a moment); ones already there stay. */
    private fun fill(list: List<Yt.Item>) {
        if (list == wanted) return
        wanted = list
        filling?.cancel()
        // One that moved into a shelf is gone from here.
        val keys = list.mapTo(HashSet()) { it.key }
        grid.children.removeIf { (it as VideoCard).item.key !in keys }
        cards.keys.retainAll(keys.filterNotNull().toSet())
        filling = ui.launch {
            list.filter { it.key !in cards }.chunked(8).forEach { some ->
                grid.children += some.map { v -> VideoCard(v, action = ::openYt).also { c -> v.key?.let { cards[it] = c } } }
                delay(16)
            }
            filling = null
            nearEnd()
        }
    }

    fun dispose() { feed.stop(); filling?.cancel() }

    private companion object { const val SHELF_CARD = 290.0 }
}

/** The search box and the top of every YouTube page: search, Home's chips, Refresh and the account. */
private class YtTop(chips: Node?, private val onRefresh: () -> Unit) : HBox(10.0) {
    val field = TextField().apply {
        styleClass.setAll("text-field", "yt-search")
        promptText = "Search YouTube"
        setOnAction { text.trim().takeIf { it.isNotEmpty() }?.let { Nav.window.push(YouTubeListPage(YtPlace.Search(it))) } }
    }
    private val account = StackPane()

    init {
        alignment = Pos.CENTER_LEFT
        val magnifier = icon(Icons.SEARCH, 18.0)
        val search = StackPane(field, magnifier).apply { StackPane.setAlignment(magnifier, Pos.CENTER_LEFT); StackPane.setMargin(magnifier, javafx.geometry.Insets(0.0, 0.0, 0.0, 16.0)) }
        val pill = hbox(8.0, search).apply { styleClass.addAll("nav-pill", "yt-top"); setHgrow(this, Priority.ALWAYS); minWidth = 0.0 }
        if (chips == null) HBox.setHgrow(search, Priority.ALWAYS) else {
            search.minWidth = 230.0; search.prefWidth = 260.0; search.maxWidth = 260.0
            HBox.setHgrow(chips, Priority.ALWAYS)
            pill.children.addAll(Region().apply { styleClass += "yt-divider" }, chips)
        }
        account.minWidth = Region.USE_PREF_SIZE
        children.addAll(pill, StackPane(icon(Icons.REFRESH, 20.0)).apply { styleClass += "nav-round"; onClick { onRefresh() }; tooltip("Refresh") }, account)
        drawAccount()
    }

    fun drawAccount() {
        val chip = label(if (Yt.signedIn) Yt.accountName ?: "You" else "Sign in", "yt-account").apply {
            graphic = if (Yt.signedIn && Yt.accountAvatar != null) ytAvatar(Yt.accountName, Yt.accountAvatar, 28.0) else icon(Icons.ACCOUNT, 22.0)
            graphicTextGap = 8.0; maxWidth = 190.0
        }
        chip.onClick {
            if (!Yt.signedIn) { YtSignInSheet.open(); return@onClick }
            Popover.show(chip, Popover.panel(
                Popover.row(icon(Icons.PLAYLIST_PLAY, 18.0), "Your playlists (Watch later, Liked videos)") { Nav.window.youTubeSection("Playlists") },
                Popover.row(icon(Icons.ACCOUNT, 18.0), "Sign out") { ui.launch { Yt.signOut(); Nav.window.youTubeSection("Home") } }))
        }
        account.children.setAll(chip)
    }
}

/** The side bar: a tall glass pill of round icons, like YouTube's TV app; Settings at its foot. */
private class YtRail(private val current: () -> String?) : VBox(10.0) {
    init { styleClass.addAll("nav-pill", "yt-rail"); alignment = Pos.TOP_CENTER; draw() }

    fun draw() {
        fun item(path: String, name: String, on: Boolean, action: () -> Unit) = StackPane(icon(path, 23.0)).apply {
            styleClass += "yt-rail-item"; if (on) styleClass += "active"; tooltip(name); onClick { action() }
        }
        children.setAll(SECTIONS.map { (name, path) -> item(path, name, current() == name) { Nav.window.youTubeSection(name) } })
        children += listOf(spacer(), item(Icons.SETTINGS, "YouTube settings", false) { Nav.window.openSettings("youtube") })
    }

    companion object {
        val SECTIONS = listOf("Home" to Icons.HOME, "Subscriptions" to Icons.SUBSCRIPTIONS, "History" to Icons.HISTORY, "Playlists" to Icons.PLAYLIST_PLAY)
    }
}

/** What every page of the YouTube tab has around its videos: the rail, search and the account. */
sealed class YtFrame : HBox(18.0), Refreshable, Disposable {
    private val rail = YtRail { section }
    private val top: YtTop by lazy { YtTop(chips(), ::refresh) }
    protected val column = VBox(14.0).apply { minWidth = 0.0; setHgrow(this, Priority.ALWAYS) }
    protected val body = StackPane().apply { VBox.setVgrow(this, Priority.ALWAYS); minHeight = 0.0 }
    private val account = Yt.watchAccount { top.drawAccount(); accountChanged() }

    /** The section the rail marks (null on a search, a channel or a playlist). */
    protected abstract val section: String?
    protected open fun chips(): Node? = null
    protected abstract fun refresh()
    protected abstract fun accountChanged()

    protected fun build() {
        pad(6.0, 24.0, 0.0, 24.0)
        VBox.setVgrow(rail, Priority.ALWAYS)
        val side = VBox(rail).apply { padding = javafx.geometry.Insets(0.0, 0.0, 18.0, 0.0); minWidth = Region.USE_PREF_SIZE }
        children.addAll(side, column)
        column.children.setAll(top, body)
        rail.draw()
    }

    protected fun drawRail() = keepFocus(this) { rail.draw() }
    fun focusSearch() = top.field.requestFocus()
    protected fun searchText(q: String) { top.field.text = q }

    protected fun signInFirst(p: YtPlace) = emptyState(Icons.ACCOUNT, "Sign in to see your ${p.title.lowercase()}",
        "Sign in with your Google account: you get your own Home feed, subscriptions, history and playlists, here and in Music.",
        button("Sign in", Icons.ACCOUNT, "btn-accent") { YtSignInSheet.open() })

    override fun dispose() { account.close() }
}

/**
 * The YouTube tab, as on Android tablets and TVs: a side bar with Home, Subscriptions, History and Playlists, search
 * with your channels and topics beside it, and YouTube's videos as cards, played in the app's own player.
 */
class YouTubePage : YtFrame(), OwnBack, GlitchNamed {
    override val glitchName get() = "YouTube: ${place.title}"
    private var place: YtPlace = YtPlace.Section("Home")
    /** The channel or topic picked on Home (null: All). */
    private var chip: YtPlace? = null
    private val chipRow by lazy { HBox(2.0).apply { alignment = Pos.CENTER_LEFT } }
    private var channels: List<Pair<String, YtPlace>> = emptyList()
    private var channelsFor = -1
    /** The last few pages, with their videos and where they're scrolled to. */
    private val views = object : LinkedHashMap<YtPlace, YtFeedView>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<YtPlace, YtFeedView>) =
            (size > 5 && eldest.value.scene == null).also { if (it) eldest.value.dispose() }
    }
    private val heading = label("", "h2")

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
        // The side bar shows only icons: the section's name heads the page (Home has its chips instead).
        heading.text = place.title
        column.children.remove(heading); if (!home) column.children.add(1, heading)
        if (p.needsSignIn) { body.children.setAll(signInFirst(p)); return }
        val view = views.getOrPut(p) { YtFeedView(p) }
        if (body.children.singleOrNull() !== view) body.children.setAll(view)
        view.shown()
        if (home) loadChannels()
    }

    fun section(name: String) {
        val p = YtPlace.Section(name)
        // The section that's open already: its newest videos.
        if (place == p && chip == null) { refresh(); return }
        place = p; chip = null
        drawRail(); drawChips(); show()
    }

    override fun ownBack(): Boolean {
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
            label(name, "nav-tab").apply {
                minWidth = Region.USE_PREF_SIZE
                if (p == chip && section == "Home") styleClass += "active"
                onClick {
                    if (p == chip && section == "Home") { views[current]?.toTop(); return@onClick }
                    chip = p; place = YtPlace.Section("Home"); drawRail(); drawChips(); show()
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
            if (channels.isNotEmpty()) drawChips()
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
        column.children.add(1, hbox(12.0, button(null, Icons.BACK, "btn-ghost") { Nav.window.back() }.apply { tooltip("Back (Esc)") }, label(place.title, "h2"), *(if (place is YtPlace.Playlist) arrayOf<Node>(playAll) else emptyArray())))
        if (place is YtPlace.Search) { /* The words stay in the box, to change them. */ searchText(place.query) }
        body.children.setAll(view)
        view.shown()
    }

    override fun onShow() = view.shown()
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
