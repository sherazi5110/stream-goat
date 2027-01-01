// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.material.icons.filled.SwapVert
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemMetadata
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.yt.Yt
import io.github.sherazi5110.cloudstream.yt.YouTubeApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.rx3.awaitFirstOrNull
import kotlinx.coroutines.withContext

/**
 * A YouTube video's watch page, as in the player design: the video in a glass stage (Play, time, Quality, Speed, Audio
 * mode, captions, PiP, full screen), the title and channel (Subscribe, Like, Share, Save), the first comment, and Up next or
 * the comments beside it (see [YtWatchLayout]). Turning a phone sideways or ⛶ fills the screen.
 */
@Composable
fun YtWatchScreen(screen: Screen.YtWatch) {
    val item = screen.item
    val id = item.videoId ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val wide = (isWide && androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600) || isTv
    // The video plays in the app-wide YouTube player: leaving this page, it carries on in the mini player.
    LaunchedEffect(id) { YtSession.open(item) }
    // TVs have no mini player: leaving the watch page (not for the next video) stops the video.
    // TVs keep playing in the top pill after Back, except in Saver mode (1–2 GB TVs), where leaving stops the video.
    DisposableEffect(Unit) { onDispose { if (isTv && io.github.sherazi5110.cloudstream.Memory.saver && Nav.top !is Screen.YtWatch) YtSession.close() } }
    val player = YtSession.player
    val meta = YtSession.meta
    val error = YtSession.error
    val subtitles = YtSession.subtitles
    val subChoice = YtSession.subChoice
    val captions = subChoice != null
    val playing = YtSession.playing; val position = YtSession.position; val duration = YtSession.duration
    val speed = YtSession.speed; val audioOnly = YtSession.audioOnly; val height = YtSession.height; val width = YtSession.width
    var full by remember { mutableStateOf(false) }
    var showComments by remember { mutableStateOf(false) }
    val comments = remember(id) { YtComments() }
    LaunchedEffect(id, meta?.commentsKey, comments.newest) {
        (if (comments.newest) meta?.newestCommentsKey ?: meta?.commentsKey else meta?.commentsKey)?.let { if (comments.list.isEmpty()) comments.load(it) }
    }

    // Back closes the comments first, as their ✕ does.
    BackHandler(enabled = showComments && !full) { showComments = false }
    BackHandler(enabled = full) { full = false }
    val activity = ctx.findActivity()
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val phoneSized = config.smallestScreenWidthDp < 600 && !isTv
    // A phone turned sideways: the video fills the screen (and back upright: the page again).
    val landscape = config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    // A wide video turns the phone sideways; a tall one (Shorts) stays upright.
    val tallVideo = width in 1 until height
    LaunchedEffect(landscape) { if (phoneSized) { if (landscape) full = true else if (full && !tallVideo) full = false } }
    // Full screen: the video alone, system bars hidden; phones turn sideways.
    DisposableEffect(full, tallVideo) {
        val w = activity?.window
        val ctl = w?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView) }
        if (full) {
            fillsScreen = true
            ctl?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            ctl?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (phoneSized) activity?.requestedOrientation = if (tallVideo) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        onDispose {
            if (full) {
                fillsScreen = false
                ctl?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    fun defaultSubtitle(): Int? = YtSession.defaultSubtitle()
    fun pickSubtitle(choice: Int?) = YtSession.pickSubtitle(choice)

    val stage: @Composable (Modifier) -> Unit = { m ->
        VideoStage(m, player, item, meta, full, playing, position, duration, speed, audioOnly, captions, subtitles.isNotEmpty(), height, error,
            onPlay = { if (player.isPlaying) player.pause() else player.play() },
            onSeek = { player.seekTo(it) },
            onSpeed = { YtSession.speed = it; player.setPlaybackSpeed(it) },
            onAudio = {
                YtSession.audioOnly = !audioOnly
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !audioOnly).build()
            },
            onCaptions = { pickSubtitle(if (captions) null else defaultSubtitle()) },
            onQuality = { h ->
                val b = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                if (h > 0) player.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }?.let { g ->
                    (0 until g.length).firstOrNull { g.getTrackFormat(it).height == h }?.let { b.setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, it)) }
                }
                player.trackSelectionParameters = b.build()
            },
            onPip = {
                runCatching { activity?.enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build()) }
            },
            onFull = { full = !full })
    }

    if (full) {
        YtFullscreen(player, meta?.title ?: item.title, playing, position, duration, speed, height,
            subtitleNames = subtitles.map { it.lang }, subChoice = subChoice, defaultSubtitle = defaultSubtitle(), onPickSubtitle = ::pickSubtitle,
            translating = YtSession.translating, onTranslate = { YtSession.translateCaptions(it) },
            onSpeed = { YtSession.speed = it; player.setPlaybackSpeed(it) },
            onQuality = { h ->
                val b = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                if (h > 0) player.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }?.let { g ->
                    (0 until g.length).firstOrNull { g.getTrackFormat(it).height == h }?.let { b.setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, it)) }
                }
                player.trackSelectionParameters = b.build()
            },
            onExit = { full = false })
        return
    }

    // Up next, with the rows YouTube sorts it into ("From this channel"…).
    val rows = remember(meta) {
        meta?.suggestions.orEmpty().map { g -> g.title.orEmpty().trim() to g.mediaItems.orEmpty().map(Yt::item).filter { it.isVideo && !it.shorts }.distinctBy { it.videoId } }.filter { it.second.isNotEmpty() }
    }
    val next = remember(rows) { rows.flatMap { it.second }.distinctBy { it.videoId } }
    // They usually come without names: filters made from the videos then.
    val groups = remember(rows) {
        if (rows.count { it.first.isNotBlank() } >= 2) rows
        else io.github.sherazi5110.cloudstream.yt.UpNextFilters.of(next.map { io.github.sherazi5110.cloudstream.yt.UpNextFilters.Video(it.channelId, it.subtitle, it.live, it.watched) },
            meta?.author, meta?.channelId).map { (name, places) -> name to places.map(next::get) }
    }
    YtWatchLayout(wide, Modifier.ytMediaKeys(player), stage, { Details(item, meta, scope) }, YtSide(meta != null, YtSession.metaFailed, meta?.commentsKey != null, meta?.commentsCount,
        meta?.newestCommentsKey != null, groups, next), comments, showComments, { showComments = it }) { Nav.replace(Screen.YtWatch(it)) }
}

