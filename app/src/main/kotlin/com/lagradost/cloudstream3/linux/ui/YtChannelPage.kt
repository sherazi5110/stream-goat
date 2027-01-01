// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.yt.Yt
import com.lagradost.cloudstream3.linux.yt.YtChannel
import com.liskovsoft.mediaserviceinterfaces.data.CommunityPost
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.Label
import javafx.scene.control.ProgressIndicator
import javafx.scene.control.ScrollPane
import javafx.scene.control.TextField
import javafx.scene.image.ImageView
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One of a channel's tabs: its videos, its Shorts, or a playlist by its name; more of them load near the end. UI thread. */
internal class YtChannelTab(val title: String, first: Yt.Row?) {
    val items = ArrayList<Yt.Item>()
    private var next: Yt.Row? = null
    private val have = HashSet<String>()
    var loading = false
        private set
    var error: String? = null
    /** Latest, Popular, Oldest in YouTube's words; null: not asked for yet. */
    var orders: List<Yt.Row>? = null
    var order: String? = null
        private set
    /** Goes up when the order changes: what was still on its way for the old one is dropped. */
    private var turn = 0
    val shorts get() = items.isNotEmpty() && items.all { it.shorts }
    val hasMore get() = next != null

    init { first?.let(::add) }

    private fun add(r: Yt.Row): Int {
        val fresh = r.items.filter { (it.isVideo || it.isChannel || it.isPlaylist) && it.key?.let(have::add) == true }
        items += fresh
        next = r.takeIf { it.raw?.nextPageKey != null }
        return fresh.size
    }

    /** The next page; a page with nothing new asks for the one after it. */
    suspend fun more(changed: () -> Unit) {
        if (loading || next == null) return
        val mine = turn
        loading = true; error = null; changed()
        try {
            for (i in 0 until 3) {
                val from = next ?: break
                val page = Yt.more(from)
                if (mine != turn) return
                if (page == null) { next = null; break }
                if (add(page) > 0) break
            }
        } catch (e: CancellationException) { if (mine == turn) loading = false; throw e } catch (e: Exception) { if (mine == turn) error = e.message ?: e.toString() }
        if (mine == turn) { loading = false; changed() }
    }

    suspend fun sort(by: Yt.Row, changed: () -> Unit) {
        if (by.title == order) return
        val mine = ++turn
        loading = true; error = null; changed()
        val page = try { Yt.more(by) } catch (e: CancellationException) { loading = false; throw e } catch (e: Exception) { null }
        if (mine != turn) return
        loading = false
        // What's there stays when YouTube doesn't answer.
        if (page == null) Toasts.show("YouTube didn't send them in that order")
        else { items.clear(); have.clear(); order = by.title; add(page) }
        changed()
    }
}

/**
 * A channel's page, as in MeeTube: banner, photo, name, subscribers, description and Subscribe, then its tabs (Videos,
 * Shorts, its playlists by name) with their videos, a search among them, their order, and the channel's posts.
 */
class YtChannelPage(private val item: Yt.Item) : YtFrame(), GlitchNamed {
    override val glitchName get() = "YouTube: channel"
    override val section: String? = null
    private val id = item.channelId?.takeIf { it.isNotBlank() } ?: item.raw.channelId?.takeIf { it.isNotBlank() }
    private var head: YtChannel.Head? = null
    private var known: YtChannel.Known? = null
    private var subscribed = false
    private var tabs: List<YtChannelTab> = emptyList()
    /** What's under the tabs: one of them or [found] (a search); null with [postsOpen]. */
    private var open: YtChannelTab? = null
    private var found: YtChannelTab? = null
    private var postsOpen = false
    private val posts = ArrayList<CommunityPost>()
    private var postsNext: String? = null
    private var postsLoading = false
    private var postsError: String? = null
    private var loading = false
    private var error: String? = null
    private val jobs = ArrayList<Job>()
    private var filling: Job? = null

