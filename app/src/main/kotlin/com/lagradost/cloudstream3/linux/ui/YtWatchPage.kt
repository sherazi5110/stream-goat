// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.yt.UpNextFilters
import com.lagradost.cloudstream3.linux.yt.Yt
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata
import javafx.geometry.Insets
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.control.Label
import javafx.scene.control.ProgressIndicator
import javafx.scene.control.ScrollPane
import javafx.scene.image.ImageView
import javafx.scene.input.Clipboard
import javafx.scene.input.ClipboardContent
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.rx3.awaitFirstOrNull
import kotlinx.coroutines.withContext

/** A video's comments: the ones read so far, their replies, and the order (Top or Newest). Runs on the UI thread. */
internal class YtComments(private val changed: () -> Unit) {
    val list = ArrayList<CommentItem>()
    var more: String? = null
        private set
    var newest = false
        private set
    var loading = false
        private set
    /** Replies by the comment's own key: empty while they load; not there when closed. */
    val replies = HashMap<String, List<CommentItem>>()
    /** The next part of a long thread of replies, by the comment's own key. */
    val moreReplies = HashMap<String, String>()
    /** Goes up with a change of order or video: an answer for the old one is dropped. */
    private var turn = 0
    private val seen = HashSet<String>()

    fun clear() { turn++; list.clear(); seen.clear(); replies.clear(); moreReplies.clear(); more = null; loading = false; newest = false }

    fun sort(newestFirst: Boolean) { if (newestFirst == newest) return; clear(); newest = newestFirst; changed() }

    suspend fun load(key: String) {
        if (loading) return
        val mine = turn
        loading = true; more = null; changed()
        val g = read(key)
        if (mine != turn) return
        loading = false
        list += g?.first.orEmpty().filter { (!it.message.isNullOrBlank() || it.imageUrl != null) && it.id?.let(seen::add) != false }
        more = g?.second
        changed()
    }

    suspend fun toggleReplies(c: CommentItem) {
        val key = c.nestedCommentsKey ?: return
        if (replies.remove(key) != null) { moreReplies.remove(key); changed(); return }
        replies[key] = emptyList(); changed()
        val mine = turn
        val g = read(key)
        val found = texts(g, c)
        if (mine != turn || key !in replies) return
        if (found.isEmpty()) { replies.remove(key); Toasts.show("YouTube didn't send the replies") }
        else { replies[key] = found; g?.second?.let { moreReplies[key] = it } }
        changed()
    }

    /** The rest of a long thread, a part at a time. */
    suspend fun loadMoreReplies(c: CommentItem) {
        val key = c.nestedCommentsKey ?: return
        val next = moreReplies.remove(key) ?: return
        val mine = turn
        val g = read(next)
        val have = replies[key]
        if (mine != turn || have == null) return
        if (g == null) { moreReplies[key] = next; Toasts.show("YouTube didn't send the replies"); changed(); return }
        val known = have.mapNotNull { it.id }.toHashSet()
        replies[key] = have + texts(g, c).filter { it.id == null || it.id !in known }
        g.second?.takeIf { it != next }?.let { moreReplies[key] = it }
        changed()
    }

    private fun texts(g: Pair<List<CommentItem>, String?>?, of: CommentItem) =
        g?.first.orEmpty().filter { (!it.message.isNullOrBlank() || it.imageUrl != null) && it.id != of.id }

    companion object {
        /** Where comments come from (tests: a pretend YouTube). */
        var read: suspend (String) -> Pair<List<CommentItem>, String?>? = ::readComments
    }
}

private suspend fun readComments(key: String): Pair<List<CommentItem>, String?>? = withContext(Dispatchers.IO) {
    runCatching { Yt.service.commentsService.getCommentsObserve(key).awaitFirstOrNull() }.getOrNull()?.let { it.comments.orEmpty().filterNotNull() to it.nextCommentsKey }
}

/** "4 replies" however YouTube worded it ("View 4 replies", "4"). */
internal fun repliesLabel(label: String?): String? {
    val n = label?.let { Regex("\\d[\\d.,]*\\s?[KMB]?").find(it)?.value?.trim() } ?: return null
    return if (n == "1") "1 reply" else "$n replies"
}