/** What the watch page shows beside or under the video: Up next (all of it, and by YouTube's rows) and whether there are comments. */
internal class YtSide(val loaded: Boolean, val failed: Boolean, val hasComments: Boolean, val commentCount: String?, val canSort: Boolean,
                      val groups: List<Pair<String, List<Yt.Item>>>, val next: List<Yt.Item>)

/** A video's comments: the ones read so far, their replies, and the order (Top or Newest). */
internal class YtComments {
    val list = mutableStateListOf<CommentItem>()
    var more by mutableStateOf<String?>(null)
    var newest by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    /** Replies by the comment's own key: empty while they load; not there when closed. */
    val replies = androidx.compose.runtime.mutableStateMapOf<String, List<CommentItem>>()
    /** The next part of a long thread of replies, by the comment's own key. */
    val moreReplies = androidx.compose.runtime.mutableStateMapOf<String, String>()
    /** The next comments didn't come: a button asks again. */
    var failed by mutableStateOf(false)
        private set
    /** Bumped by a change of order: an answer for the old order is dropped. */
    private var turn = 0

    fun sort(newestFirst: Boolean) {
        if (newestFirst == newest) return
        turn++; list.clear(); replies.clear(); moreReplies.clear(); more = null; loading = false; failed = false; newest = newestFirst
    }

    // The lists change only on the main thread, whoever asks: written from another one while the page was drawing, a
    // thread's answers didn't show.
    private suspend fun onMain(block: suspend () -> Unit) = withContext(Dispatchers.Main.immediate) { block() }

    suspend fun load(key: String) = onMain { comments(key) }
    private suspend fun comments(key: String) {
        val mine = turn
        loading = true; failed = false
        val g = read(key)
        if (mine != turn) return
        loading = false
        // No answer: what's there stays, and so does the way to the next ones.
        if (g == null && list.isNotEmpty()) { failed = true; return }
        // Not isEmpty: the engine calls every comment without replies that, so they never showed.
        val seen = list.mapNotNull { it.id }.toHashSet()
        list += g?.comments.orEmpty().filterNotNull().filter { (!it.message.isNullOrBlank() || it.imageUrl != null) && (it.id == null || seen.add(it.id!!)) }
        more = g?.nextCommentsKey?.takeIf { it != key }
    }

