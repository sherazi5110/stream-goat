package io.github.sherazi5110.cloudstream.ui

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.rx3.awaitFirstOrNull
import kotlinx.coroutines.withContext

/**
 * A YouTube video's watch page, as in the player design: the video in a glass stage (Play, time, Quality, Speed, Audio
 * mode, captions, PiP, full screen), the title and channel (Subscribe, Like, Share, Save), the first comment, and Up next
 * / Comments beside it (below it on phones). Turning a phone sideways or ⛶ fills the screen.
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
    DisposableEffect(Unit) { onDispose { if (isTv && Nav.top !is Screen.YtWatch) YtSession.close() } }
    val player = YtSession.player
    val meta = YtSession.meta
    val error = YtSession.error
    val subtitles = YtSession.subtitles
    val subChoice = YtSession.subChoice
    val captions = subChoice != null
    val playing = YtSession.playing; val position = YtSession.position; val duration = YtSession.duration
    val speed = YtSession.speed; val audioOnly = YtSession.audioOnly; val height = YtSession.height; val width = YtSession.width
    var full by remember { mutableStateOf(false) }
    var sideComments by remember { mutableStateOf(false) }
    val comments = remember(id) { mutableStateListOf<CommentItem>() }
    var nextComments by remember(id) { mutableStateOf<String?>(null) }
    LaunchedEffect(id, meta?.commentsKey) {
        if (comments.isEmpty()) meta?.commentsKey?.let { key -> loadComments(key, comments) { nextComments = it } }
    }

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
            ctl?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            ctl?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (phoneSized) activity?.requestedOrientation = if (tallVideo) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        onDispose {
            if (full) {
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

    val side: LazyListScope.() -> Unit = {
        item(key = "tabs") { SideTabs(sideComments, meta) { sideComments = it } }
        if (!sideComments) {
            val next = meta?.suggestions.orEmpty().flatMap { it.mediaItems.orEmpty() }.map(Yt::item).filter { it.isVideo && !it.shorts }.distinctBy { it.videoId }
            if (meta == null) item(key = "wait") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    if (YtSession.metaFailed) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("YouTube didn't send Up next", color = Palette.muted)
                        PillButton("Retry", null, primary = false, compact = true, modifier = Modifier.padding(top = 8.dp)) { YtSession.retryMeta() }
                    } else Spinner()
                }
            }
            next.forEach { v -> item(key = "n" + v.videoId) { NextRow(v) { Nav.replace(Screen.YtWatch(v)) } } }
        } else {
            if (comments.isEmpty()) item(key = "nc") {
                Text(if (meta?.commentsKey == null) "Comments are off for this video." else "Loading comments…", color = Palette.muted, modifier = Modifier.padding(16.dp))
            }
            comments.forEachIndexed { i, c -> item(key = "c$i") { CommentRow(c) } }
            nextComments?.let { key -> item(key = "more") {
                Chip("More comments", false, compact = true, modifier = Modifier.padding(8.dp)) {
                    nextComments = null; scope.launch { loadComments(key, comments) { nextComments = it } }
                }
            } }
        }
    }

    if (wide) Row(Modifier.fillMaxSize().ytMediaKeys(player).statusBarsPadding().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { stage(Modifier.fillMaxWidth()) }
            item { Details(item, meta, scope) }
            item { CommentPreview(comments.firstOrNull(), meta) { sideComments = true } }
        }
        Glass(Modifier.width(if (isTv) 400.dp else 360.dp).fillMaxHeight()) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), content = side)
        }
    } else LazyColumn(Modifier.fillMaxSize().ytMediaKeys(player).statusBarsPadding(), contentPadding = PaddingValues(12.dp, 8.dp, 12.dp, 100.dp + LocalBottomInset.current),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { stage(Modifier.fillMaxWidth()) }
        item { Details(item, meta, scope) }
        side()
    }
}

private suspend fun loadComments(key: String, into: MutableList<CommentItem>, next: (String?) -> Unit) {
    val g = withContext(Dispatchers.IO) { runCatching { Yt.service.commentsService.getCommentsObserve(key).awaitFirstOrNull() }.getOrNull() } ?: return
    into += g.comments.orEmpty().filter { !it.isEmpty }
    next(g.nextCommentsKey)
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
                color = Color(0xFFFF8888), modifier = Modifier.align(Alignment.TopStart).padding(10.dp).background(Palette.accent.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                    .border(1.dp, Palette.accent.copy(alpha = 0.5f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
            if (item.live || meta?.isLive == true) Text("● LIVE", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).background(Palette.live, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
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
            Box(Modifier.size(38.dp).clip(CircleShape).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
                if (meta?.authorImageUrl != null) NetImage(meta.authorImageUrl, Modifier.fillMaxSize())
                else Text(author.take(2).uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f, fill = false)) {
                Text(author, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.card(RoundedCornerShape(6.dp)) {
                        meta?.channelId?.let { ch -> Nav.back(); YtOpenChannel(item.copy(videoId = null, playlistId = null, channelId = ch, title = author,
                            type = com.liskovsoft.mediaserviceinterfaces.data.MediaItem.TYPE_CHANNEL)) }
                    })
                meta?.subscriberCount?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1) }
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

@Composable
private fun CommentPreview(first: CommentItem?, meta: MediaItemMetadata?, onOpen: () -> Unit) {
    if (meta?.commentsKey == null) return
    Row(Modifier.fillMaxWidth().card(RoundedCornerShape(16.dp)) { onOpen() }.background(Palette.pane(0.72f), RoundedCornerShape(16.dp))
        .border(1.dp, Color.White.copy(alpha = 0.11f), RoundedCornerShape(16.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Comments", style = MaterialTheme.typography.labelMedium, color = Palette.muted)
            Text(first?.let { "${it.authorName}: ${it.message}" } ?: "Loading…", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("Open", style = MaterialTheme.typography.labelLarge, color = Palette.accent, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun SideTabs(comments: Boolean, meta: MediaItemMetadata?, onPick: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp)).padding(4.dp)) {
        listOf(false to "Up next", true to "Comments").forEach { (c, label) ->
            val on = comments == c
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = if (on) Palette.text else Palette.muted,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f).card(RoundedCornerShape(10.dp)) { onPick(c) }
                    .background(if (on) Color.White.copy(alpha = 0.12f) else Color.Transparent, RoundedCornerShape(10.dp)).padding(vertical = 9.dp))
        }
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

@Composable
private fun CommentRow(c: CommentItem) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(Palette.surfaceHigh)) { c.authorPhoto?.let { NetImage(it, Modifier.fillMaxSize()) } }
        Column(Modifier.weight(1f)) {
            Text(listOfNotNull(c.authorName, c.publishedDate).joinToString(" • "), style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1)
            Text(c.message.orEmpty(), style = MaterialTheme.typography.bodySmall)
            val extra = listOfNotNull(c.likeCount?.takeIf { it.isNotBlank() }?.let { "👍 $it" }, c.replyCount?.takeIf { it.isNotBlank() }?.let { "$it replies" })
            if (extra.isNotEmpty()) Text(extra.joinToString("   "), style = MaterialTheme.typography.labelSmall, color = Palette.muted, modifier = Modifier.padding(top = 2.dp))
        }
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