/**
 * A YouTube video's watch page, the same as on Android tablets: the video with its buttons, the title and channel
 * (Subscribe, Like, Share, Save) and the first comment on the left, Up next with its filters on the right. With the
 * comments open they take that place, and Up next moves under the title as a row that scrolls sideways.
 */
class YtWatchPage(first: Yt.Item) : HBox(16.0), Disposable, Refreshable, OwnBack, GlitchNamed {
    var item: Yt.Item = first
        private set
    override val glitchName get() = "YouTube: watch page"

    private val stage: YtStage = YtStage({ hide() }) { full() }
    private val details = VBox(12.0).apply { styleClass += "yt-pane"; pad(16.0) }
    private val underDetails = VBox(12.0)
    private val left: ScrollPane = pageScroll(VBox(12.0, stage, details, underDetails).pad(0.0, 4.0, 24.0, 0.0))
    private val panel = VBox(10.0).apply { styleClass += "yt-pane"; pad(14.0, 8.0, 0.0, 14.0) }
    private val comments = YtComments { if (item === shownFor) drawComments() }
    private var shownFor: Yt.Item? = null
    private var open = false
    private var filter: String? = null
    private var next: List<Yt.Item> = emptyList()
    private var groups: List<Pair<String, List<Yt.Item>>> = emptyList()
    private var drawnMeta: Any? = null
    private val nextList = VBox(16.0).apply { pad(2.0, 8.0, 20.0, 0.0) }
    private val commentList = VBox(2.0).apply { pad(0.0, 8.0, 20.0, 0.0) }
    private val nextScroll = pageScroll(nextList).apply { VBox.setVgrow(this, Priority.ALWAYS); minHeight = 0.0 }
    private val commentScroll = pageScroll(commentList).apply { VBox.setVgrow(this, Priority.ALWAYS); minHeight = 0.0 }
    private var filling: Job? = null
    private var reading: Job? = null
    private val watching = YtSession.watch { update() }
    private var closed = false

    init {
        pad(4.0, 20.0, 0.0, 20.0)
        setHgrow(left, Priority.ALWAYS)
        left.minWidth = 0.0
        children.addAll(left, panel)
        // A third of the window for Up next, as YouTube's own tablet app does.
        widthProperty().addListener { _, _, w -> (w.toDouble() * 0.33).coerceIn(320.0, 520.0).let { panel.minWidth = it; panel.prefWidth = it; panel.maxWidth = it } }
        heightProperty().addListener { _, _, h -> stage.tallest = (h.toDouble() - 122).coerceAtLeast(200.0) }
        VBox.setMargin(panel, Insets(0.0, 0.0, 16.0, 0.0))
        // Near its end the list of comments reads on by itself.
        commentScroll.vvalueProperty().addListener { _, _, v -> if (v.toDouble() > 0.92) comments.more?.let(::read) }
        ytPageKeys(this) { full() }
    }

    /** Back to where the video was opened; it carries on small in the corner. */
    private fun hide() { openComments(false); Nav.window.back() }

    private fun full() = YtFullscreen().enter()

    /** Plays [v] on this page (a card in Up next, or autoplay). */
    fun play(v: Yt.Item) {
        if (v.videoId == null || v.videoId == item.videoId) return
        item = v
        left.vvalue = 0.0
        start(v)
    }

    private fun start(v: Yt.Item) {
        shownFor = v
        drawnMeta = NOTHING; filter = null; next = emptyList(); groups = emptyList(); descriptionOpen = false
        reading?.cancel(); comments.clear()
        nextScroll.vvalue = 0.0; commentScroll.vvalue = 0.0
        YtSession.open(v)
        update()
    }

    override fun onShow() {
        YtSession.onNext = ::play
        // Another video was opened (or this one closed) while something covered the page.
        val now = YtSession.item
        if (now == null) start(item) else if (now.videoId != item.videoId) { item = now; start(now) }
        stage.claim()
    }

    fun claimPicture() = stage.claim()

    override fun ownBack(): Boolean { if (!open) return false; openComments(false); return true }

    override fun dispose() {
        closed = true
        watching.close()
        filling?.cancel(); reading?.cancel()
        YtSession.onNext = null
    }