    /** The next comments, when the end of the list comes near. */
    suspend fun loadMore() { val key = more; if (key != null && !loading) load(key) }

    suspend fun toggleReplies(c: CommentItem) = onMain { toggle(c) }
    private suspend fun toggle(c: CommentItem) {
        val key = c.nestedCommentsKey ?: return
        if (replies.remove(key) != null) { moreReplies.remove(key); return }
        replies[key] = emptyList()
        val g = read(key)
        val found = texts(g, c)
        if (key !in replies) return
        if (found.isEmpty()) { replies.remove(key); App.toast("YouTube didn't send the replies") }
        else { replies[key] = found; g?.nextCommentsKey?.let { moreReplies[key] = it } }
    }

    /** The rest of a long thread, a part at a time. */
    suspend fun loadMoreReplies(c: CommentItem) = onMain { rest(c) }
    private suspend fun rest(c: CommentItem) {
        val key = c.nestedCommentsKey ?: return
        val next = moreReplies.remove(key) ?: return
        val g = read(next)
        val have = replies[key] ?: return
        if (g == null) { moreReplies[key] = next; App.toast("YouTube didn't send the replies"); return }
        val seen = have.mapNotNull { it.id }.toHashSet()
        replies[key] = have + texts(g, c).filter { it.id == null || it.id !in seen }
        g.nextCommentsKey?.takeIf { it != next }?.let { moreReplies[key] = it }
    }

    private fun texts(g: com.liskovsoft.mediaserviceinterfaces.data.CommentGroup?, of: CommentItem) =
        g?.comments.orEmpty().filterNotNull().filter { (!it.message.isNullOrBlank() || it.imageUrl != null) && it.id != of.id }

    private suspend fun read(key: String) = withContext(Dispatchers.IO) { runCatching { ask(key) }.getOrNull() }

    /** Where comments come from (tests put their own here). */
    internal var ask: suspend (String) -> com.liskovsoft.mediaserviceinterfaces.data.CommentGroup? = { Yt.service.commentsService.getCommentsObserve(it).awaitFirstOrNull() }
}

/**
 * The page around the video, as in YouTube's own tablet app. Up next is beside the video (under it on phones), with
 * YouTube's rows as filters. With the comments open they take that place, and Up next moves under the title as a row
 * that scrolls sideways.
 */