    private val name get() = head?.name ?: item.title.ifBlank { "Channel" }
    private val heading = label("", "h2").apply { minWidth = 0.0; HBox.setHgrow(this, Priority.ALWAYS); maxWidth = Double.MAX_VALUE }
    private val field = TextField().apply {
        styleClass.setAll("text-field", "yt-search"); promptText = "Search this channel"
        setOnAction { text.trim().takeIf { it.isNotEmpty() }?.let(::search) }
    }
    private val postsChip = label("Posts", "chip", "yt-chip").onClick { togglePosts() }
    private val sortChip: Label = label("Sort", "chip", "yt-chip")
    private val bannerView = ImageView()
    private val banner = AspectBox(1 / 6.2).apply { styleClass += "yt-picture"; children += bannerView; roundedClip(this, 20.0) }
    private val headBox = VBox(12.0)
    private val tabRow = HBox(8.0).apply { alignment = Pos.CENTER_LEFT }
    private val tabLine = chipLine(tabRow)
    private val wide = CardGrid()
    private val tall = CardGrid(184.0)
    private val postBox = VBox(14.0).apply { maxWidth = 860.0 }
    private val footer = hbox(12.0).apply { alignment = Pos.CENTER; minHeight = 40.0 }
    private val content = VBox(16.0, banner, headBox, tabLine, wide, footer).apply { pad(4.0, 24.0, 28.0, 0.0) }
    private val scroll: ScrollPane = pageScroll(content)
    /** The cards on screen and whose they are: a longer list only adds to them. */
    private var shownTab: YtChannelTab? = null
    private var shownOrder: String? = null
    private var shownCount = 0

    init {
        build()
        val magnifier = icon(Icons.SEARCH, 18.0)
        val searchBox = StackPane(field, magnifier).apply {
            StackPane.setAlignment(magnifier, Pos.CENTER_LEFT); StackPane.setMargin(magnifier, Insets(0.0, 0.0, 0.0, 16.0))
            styleClass.addAll("nav-pill", "yt-top"); minWidth = 200.0; prefWidth = 270.0; maxWidth = 270.0
        }
        sortChip.onClick { openSort() }
        listOf(postsChip, sortChip).forEach { it.minWidth = Region.USE_PREF_SIZE }
        // The channel has a bar of its own in place of the tab's search.
        column.children.setAll(hbox(12.0, heading, postsChip, sortChip,
            *(if (id != null) arrayOf<Node>(searchBox) else emptyArray())).apply { padding = Insets(4.0, 24.0, 0.0, 0.0) }, body)
        body.children.setAll(scroll)
        bannerView.fitWidthProperty().bind(banner.widthProperty()); bannerView.fitHeightProperty().bind(banner.heightProperty())
        scroll.vvalueProperty().addListener { _, _, _ -> nearEnd() }
        scroll.viewportBoundsProperty().addListener { _, _, _ -> nearEnd() }
        content.heightProperty().addListener { _, _, _ -> nearEnd() }
        drawHead(); draw()
    }

    override fun onShow() { if (tabs.isEmpty() && error == null) load() }

    private fun later(block: suspend () -> Unit) { jobs.removeIf { !it.isActive }; jobs += ui.launch { block() } }

    private fun load() {
        if (loading || YtFeed.offlineForTests) return
        loading = true; error = null; draw()
        val top = ui.launch { if (head == null) id?.takeIf { it.startsWith("UC") }?.let { head = YtChannel.head(it); drawHead(); draw() } }
        jobs += top
        later {
            Yt.init()
            try { Yt.channel(item).collect(::use) }
            catch (e: CancellationException) { loading = false; throw e } catch (e: Exception) { if (tabs.isEmpty()) error = e.message ?: e.toString() }
            loading = false
            if (tabs.isEmpty() && error == null) error = "YouTube sent no videos for this channel."
            draw()
            top.join()
            // Whether you're subscribed (and, when the page's head didn't come, the photo and how many are).
            val video = tabs.firstNotNullOfOrNull { t -> t.items.firstOrNull { it.isVideo } }?.videoId
            if (id != null && video != null && (Yt.signedIn || head == null)) YtChannel.known(id, video)?.let { known = it; subscribed = it.subscribed; drawHead() }
        }
    }

    /** The page as sent so far: tabs that are there already stay as they are (you may have scrolled or sorted them). */
    internal fun use(rows: List<Yt.Row>) {
        val kept = rows.filter { r -> r.items.any { it.isVideo || it.isChannel || it.isPlaylist } }
        tabs = kept.mapIndexed { i, r -> tabs.getOrNull(i) ?: YtChannelTab(r.title.ifBlank { if (i == 0) "Videos" else "More" }, r) }
        if (open == null && !postsOpen) open = tabs.firstOrNull()
        draw()
    }