    // ---------- what the details bring ----------

    private fun update() {
        if (closed || YtSession.item?.videoId != item.videoId) return
        val meta = YtSession.meta
        val key: Any? = meta ?: if (YtSession.metaFailed) FAILED else null
        if (key === drawnMeta) return
        drawnMeta = key
        drawDetails(meta)
        val rows = meta?.suggestions.orEmpty().map { g -> g.title.orEmpty().trim() to g.mediaItems.orEmpty().map(Yt::item).filter { it.isVideo && !it.shorts }.distinctBy { it.videoId } }.filter { it.second.isNotEmpty() }
        next = rows.flatMap { it.second }.distinctBy { it.videoId }
        // YouTube's rows usually come without names: filters made from the videos then.
        groups = (if (rows.count { it.first.isNotBlank() } >= 2) rows.filter { it.first.isNotBlank() }.distinctBy { it.first }
            else UpNextFilters.of(next.map { UpNextFilters.Video(it.channelId, it.subtitle, it.live, it.watched) }, meta?.author, meta?.channelId).map { (name, places) -> name to places.map(next::get) })
        drawSides()
        if (meta != null && comments.list.isEmpty()) firstComments(meta)
    }

    private fun firstComments(meta: MediaItemMetadata) =
        (if (comments.newest) meta.newestCommentsKey ?: meta.commentsKey else meta.commentsKey)?.let(::read)

    private fun read(key: String) { if (!comments.loading) reading = ui.launch { comments.load(key) } }

    private val shownNext: List<Yt.Item> get() = groups.firstOrNull { it.first == filter }?.second ?: next

    private fun openComments(on: Boolean) {
        if (open == on) return
        open = on
        commentScroll.vvalue = 0.0
        drawSides()
        // The keyboard follows: into the comments, and back to their card.
        if (Nav.window.keyboardInUse) (if (on) focusables(panel).firstOrNull() else focusables(underDetails).firstOrNull())?.requestFocus()
    }

    // ---------- Up next ----------

    private fun drawSides() {
        if (open) {
            panel.children.setAll(commentsHeader(), commentScroll)
            underDetails.children.setAll(listOfNotNull(nextShelf()))
            drawComments()
        } else {
            panel.children.setAll(nextHeader(), nextScroll)
            underDetails.children.setAll(listOfNotNull(if (YtSession.meta?.commentsKey != null) preview else null))
            drawPreview()
            drawNext()
        }
    }

    private fun nextHeader(): VBox = VBox(8.0, label("Up next", "h3")).apply {
        if (groups.isNotEmpty()) children += chipLine(HBox(6.0).apply {
            (listOf(null) + groups.map { it.first }).forEach { name ->
                children += label(name ?: "All", "chip", "yt-chip").apply {
                    minWidth = Region.USE_PREF_SIZE
                    if (name == filter) styleClass += "selected"
                    onClick { if (filter != name) { filter = name; nextScroll.vvalue = 0.0; keepFocus(this@YtWatchPage) { drawSides() } } }
                }
            }
        })
    }

    private fun drawNext() {
        filling?.cancel()
        when {
            YtSession.metaFailed && next.isEmpty() -> nextList.children.setAll(VBox(10.0, label("YouTube didn't send Up next", "muted"), button("Retry", Icons.REFRESH, "btn-ghost", "btn-small") { YtSession.retryMeta() })
                .apply { alignment = Pos.CENTER; pad(24.0) })
            YtSession.meta == null -> nextList.children.setAll(spinner())
            else -> {
                val list = shownNext
                nextList.children.clear()
                // A few at a time: sixty cards at once held the video up for a moment.
                filling = ui.launch {
                    list.chunked(6).forEach { some -> nextList.children += some.map { VideoCard(it) { v -> play(v) } }; kotlinx.coroutines.delay(16) }
                }
            }
        }
    }

    /** Up next as a row (while the comments are open). */
    private fun nextShelf(): Node? {
        val list = shownNext
        if (list.isEmpty()) return null
        filling?.cancel()
        val shelf = Shelf("").apply { this.children.first().let { it.isVisible = false; it.isManaged = false } }
        list.take(40).forEach { shelf.add(VideoCard(it, 240.0) { v -> play(v) }) }
        return VBox(10.0, nextHeader(), shelf)
    }