@Composable
internal fun YtWatchLayout(wide: Boolean, keys: Modifier, stage: @Composable (Modifier) -> Unit, details: @Composable () -> Unit, side: YtSide, comments: YtComments,
                           open: Boolean, onOpen: (Boolean) -> Unit, onPlay: (Yt.Item) -> Unit) {
    val scope = rememberCoroutineScope()
    val named = side.groups.filter { it.first.isNotBlank() }.distinctBy { it.first }
    var only by remember(side.groups) { mutableStateOf<String?>(null) }
    val shown = named.firstOrNull { it.first == only }?.second ?: side.next
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // The next comments load by themselves when the end comes near (a remote had to find a button for them).
    if (open) LaunchedEffect(listState, comments) {
        androidx.compose.runtime.snapshotFlow { listState.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 6 } to comments.more }
            // A moment later: right after a part arrives the list still says it's at its old end.
            .collectLatest { (near, more) -> if (near && more != null && comments.list.isNotEmpty() && !comments.failed) { delay(80); scope.launch { comments.loadMore() } } }
    }
    val first = remember(comments) { androidx.compose.ui.focus.FocusRequester() }
    val commentRows: LazyListScope.() -> Unit = {
        if (comments.list.isEmpty()) item(key = "nc") {
            Text(when {
                side.loaded && !side.hasComments -> "Comments are off for this video."
                comments.loading || !side.loaded -> "Loading comments…"
                else -> "YouTube didn't send any comments."
            }, color = Palette.muted, modifier = Modifier.padding(16.dp))
        }
        comments.list.forEachIndexed { i, c ->
            item(key = "c$i") { CommentRow(c, repliesOpen = c.nestedCommentsKey?.let { it in comments.replies } == true, focus = first.takeIf { i == 0 }) { scope.launch { comments.toggleReplies(c) } } }
            c.nestedCommentsKey?.let { comments.replies[it] }?.let { list ->
                if (list.isEmpty()) item(key = "r$i") { Box(Modifier.padding(start = 52.dp, bottom = 8.dp)) { Spinner(Modifier.size(22.dp)) } }
                list.forEachIndexed { n, r -> item(key = "r$i-$n") { CommentRow(r, reply = true) } }
                if (c.nestedCommentsKey in comments.moreReplies) item(key = "m$i") {
                    Chip("More replies", false, compact = true, modifier = Modifier.padding(start = 52.dp, bottom = 8.dp)) { scope.launch { comments.loadMoreReplies(c) } }
                }
            }
        }
        if (comments.more != null && comments.list.isNotEmpty()) item(key = "more") {
            if (comments.failed) Chip("More comments", false, compact = true, modifier = Modifier.padding(8.dp)) { scope.launch { comments.loadMore() } }
            else Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { Spinner(Modifier.size(22.dp)) }
        }
    }
    val nextList: LazyListScope.() -> Unit = {
        if (!side.loaded) item(key = "wait") {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                if (side.failed) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("YouTube didn't send Up next", color = Palette.muted)
                    PillButton("Retry", null, primary = false, compact = true, modifier = Modifier.padding(top = 8.dp)) { YtSession.retryMeta() }
                } else Spinner()
            }
        }
        shown.forEach { v -> item(key = "n" + v.videoId) { if (wide) VideoCard(v, tall = false) { onPlay(v) } else NextRow(v) { onPlay(v) } } }
    }
    val header: @Composable () -> Unit = { CommentsHeader(side, comments, first) { onOpen(false) } }
    val filters: @Composable () -> Unit = { NextFilters(named.map { it.first }, only) { only = it } }

    if (wide) Row(Modifier.fillMaxSize().then(keys).topSafe().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "stage") { stage(Modifier.fillMaxWidth()) }
            item(key = "details") { details() }
            if (open) item(key = "nextrow") { NextShelf(shown, only, 236.dp, filters, onPlay) }
            else if (side.hasComments) item(key = "preview") { CommentPreview(comments.list.firstOrNull(), side.commentCount) { onOpen(true) } }
        }
        // The panel gets a third of a big tablet's width, as YouTube's does.
        val third = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * 0.33f).dp
        Glass(Modifier.width(if (isTv) 380.dp else third.coerceIn(340.dp, 520.dp)).fillMaxHeight()) {
            if (open) header() else filters()
            androidx.compose.runtime.key(open, only) {
                if (open) LazyColumn(Modifier.padding(top = 10.dp).fillMaxSize().readThrough(listState), state = listState, verticalArrangement = Arrangement.spacedBy(4.dp), content = commentRows)
                else LazyColumn(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = nextList)
            }
        }
    } else LazyColumn(Modifier.fillMaxSize().then(keys).topSafe().then(if (open) Modifier.readThrough(listState) else Modifier), state = listState, contentPadding = PaddingValues(12.dp, 8.dp, 12.dp, 100.dp + LocalBottomInset.current),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "stage") { stage(Modifier.fillMaxWidth()) }
        item(key = "details") { details() }
        // Phones: the row stays above the comments, which go on and on.
        if (open) {
            item(key = "nextrow") { NextShelf(shown, only, 190.dp, filters, onPlay) }
            item(key = "comments") { header() }
            commentRows()
        } else {
            if (side.hasComments) item(key = "comments") { CommentPreview(comments.list.firstOrNull(), side.commentCount) { onOpen(true) } }
            item(key = "filters") { filters() }
            nextList()
        }
    }
}

/** "Up next" and YouTube's own rows ("From this channel"…) as filters. */
@Composable
private fun NextFilters(names: List<String>, only: String?, onPick: (String?) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Up next", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
        if (names.isNotEmpty()) androidx.compose.foundation.lazy.LazyRow(if (isWide) Modifier else Modifier.bleed(12.dp), contentPadding = PaddingValues(horizontal = if (isWide) 4.dp else 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item(key = "all") { Chip("All", only == null, compact = true) { onPick(null) } }
            names.forEach { n -> item(key = "g$n") { Chip(n, only == n, compact = true) { onPick(n) } } }
        }
    }
}