    // ---------- the head ----------

    private fun drawHead(): Unit = keepFocus(this) {
        heading.text = name
        val h = head
        banner.isVisible = h?.banner != null; banner.isManaged = banner.isVisible
        if (h?.banner != null) Images.load(bannerView, h.banner, 1400.0, 226.0, bias = 0.5)
        val lines = VBox(3.0, label(name, "yt-channel-name")).apply { minWidth = 0.0; alignment = Pos.CENTER_LEFT; HBox.setHgrow(this, Priority.ALWAYS) }
        h?.handle?.let { lines.children += label(it, "yt-channel-handle") }
        val numbers = h?.numbers?.takeIf { it.isNotEmpty() } ?: listOfNotNull(known?.subscribers)
        if (numbers.isNotEmpty()) lines.children += label(numbers.joinToString(" • "), "muted")
        val photo = h?.photo ?: known?.photo ?: item.thumbnail?.takeIf { item.raw.videoId == null }
        headBox.children.setAll(hbox(18.0, ytAvatar(name, photo, 92.0), lines))
        h?.about?.let { about ->
            // Two lines of it until you ask for the rest.
            val text = label(about.replace(Regex("\\s*\\n\\s*"), " "), "yt-description").apply { isWrapText = true; maxHeight = 40.0; minHeight = 0.0; maxWidth = Double.MAX_VALUE; tooltip("Show all of it, or less") }
            var whole = false
            text.onClick {
                whole = !whole
                text.text = if (whole) about else about.replace(Regex("\\s*\\n\\s*"), " ")
                text.maxHeight = if (whole) Region.USE_COMPUTED_SIZE else 40.0
            }
            headBox.children += text
        }
        if (id != null) headBox.children += label(if (subscribed) "Subscribed" else "Subscribe", "yt-subscribe").apply {
            maxWidth = Region.USE_PREF_SIZE
            if (subscribed) styleClass += "on"
            maxWidth = Double.MAX_VALUE; alignment = Pos.CENTER; minHeight = 42.0
            onClick {
                if (!Yt.signedIn) { Toasts.show("Sign in to YouTube to subscribe"); YtSignInSheet.open(); return@onClick }
                val want = !subscribed
                subscribed = want; drawHead()
                later { try { YtChannel.subscribe(id, want) } catch (e: CancellationException) { throw e } catch (e: Exception) { subscribed = !want; drawHead(); Toasts.show("Couldn't reach YouTube. Try again.") } }
            }
        }
    }

    // ---------- tabs, order, search, posts ----------

    private fun show(t: YtChannelTab) { postsOpen = false; open = t; draw() }

    /** The channel's videos are its first tab that isn't Shorts: only those and the Shorts can be sorted. */
    private val canSort: Boolean get() = id != null && !postsOpen && open.let { it != null && it !== found && (it.shorts || it === tabs.firstOrNull { t -> !t.shorts && t.items.any { v -> v.isVideo } }) }