    private fun spinner(): Node = StackPane(ProgressIndicator().apply { setMaxSize(28.0, 28.0) }).apply { pad(24.0) }

    // ---------- title, channel, buttons ----------

    private var descriptionOpen = false

    private fun drawDetails(meta: MediaItemMetadata?) {
        val author = meta?.author ?: item.subtitle.substringBefore('•').trim()
        val channelId = meta?.channelId ?: item.channelId
        val title = label(meta?.title ?: item.title, "yt-title").apply { isWrapText = true }
        val facts = listOfNotNull(meta?.viewCount, meta?.publishedDate).filter { it.isNotBlank() }.joinToString("  •  ").ifBlank { item.subtitle }

        var subscribed = meta?.isSubscribed == true
        lateinit var subscribe: Label
        fun drawSubscribe() { subscribe.text = if (subscribed) "Subscribed" else "Subscribe"; subscribe.styleClass.remove("on"); if (subscribed) subscribe.styleClass += "on" }
        subscribe = label("", "yt-subscribe").onClick {
            if (channelId == null) { Toasts.show("Still loading the channel; try again in a moment"); YtSession.retryMeta(); return@onClick }
            if (!Yt.signedIn) { askToSignIn("Sign in to YouTube to subscribe"); return@onClick }
            val want = !subscribed
            subscribed = want; drawSubscribe()
            ui.launch {
                val ok = withContext(Dispatchers.IO) { runCatching { if (want) Yt.service.mediaItemService.subscribe(channelId) else Yt.service.mediaItemService.unsubscribe(channelId) }.isSuccess }
                if (!ok) { subscribed = !want; drawSubscribe(); Toasts.show("Couldn't reach YouTube. Try again.") }
            }
        }.apply { minWidth = Region.USE_PREF_SIZE }
        drawSubscribe()
        val name = vbox(0.0, label(author, "bold"), label(meta?.subscriberCount, "muted", "small").apply { isManaged = text.isNotBlank() }).apply { minWidth = 0.0 }
        val who = hbox(12.0, ytAvatar(author, meta?.authorImageUrl, 40.0), name).apply {
            minWidth = 0.0
            if (channelId != null) { tooltip("Open the channel"); onClick { item.channel(channelId, author)?.let(::openYt) } }
        }

        var liked = meta?.likeStatus == 1
        lateinit var like: Label
        fun drawLike() {
            like.text = listOfNotNull(if (liked) "Liked" else "Like", meta?.likeCount?.takeIf { it.isNotBlank() }).joinToString("  •  ")
            like.styleClass.remove("selected"); if (liked) like.styleClass += "selected"
        }
        fun action(text: String, path: String, run: () -> Unit) = label(text, "chip", "yt-chip").apply { graphic = icon(path, 16.0); graphicTextGap = 7.0; minWidth = Region.USE_PREF_SIZE; onClick { run() } }
        val video = item
        like = action("Like", Icons.THUMB_UP) {
            if (!Yt.signedIn) { askToSignIn("Sign in to YouTube to like videos"); return@action }
            liked = !liked; drawLike()
            val want = liked
            ui.launch(Dispatchers.IO) { runCatching { if (want) Yt.service.mediaItemService.setLike(video.raw) else Yt.service.mediaItemService.removeLike(video.raw) } }
        }
        drawLike()
        val share = action("Share", Icons.SHARE) {
            Clipboard.getSystemClipboard().setContent(ClipboardContent().apply { putString("https://youtu.be/${video.videoId}") })
            Toasts.show("Link copied")
        }.apply { tooltip("Copies the video's link") }
        val save = action("Save", Icons.PLAYLIST_ADD) {
            if (!Yt.signedIn) { askToSignIn("Sign in to YouTube to save to Watch later"); return@action }
            ui.launch {
                val ok = withContext(Dispatchers.IO) { runCatching { Yt.service.mediaItemService.addToPlaylistObserve("WL", video.videoId).awaitFirstOrNull() }.isSuccess }
                Toasts.show(if (ok) "Saved to Watch later" else "Couldn't save")
            }
        }.apply { tooltip("Save to Watch later") }
        details.children.setAll(vbox(4.0, title, label(facts, "muted")),
            javafx.scene.layout.FlowPane(16.0, 10.0, hbox(14.0, who, subscribe).apply { minWidth = 0.0 }, hbox(8.0, like, share, save)).apply { rowValignment = javafx.geometry.VPos.CENTER })
        meta?.description?.takeIf { it.isNotBlank() }?.let { text ->
            val words = label(text, "yt-description").apply { isWrapText = true }
            val more = label("", "yt-more")
            fun draw() { words.maxHeight = if (descriptionOpen) Region.USE_COMPUTED_SIZE else 40.0; words.minHeight = if (descriptionOpen) Region.USE_PREF_SIZE else 0.0; more.text = if (descriptionOpen) "Show less" else "...more" }
            draw()
            details.children += VBox(4.0, words, more).apply { onClick { descriptionOpen = !descriptionOpen; draw() } }
        }
    }