/** Up next as a row that scrolls sideways (while the comments are open). */
@Composable
private fun NextShelf(shown: List<Yt.Item>, only: String?, cardWidth: androidx.compose.ui.unit.Dp, filters: @Composable () -> Unit, onPlay: (Yt.Item) -> Unit) {
    if (shown.isEmpty()) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        filters()
        androidx.compose.runtime.key(only) {
            androidx.compose.foundation.lazy.LazyRow(if (isWide) Modifier else Modifier.bleed(12.dp), contentPadding = PaddingValues(horizontal = if (isWide) 4.dp else 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                shown.forEach { v -> item(key = v.videoId) { VideoCard(v, tall = false, Modifier.width(cardWidth)) { onPlay(v) } } }
            }
        }
    }
}

/** "Comments 26K", Top or Newest, and ✕ (Up next goes back to its place). */
@Composable
private fun CommentsHeader(side: YtSide, comments: YtComments, first: androidx.compose.ui.focus.FocusRequester, onClose: () -> Unit) {
    // A remote opened them: the selection goes to the first comment, or waits on ✕ until they're there.
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    var waiting by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf(false) }
    if (isTv) LaunchedEffect(comments.list.isNotEmpty()) {
        if (comments.list.isEmpty()) { if (!asked) { asked = true; focus.took() }; return@LaunchedEffect }
        // Another order was chosen, or the remote moved on meanwhile: it stays where it is.
        if (asked && !waiting) return@LaunchedEffect
        asked = true
        repeat(15) { if (first.took()) return@LaunchedEffect; delay(60) }
        focus.took()
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Comments", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        side.commentCount?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.muted, maxLines = 1) }
        Spacer(Modifier.weight(1f))
        // Beside "Comments" and ✕ a small phone has room for one chip: the order now, a tap changes it.
        if (side.canSort && smallPhone) Chip(if (comments.newest) "Newest" else "Top", false, icon = androidx.compose.material.icons.Icons.Filled.SwapVert, compact = true) { comments.sort(!comments.newest) }
        else if (side.canSort) {
            Chip("Top", !comments.newest, compact = true) { comments.sort(false) }
            Chip("Newest", comments.newest, compact = true) { comments.sort(true) }
        }
        Box(Modifier.focusRequester(focus).onFocusChanged { waiting = it.hasFocus }) { IconAction(androidx.compose.material.icons.Icons.Filled.Close, "Close comments") { onClose() } }
    }
}

@Composable
private fun Glass(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(modifier.background(Palette.pane(0.72f), shape).border(1.dp, Color.White.copy(alpha = 0.11f), shape).padding(12.dp), content = content)
}

private fun time(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0); val h = s / 3600; val m = s % 3600 / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