    private fun openSort() {
        val t = open ?: return
        later {
            if (t.orders == null) t.orders = try { YtChannel.orders(id!!, t.shorts) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            val list = t.orders.orEmpty()
            if (list.isEmpty()) { t.orders = null; Toasts.show("YouTube didn't send the orders"); return@later }
            if (open === t && sortChip.scene != null) Popover.show(sortChip, Popover.panel(*list.mapIndexed { i, o ->
                Popover.row(null, o.title, selected = t.order == o.title || (t.order == null && i == 0)) { later { t.sort(o, ::draw) } }
            }.toTypedArray()))
        }
    }

    private fun search(words: String) {
        val title = "“$words”"
        val wait = YtChannelTab(title, null)
        found = wait; show(wait)
        later {
            val row = try { YtChannel.search(id!!, words) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            if (found !== wait) return@later
            val answer = YtChannelTab(title, row)
            if (answer.items.isEmpty()) answer.error = if (row == null) "YouTube didn't answer." else "No videos of this channel match."
            found = answer
            if (open === wait) open = answer
            draw()
        }
    }

    private fun togglePosts() {
        postsOpen = !postsOpen
        if (!postsOpen) open = open ?: tabs.firstOrNull() else if (posts.isEmpty()) morePosts()
        draw()
    }

    private fun morePosts() {
        if (postsLoading || id == null || (posts.isNotEmpty() && postsNext == null)) return
        postsLoading = true; postsError = null; draw()
        later {
            try {
                val page = YtChannel.posts(id, postsNext)
                addPosts(page?.posts.orEmpty(), page?.nextPageToken)
                if (posts.isEmpty()) postsError = "This channel has no posts to show."
            } catch (e: CancellationException) { throw e } catch (e: Exception) { postsError = e.message ?: e.toString() }
            finally { postsLoading = false }
            draw()
        }
    }

    private fun addPosts(list: List<CommunityPost>, next: String?) {
        val have = posts.mapTo(HashSet()) { it.id }
        val fresh = list.filter { have.add(it.id) }
        posts += fresh
        postsNext = next?.takeIf { it.isNotBlank() && it != postsNext && fresh.isNotEmpty() }
        postBox.children += fresh.map(::postCard)
    }

    // ---------- what's under the head ----------

    private fun draw() {
        keepFocus(this) {
            tabRow.children.setAll(listOfNotNull(found).map { it to "search" }.plus(tabs.map { it to "tab" }).map { (t, kind) ->
                label(t.title, "chip", "yt-chip").apply {
                    minWidth = Region.USE_PREF_SIZE
                    if (kind == "search") { graphic = icon(Icons.SEARCH, 14.0) }
                    if (t === open && !postsOpen) styleClass += "selected"
                    onClick { show(t) }
                }
            })
        }
        tabLine.isVisible = tabRow.children.size > 1 || postsOpen; tabLine.isManaged = tabLine.isVisible
        postsChip.isVisible = head?.hasPosts == true || posts.isNotEmpty(); postsChip.isManaged = postsChip.isVisible
        postsChip.styleClass.remove("selected"); if (postsOpen) postsChip.styleClass += "selected"
        sortChip.isVisible = canSort; sortChip.isManaged = canSort
        sortChip.text = open?.order ?: "Sort"
        sortChip.styleClass.remove("selected"); if (open?.order != null) sortChip.styleClass += "selected"
        val t = open.takeIf { !postsOpen }
        val under: Region = if (postsOpen) postBox else if (t?.shorts == true) tall else wide
        if (content.children[3] !== under) content.children[3] = under
        if (!postsOpen) fill(t, under as CardGrid)
        val busy = if (postsOpen) postsLoading else if (t == null) loading || (tabs.isEmpty() && error == null) else t.loading || (t === found && t.items.isEmpty() && t.error == null)
        val wrong = if (postsOpen) postsError else if (t == null) error else t.error
        footer.children.setAll(when {
            busy -> listOf(ProgressIndicator().apply { setMaxSize(28.0, 28.0); setPrefSize(28.0, 28.0) })
            wrong != null -> listOf(label(wrong, "muted")) + (if (t != null && t === found) emptyList() else listOf(button("Try again", Icons.REFRESH, "btn-ghost", "btn-small") {
                if (postsOpen) morePosts() else if (t == null) { error = null; load() } else later { t.more(::draw) } }))
            else -> emptyList()
        })
    }

    /** The tab's cards, a few at a time; more of the same tab are added to those there. */
    private fun fill(t: YtChannelTab?, grid: CardGrid) {
        val same = t != null && t === shownTab && t.order == shownOrder && t.items.size >= shownCount
        if (same && t!!.items.size == shownCount) return
        filling?.cancel()
        if (!same) { wide.children.clear(); tall.children.clear(); shownCount = 0 }
        shownTab = t; shownOrder = t?.order
        if (t == null) return
        // Cards already made stay (one that stopped halfway goes on from there).
        val from = grid.children.size
        shownCount = t.items.size
        val list = t.items.drop(from)
        filling = ui.launch {
            list.chunked(8).forEach { some -> grid.children += some.map { v -> VideoCard(v, tall = grid === tall, ofChannel = name, action = ::openYt) }; delay(16) }
            filling = null
            nearEnd()
        }
    }

    private fun nearEnd() {
        if (scene == null || filling?.isActive == true) return
        val below = (content.height - scroll.viewportBounds.height) * (1 - scroll.vvalue)
        if (below >= scroll.viewportBounds.height * 1.2) return
        if (postsOpen) { if (posts.isNotEmpty() && postsError == null && postsNext != null) morePosts() }
        else open?.let { t -> if (t.hasMore && !t.loading && t.error == null) later { t.more(::draw) } }
    }

    /** One of the channel's posts: what it says, its picture, video or poll. */
    private fun postCard(p: CommunityPost): Node = VBox(10.0).apply {
        styleClass += "yt-pane"; pad(16.0, 18.0); maxWidth = Double.MAX_VALUE
        children += hbox(10.0, ytAvatar(p.author ?: name, p.avatarUrl ?: head?.photo, 34.0), label(listOfNotNull(p.author ?: name, p.timeText).filter { it.isNotBlank() }.joinToString(" • "), "muted", "small"))
        val said = YtChannel.words(p)
        if (said.isNotEmpty()) {
            val text = label(said, "yt-comment").apply { isWrapText = true; maxHeight = 130.0 }
            children += text
            if (said.length > 420 || said.count { it == '\n' } > 5) readMore(text)
        }
        val pictures = p.attachment?.images.orEmpty()
        pictures.firstOrNull()?.let { i ->
            val ratio = (if (i.width > 0 && i.height > 0) i.width / i.height.toDouble() else 1.0).coerceIn(0.6, 3.0)
            val h = minOf(380.0, 780.0 / ratio)
            children += StackPane(ImageView().also { Images.load(it, i.url, h * ratio, h, bias = 0.5) }).apply { setMaxSize(h * ratio, h); setMinSize(0.0, h); roundedClip(this, 12.0) }
            if (pictures.size > 1) children += label("1 of ${pictures.size} pictures", "muted", "small")
        }
        p.attachment?.video?.takeIf { !it.id.isNullOrBlank() }?.let { v ->
            val picture = StackPane(ImageView().also { Images.load(it, "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg", 160.0, 90.0, bias = 0.5) }).apply { setMinSize(160.0, 90.0); setMaxSize(160.0, 90.0); roundedClip(this, 10.0) }
            children += hbox(12.0, picture, label(v.title.orEmpty(), "yt-card-title").apply { isWrapText = true; minWidth = 0.0 }).apply {
                styleClass += "yt-comment-row"; onClick { openYt(Yt.videoItem(v.id, v.title.orEmpty(), v.author ?: name, v.thumbnailUrl, 0)) }
            }
        }
        p.attachment?.poll?.let { poll ->
            poll.choices.orEmpty().forEach { c -> children += label(c, "yt-poll-choice").apply { maxWidth = Double.MAX_VALUE; isWrapText = true } }
            poll.totalVotesText?.takeIf { it.isNotBlank() }?.let { children += label(it, "muted", "small") }
        }
        p.likeCountText?.takeIf { it.isNotBlank() }?.let { children += label("👍 $it", "muted", "small") }
    }

    private fun VBox.readMore(text: Label) {
        var whole = false
        lateinit var more: Label
        more = label("Read more", "yt-more").onClick { whole = !whole; text.maxHeight = if (whole) Region.USE_COMPUTED_SIZE else 130.0; more.text = if (whole) "Show less" else "Read more" }
        children += more
    }

    override fun refresh() { Yt.forgetPages(); restart() }
    override fun accountChanged() { if (scene != null) restart() }
    private fun restart() {
        jobs.forEach { it.cancel() }; jobs.clear(); filling?.cancel()
        head = null; known = null; subscribed = false; tabs = emptyList(); open = null; found = null; postsOpen = false; loading = false; error = null
        posts.clear(); postBox.children.clear(); postsNext = null; postsError = null; postsLoading = false
        drawHead(); draw(); load()
    }
    override fun dispose() { super.dispose(); jobs.forEach { it.cancel() }; filling?.cancel() }

    /** Pictures and tests: this page as YouTube would have sent it, without the internet. */
    internal fun forTests(head: YtChannel.Head, rows: List<Yt.Row>, posts: List<CommunityPost>) { this.head = head; addPosts(posts, null); drawHead(); use(rows) }
}