    private fun askToSignIn(why: String) = Toasts.show(why, "Sign in" to { YtSignInSheet.open() }, seconds = 6.0)

    // ---------- comments ----------

    private val previewCount = label("", "muted")
    private val previewText = label("", "yt-comment").apply { isWrapText = true; maxHeight = 40.0 }
    private val previewRow = HBox(10.0).apply { alignment = Pos.CENTER_LEFT }
    private val preview = VBox(8.0, hbox(8.0, label("Comments", "bold"), previewCount, spacer(), icon(Icons.CHEVRON_RIGHT, 20.0)), previewRow).apply {
        styleClass += "yt-pane"; styleClass += "yt-comments-card"
        pad(14.0, 16.0)
        onClick { openComments(true) }
    }

    /** The comments' card under the title: how many, and the first one. Opens them beside the video. */
    private fun drawPreview() {
        previewCount.text = YtSession.meta?.commentsCount.orEmpty()
        val first = comments.list.firstOrNull()
        previewText.text = first?.message?.replace('\n', ' ') ?: if (comments.loading || comments.list.isEmpty() && reading?.isActive != false) "Loading…" else "Open the comments"
        previewRow.children.setAll(listOfNotNull(first?.let { ytAvatar(it.authorName, it.authorPhoto, 28.0) }, previewText))
    }

    private fun commentsHeader(): Node {
        val row = hbox(8.0, label("Comments", "h3"), label(YtSession.meta?.commentsCount, "muted"), spacer())
        if (YtSession.meta?.newestCommentsKey != null) listOf("Top" to false, "Newest" to true).forEach { (name, newest) ->
            row.children += label(name, "chip", "yt-chip").apply {
                minWidth = Region.USE_PREF_SIZE
                if (comments.newest == newest) styleClass += "selected"
                onClick {
                    if (comments.newest == newest) return@onClick
                    reading?.cancel(); comments.sort(newest); commentScroll.vvalue = 0.0
                    YtSession.meta?.let(::firstComments)
                    keepFocus(this@YtWatchPage) { panel.children[0] = commentsHeader() }
                }
            }
        }
        row.children += button(null, Icons.CLOSE, "btn-ghost", "btn-small") { openComments(false) }.apply { tooltip("Close comments") }
        return row
    }

    /** Rows already drawn stay (a long comment stays open, nothing jumps): only new ones are added. */
    private val drawn = LinkedHashMap<Any, Node>()

    // Last, when everything above is there.
    init { start(first) }