@Composable
private fun VideoStage(
    modifier: Modifier, player: ExoPlayer, item: Yt.Item, meta: MediaItemMetadata?, full: Boolean, playing: Boolean, position: Long, duration: Long,
    speed: Float, audioOnly: Boolean, captions: Boolean, hasCaptions: Boolean, height: Int, error: String?,
    onPlay: () -> Unit, onSeek: (Long) -> Unit, onSpeed: (Float) -> Unit, onAudio: () -> Unit, onCaptions: () -> Unit,
    onQuality: (Int) -> Unit, onPip: () -> Unit, onFull: () -> Unit,
) {
    val shape = RoundedCornerShape(if (full) 0.dp else 20.dp)
    var showControls by remember { mutableStateOf(true) }
    LaunchedEffect(showControls, playing, full) { if (full && showControls && playing) { delay(4000); showControls = false } }
    Column(modifier.then(if (full) Modifier else Modifier.background(Palette.pane(0.72f), shape).border(1.dp, Color.White.copy(alpha = 0.11f), shape))
        .padding(if (full) 0.dp else 12.dp)) {
        Box((if (full) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth().aspectRatio(16f / 9f)).clip(RoundedCornerShape(if (full) 0.dp else 14.dp))
            .background(Color.Black)) {
            AndroidView({ c -> PlayerView(c).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; this.player = player } },
                Modifier.fillMaxSize(), onRelease = { it.player = null })
            // Tap: controls. Double-tap left or right: 10 s back or forward (no longer full screen; the Full screen
            // button does that). Brightness and volume swipes only in full screen, so swiping here still scrolls the page.
            Gestures(locked = false, onTap = { showControls = !showControls }, onSeek = { onSeek((player.currentPosition + it).coerceAtLeast(0)) },
                onPinch = {}, swipes = full)
            if (audioOnly) Box(Modifier.fillMaxSize()) {
                NetImage(item.thumbnail, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
                Text("Audio mode: no picture, less data", color = Color.White, modifier = Modifier.align(Alignment.Center))
            }
            if (height > 0) Text(if (height >= 2160) "${height}p 4K" else "${height}p", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold,
                color = Color(0xFFFF8888), modifier = Modifier.align(Alignment.TopStart).padding(start = if (full || isTv) 10.dp else 106.dp, top = if (full || isTv) 10.dp else 15.dp).background(Palette.accent.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                    .border(1.dp, Palette.accent.copy(alpha = 0.5f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
            if (item.live || meta?.isLive == true) Text("● LIVE", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).background(Palette.live, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
            // Back to the videos without the Back gesture; this one carries on in the small player (a TV's remote has Back).
            if (!full && !isTv) Row(Modifier.align(Alignment.TopStart).padding(8.dp).card(RoundedCornerShape(50)) { Nav.back() }.background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(50))
                .heightIn(min = 40.dp).padding(start = 8.dp, end = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.KeyboardArrowDown, null, tint = Color.White, modifier = Modifier.size(22.dp))
                Text("Hide", style = MaterialTheme.typography.labelLarge, color = Color.White, modifier = Modifier.padding(start = 3.dp))
            }
            if (!playing) error?.let { YtErrorBox(it, Modifier.align(Alignment.Center)) }
            // Only while loading: a live video has no length, and the circle used to spin over it the whole time.
            if (YtSession.loading && error == null) Spinner(Modifier.align(Alignment.Center))
        }
        if (!full || showControls) Column(if (full) Modifier.background(Color.Black.copy(alpha = 0.7f)).padding(12.dp) else Modifier.padding(top = 10.dp)) {
            // The timeline: tap or drag to move.
            YtSeekBar(position, duration, Modifier.fillMaxWidth(), height = 4) { onSeek(it) }
            // Phones: the buttons get their own line under Play and the time (they ran off the edge).
            val narrow = !(isWide || isTv)
            val chips: @Composable () -> Unit = {
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            Chip("Quality", false, compact = true) { menu = true }
                            DropdownMenu(menu, { menu = false }) {
                                val heights = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                                    .flatMap { g -> (0 until g.length).map { g.getTrackFormat(it).height } }.filter { it > 0 }.distinct().sortedDescending()
                                DropdownMenuItem(text = { Text("Auto") }, onClick = { menu = false; onQuality(0) })
                                heights.forEach { h -> DropdownMenuItem(text = { Text("${h}p") }, onClick = { menu = false; onQuality(h) }) }
                            }
                        }
                    }
                    item { Chip("${if (speed % 1f == 0f) speed.toInt().toString() + ".0" else speed.toString()}x", false, compact = true) {
                        val list = listOf(1f, 1.25f, 1.5f, 2f, 0.75f); onSpeed(list[(list.indexOf(speed) + 1) % list.size])
                    } }
                    item { Chip("Audio mode", audioOnly, compact = true) { onAudio() } }
                    item {
                        // Videos with several audio languages (original, dubbed): pick one.
                        val langs = ytAudioLanguages(player)
                        if (langs.size > 1) {
                            var menu by remember { mutableStateOf(false) }
                            Box {
                                Chip("Audio language", false, compact = true) { menu = true }
                                DropdownMenu(menu, { menu = false }) {
                                    langs.forEach { (name, g) -> DropdownMenuItem(text = { Text((if (g.isSelected) "✓ " else "") + name) }, onClick = { menu = false; ytPickAudio(player, g) }) }
                                }
                            }
                        }
                    }
                    if (hasCaptions) item { Chip("CC", captions, compact = true) { onCaptions() } }
                    if (!isTv) item { Chip("PiP", false, compact = true) { onPip() } }
                    item { Chip(if (full) "Exit full screen" else "⛶ Full screen", false, compact = true) { onFull() } }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(if (playing) "Pause" else "Play", null, compact = true) { onPlay() }
                Text(if (duration <= 0L && (item.live || meta?.isLive == true)) "● LIVE" else "${time(position)} / ${time(duration)}", style = MaterialTheme.typography.labelMedium, color = Palette.text.copy(alpha = 0.8f))
                if (!narrow) { Spacer(Modifier.weight(1f)); chips() }
            }
            if (narrow) Box(Modifier.padding(top = 8.dp)) { chips() }
        }
    }
}

@Composable
private fun Details(item: Yt.Item, meta: MediaItemMetadata?, scope: kotlinx.coroutines.CoroutineScope) {
    var subscribed by remember(meta) { mutableStateOf(meta?.isSubscribed == true) }
    var liked by remember(meta) { mutableStateOf(meta?.likeStatus == 1) }
    Glass(Modifier.fillMaxWidth()) {
        Text(meta?.title ?: item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text(listOfNotNull(meta?.viewCount, meta?.publishedDate).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { item.subtitle },
            style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(top = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val author = meta?.author ?: item.subtitle.substringBefore('•').trim()
            // The picture and the name together open the channel's page.
            Row(Modifier.weight(1f, fill = false).card(RoundedCornerShape(50), focusScale = 1f) {
                val ch = meta?.channelId ?: item.channelId ?: run { App.toast("Still loading the channel; try again in a moment"); YtSession.retryMeta(); return@card }
                Nav.back()
                YtOpenChannel(item.copy(videoId = null, playlistId = null, channelId = ch, title = author, type = com.liskovsoft.mediaserviceinterfaces.data.MediaItem.TYPE_CHANNEL))
            }.padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(38.dp).clip(CircleShape).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
                    if (meta?.authorImageUrl != null) NetImage(meta.authorImageUrl, Modifier.fillMaxSize())
                    else Text(author.take(2).uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f, fill = false)) {
                    Text(author, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    meta?.subscriberCount?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1) }
                }
            }
            Text(if (subscribed) "Subscribed" else "Subscribe", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                color = if (subscribed) Palette.text else Color.Black, modifier = Modifier.card(RoundedCornerShape(50)) {
                    // The channel from the video's details, or from where the video was found when those didn't come.
                    val ch = meta?.channelId ?: item.channelId ?: run { App.toast("Still loading the channel; try again in a moment"); YtSession.retryMeta(); return@card }
                    if (!Yt.signedIn) { App.toast("Sign in to YouTube (YouTube tab → account) to subscribe"); return@card }
                    subscribed = !subscribed
                    scope.launch(Dispatchers.IO) { runCatching { if (subscribed) Yt.service.mediaItemService.subscribe(ch) else Yt.service.mediaItemService.unsubscribe(ch) } }
                }.background(if (subscribed) Color.White.copy(alpha = 0.12f) else Color.White, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp))
        }
        androidx.compose.foundation.lazy.LazyRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Chip(listOfNotNull(if (liked) "Liked" else "Like", meta?.likeCount?.takeIf { it.isNotBlank() }).joinToString(" • "), liked, compact = true) {
                    if (!Yt.signedIn) { App.toast("Sign in to YouTube to like videos"); return@Chip }
                    liked = !liked
                    scope.launch(Dispatchers.IO) { runCatching { if (liked) Yt.service.mediaItemService.setLike(item.raw) else Yt.service.mediaItemService.removeLike(item.raw) } }
                }
            }
            item {
                Chip("Share", false, compact = true) {
                    runCatching { App.context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://youtu.be/${item.videoId}"), "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
            item {
                Chip("Save", false, compact = true) {
                    if (!Yt.signedIn) { App.toast("Sign in to YouTube to save to Watch later"); return@Chip }
                    scope.launch(Dispatchers.IO) {
                        val ok = runCatching { Yt.service.mediaItemService.addToPlaylistObserve("WL", item.videoId).awaitFirstOrNull() }.isSuccess
                        App.toast(if (ok) "Saved to Watch later" else "Couldn't save")
                    }
                }
            }
        }
        meta?.description?.takeIf { it.isNotBlank() }?.let { d ->
            var open by remember { mutableStateOf(false) }
            Text(d, style = MaterialTheme.typography.bodySmall, color = Palette.text.copy(alpha = 0.75f), maxLines = if (open) 40 else 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp).card(RoundedCornerShape(8.dp)) { open = !open })
        }
    }
}

/** The comments' card under the title: how many, and the first one. Opens them beside the video. */
@Composable
private fun CommentPreview(first: CommentItem?, count: String?, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().card(shape, focusScale = 1.01f) { onOpen() }.background(Palette.pane(0.72f), shape)
        .border(1.dp, Color.White.copy(alpha = 0.11f), shape).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Comments", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            count?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.muted) }
            Spacer(Modifier.weight(1f))
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight, "Open the comments", tint = Palette.muted, modifier = Modifier.size(20.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            first?.let { CommentAvatar(it, 28.dp) }
            Text(first?.message ?: "Loading…", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The writer's picture, over their first letter while it loads (or when there's none). */
@Composable
private fun CommentAvatar(c: CommentItem, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
        Text(c.authorName.orEmpty().removePrefix("@").take(1).uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        c.authorPhoto?.let { NetImage(it, Modifier.fillMaxSize()) }
    }
}

@Composable
private fun NextRow(v: Yt.Item, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().card(RoundedCornerShape(14.dp), focusScale = 1.02f) { onClick() }.background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(14.dp))
        .padding(8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.width(128.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))) {
            NetImage(v.thumbnail, Modifier.fillMaxSize())
            if (v.durationMs > 0) Text(time(v.durationMs).removePrefix("00:").let { if (it.length == 2) "0:$it" else it }, style = MaterialTheme.typography.labelSmall,
                color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(v.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(v.subtitle, style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** "4 replies" however YouTube worded it ("View 4 replies", "4"). */
internal fun repliesLabel(label: String?): String? {
    val n = label?.let { Regex("\\d[\\d.,]*\\s?[KMB]?").find(it)?.value?.trim() } ?: return null
    return if (n == "1") "1 reply" else "$n replies"
}

/**
 * One comment. A tap (or OK) opens it: all of a long text, and its replies under it; once more closes them. "4 replies"
 * is a button of its own too.
 */
@Composable
private fun CommentRow(c: CommentItem, reply: Boolean = false, repliesOpen: Boolean = false, focus: androidx.compose.ui.focus.FocusRequester? = null, onReplies: () -> Unit = {}) {
    var whole by remember(c) { mutableStateOf(false) }
    var cut by remember(c) { mutableStateOf(false) }
    // YouTube doesn't always say how many there are.
    val replies = if (reply || c.nestedCommentsKey == null) null else repliesLabel(c.replyCount) ?: "Replies"
    val picture = if (reply) 24.dp else 34.dp
    fun press() {
        if (cut && !whole) { whole = true; if (replies != null && !repliesOpen) onReplies() }
        else if (replies != null) { if (repliesOpen) whole = false; onReplies() }
        else whole = !whole
    }
    Column(Modifier.fillMaxWidth().padding(start = if (reply) 42.dp else 0.dp)) {
        Row(Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier).card(RoundedCornerShape(12.dp), focusScale = 1f) { press() }.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CommentAvatar(c, picture)
            Column(Modifier.weight(1f)) {
                c.pinnedLabel?.let { Text("📌 $it", style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1) }
                Text(listOfNotNull(c.authorName, c.publishedDate).joinToString(" • "), style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!c.message.isNullOrBlank()) Text(c.message.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = Palette.text, modifier = Modifier.padding(top = 2.dp),
                    maxLines = if (whole) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!whole) cut = it.hasVisualOverflow })
                if (cut) Text(if (whole) "Show less" else "Read more", style = MaterialTheme.typography.labelMedium, color = Palette.muted, fontWeight = FontWeight.Bold)
                c.imageUrl?.let { NetImage(it, Modifier.padding(top = 6.dp).width(160.dp).aspectRatio(c.imageAspectRatio.takeIf { r -> r > 0.2f } ?: 1f).clip(RoundedCornerShape(10.dp))) }
                c.likeCount?.takeIf { it.isNotBlank() }?.let { Text("👍 $it", style = MaterialTheme.typography.labelMedium, color = Palette.muted, modifier = Modifier.padding(top = 4.dp)) }
            }
        }
        if (replies != null) Text(if (repliesOpen) "Hide replies" else "$replies ›", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Palette.accentText,
            modifier = Modifier.padding(start = picture + 10.dp).card(RoundedCornerShape(8.dp), focusScale = 1.03f) { onReplies() }.padding(horizontal = 6.dp, vertical = 5.dp))
    }
}

/** "Couldn't play" over the video, with Retry: fresh links from where it stopped (the page's Up next and comments stay). */
@Composable
internal fun YtErrorBox(message: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(24.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(14.dp)).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        val activity = LocalContext.current.findActivity()
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Retry", androidx.compose.material.icons.Icons.Filled.Refresh, compact = true) { YtSession.retry() }
            // "Report a glitch" with this screen and what the player did (streams, errors, the server's answers).
            PillButton("Report", null, primary = false, compact = true) { io.github.sherazi5110.cloudstream.GlitchReport.start(activity) }
        }
    }
}