    private fun drawComments() {
        if (!open) { drawPreview(); return }
        val rows = ArrayList<Node>()
        val keep = HashSet<Any>()
        fun row(key: Any, make: () -> Node) { keep += key; rows += drawn.getOrPut(key, make) }
        if (comments.list.isEmpty()) rows += label(when {
            YtSession.meta != null && YtSession.meta?.commentsKey == null -> "Comments are off for this video."
            comments.loading || YtSession.meta == null -> "Loading comments…"
            else -> "YouTube didn't send any comments."
        }, "muted").apply { pad(16.0) }
        comments.list.forEach { c ->
            val key = c.nestedCommentsKey
            val replies = key?.let { comments.replies[it] }
            row(c to (replies != null)) { YtCommentRow(c, reply = false, repliesOpen = replies != null) { ui.launch { comments.toggleReplies(c) } } }
            if (replies != null) { if (replies.isEmpty()) rows += spinner() else replies.forEach { r -> row(r) { YtCommentRow(r, reply = true, repliesOpen = false) {} } } }
            if (key in comments.moreReplies) row(c to "more") { HBox(label("More replies", "chip", "yt-chip").onClick { ui.launch { comments.loadMoreReplies(c) } }).apply { padding = Insets(0.0, 0.0, 8.0, 52.0) } }
        }
        comments.more?.let { key -> rows += HBox(label("More comments", "chip", "yt-chip").onClick { read(key) }).apply { pad(8.0) } }
        if (comments.loading && comments.list.isNotEmpty()) rows += spinner()
        drawn.keys.retainAll(keep)
        if (rows != commentList.children) keepFocus(this) { commentList.children.setAll(rows) }
    }

    companion object {
        private val NOTHING = Any()
        private val FAILED = Any()
    }
}

/** One comment: a long one opens with a click, "4 replies" shows them under it. */
private class YtCommentRow(c: CommentItem, reply: Boolean, repliesOpen: Boolean, onReplies: () -> Unit) : VBox(0.0) {
    init {
        val picture = if (reply) 24.0 else 34.0
        if (reply) padding = Insets(0.0, 0.0, 0.0, 42.0)
        val words = VBox(3.0).apply { minWidth = 0.0; HBox.setHgrow(this, Priority.ALWAYS) }
        c.pinnedLabel?.let { words.children += label("📌 $it", "muted", "small") }
        words.children += label(listOfNotNull(c.authorName, c.publishedDate).joinToString("  •  "), "muted", "small")
        val row = HBox(10.0, ytAvatar(c.authorName, c.authorPhoto, picture), words).apply { pad(8.0, 6.0); styleClass += "yt-comment-row" }
        if (!c.message.isNullOrBlank()) {
            val text = label(c.message, "yt-comment").apply { isWrapText = true; maxHeight = SHORT }
            val more = label("Read more", "yt-more").apply { isVisible = false; isManaged = false }
            words.children.addAll(text, more)
            var whole = false
            // Whether it's cut is known once it has a width.
            fun cut() = text.width > 0 && Label(text.text).apply { font = text.font; isWrapText = true }.let { probe -> textHeight(probe, text.width) > SHORT + 2 }
            text.widthProperty().addListener { _, _, _ -> if (!whole) cut().let { more.isVisible = it; more.isManaged = it } }
            row.onClick {
                if (!whole && !more.isVisible) return@onClick
                whole = !whole
                text.maxHeight = if (whole) Region.USE_COMPUTED_SIZE else SHORT
                text.minHeight = if (whole) Region.USE_PREF_SIZE else 0.0
                more.text = if (whole) "Show less" else "Read more"
            }
        }
        c.imageUrl?.let { url ->
            val shape = c.imageAspectRatio.takeIf { it > 0.2f }?.toDouble() ?: 1.0
            words.children += StackPane(ImageView().also { Images.load(it, webAddress(url), 160.0, 160.0 / shape, bias = 0.5) }).apply { maxWidth = Region.USE_PREF_SIZE; roundedClip(this, 10.0) }
        }
        c.likeCount?.takeIf { it.isNotBlank() }?.let { words.children += label(it, "muted", "small").apply { graphic = icon(Icons.THUMB_UP, 12.0); graphicTextGap = 5.0 } }
        children += row
        // YouTube doesn't always say how many there are.
        if (!reply && c.nestedCommentsKey != null) (repliesLabel(c.replyCount) ?: "Replies").let {
            children += HBox(label(if (repliesOpen) "Hide replies" else "$it ›", "yt-replies").onClick { onReplies() }).apply { padding = Insets(0.0, 0.0, 6.0, picture + 10.0) }
        }
    }

    companion object {
        /** Four lines. */
        private const val SHORT = 78.0
        private fun textHeight(probe: Label, width: Double): Double =
            javafx.scene.text.Text(probe.text).apply { font = probe.font; wrappingWidth = width }.layoutBounds.height
    }
}
