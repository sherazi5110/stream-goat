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
    var meta by remember(id) { mutableStateOf<MediaItemMetadata?>(null) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var full by remember { mutableStateOf(false) }
    var sideComments by remember { mutableStateOf(false) }
    val comments = remember(id) { mutableStateListOf<CommentItem>() }
    var nextComments by remember(id) { mutableStateOf<String?>(null) }
    var subtitles by remember(id) { mutableStateOf<List<SubtitleFile>>(emptyList()) }
    // Every stream for the video, tried in turn when one doesn't play (then NewPipe's).
    val links = remember(id) { mutableStateListOf<ExtractorLink>() }
    var linkIndex by remember(id) { mutableStateOf(0) }
    var triedBackup by remember(id) { mutableStateOf(false) }

    val player = remember {
        val http = DefaultHttpDataSource.Factory().setUserAgent(YouTubeApi.MEDIA_USER_AGENT).setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(ctx).setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx, http))).build()
            .apply { playWhenReady = true }
    }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }
    var audioOnly by remember { mutableStateOf(false) }
    // Captions load only when turned on, one track at a time: a refused caption file used to stop the whole video.
    var subChoice by remember(id) { mutableStateOf<Int?>(null) }
    val captions = subChoice != null
    var height by remember { mutableStateOf(0) }
    var width by remember { mutableStateOf(0) }

    DisposableEffect(Unit) {
        io.github.sherazi5110.cloudstream.Music.pauseForVideo()
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) { height = videoSize.height; width = videoSize.width }
            override fun onPlaybackStateChanged(state: Int) {
                // The end: the next video, like YouTube's autoplay.
                if (state == Player.STATE_ENDED) (meta?.nextVideo?.let(Yt::item) ?: meta?.suggestions?.firstOrNull()?.mediaItems?.firstOrNull()?.let(Yt::item))
                    ?.takeIf { it.isVideo && !it.shorts }?.let { Nav.replace(Screen.YtWatch(it)) }
            }
            override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                val at = player.currentPosition
                if (subChoice != null) {
                    // The captions failed, not the video: carry on without them.
                    subChoice = null
                    startLink(player, links[linkIndex], emptyList(), at)
                    App.toast("Captions aren't available for this video")
                    return
                }
                if (linkIndex + 1 < links.size) { linkIndex++; startLink(player, links[linkIndex], emptyList(), at); return }
                if (!triedBackup) {
                    triedBackup = true
                    scope.launch {
                        val more = runCatching { YouTubeApi.fallbackLinks(id) }.getOrDefault(emptyList())
                        if (more.isEmpty()) { error = "Couldn't play: ${e.errorCodeName}"; return@launch }
                        links += more; linkIndex++; startLink(player, links[linkIndex], emptyList(), at)
                    }
                    return
                }
                error = "Couldn't play: ${e.errorCodeName}"
            }
        }
        player.addListener(l)
        onDispose {
            if (player.currentPosition > 0) Yt.savePosition(id, player.currentPosition / 1000f)
            player.removeListener(l); player.release()
        }
    }
    LaunchedEffect(Unit) { while (true) { position = player.currentPosition; duration = player.duration.coerceAtLeast(0); delay(500) } }

    // The stream (the same links the app's player uses) and the page's details.
    LaunchedEffect(id) {
        error = null
        launch {
            runCatching {
                val found = mutableListOf<ExtractorLink>(); val subs = mutableListOf<SubtitleFile>()
                YouTubeApi.loadLinks(YouTubeApi.data(item), false, { subs += it }, { found += it })
                subtitles = subs
                links.clear(); links += found; linkIndex = 0
                startLink(player, links.first(), emptyList(), 0)
            }.onFailure { error = it.message ?: "Couldn't play this video" }
        }
        launch {
            meta = withContext(Dispatchers.IO) { runCatching { Yt.service.mediaItemService.getMetadata(id) }.getOrNull() }
            meta?.commentsKey?.let { key -> loadComments(key, comments) { nextComments = it } }
        }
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

    fun defaultSubtitle(): Int? {
        if (subtitles.isEmpty()) return null
        val lang = java.util.Locale.getDefault().displayLanguage
        return subtitles.indexOfFirst { it.lang.contains(lang, true) }.takeIf { it >= 0 }
            ?: subtitles.indexOfFirst { it.lang.contains("English", true) }.takeIf { it >= 0 } ?: 0
    }
    fun pickSubtitle(choice: Int?) {
        if (links.isEmpty()) return
        subChoice = choice
        startLink(player, links[linkIndex], choice?.let { listOfNotNull(subtitles.getOrNull(it)) }.orEmpty(), player.currentPosition)
    }

    val stage: @Composable (Modifier) -> Unit = { m ->
        VideoStage(m, player, item, meta, full, playing, position, duration, speed, audioOnly, captions, subtitles.isNotEmpty(), height, error,
            onPlay = { if (player.isPlaying) player.pause() else player.play() },
            onSeek = { player.seekTo(it) },
            onSpeed = { speed = it; player.setPlaybackSpeed(it) },
            onAudio = {
                audioOnly = !audioOnly
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly).build()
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
            onSpeed = { speed = it; player.setPlaybackSpeed(it) },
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
            if (meta == null) item(key = "wait") { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { Spinner() } }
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

    if (wide) Row(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { stage(Modifier.fillMaxWidth()) }
            item { Details(item, meta, scope) }
            item { CommentPreview(comments.firstOrNull(), meta) { sideComments = true } }
        }
        Glass(Modifier.width(if (isTv) 400.dp else 360.dp).fillMaxHeight()) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), content = side)
        }
    } else LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(12.dp, 8.dp, 12.dp, 100.dp + LocalBottomInset.current),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { stage(Modifier.fillMaxWidth()) }
        item { Details(item, meta, scope) }
        side()
    }
}

/** Plays [link] in [player] (DASH, HLS or a file), with the video's captions off until asked for. */
private fun startLink(player: ExoPlayer, link: ExtractorLink, subs: List<SubtitleFile>, at: Long) {
    val mime = when (link.type) { ExtractorLinkType.DASH -> MimeTypes.APPLICATION_MPD; ExtractorLinkType.M3U8 -> MimeTypes.APPLICATION_M3U8; else -> null }
    val subConfigs = subs.mapIndexed { i, s ->
        // Marked as the one to show: without it the player loaded the captions and showed nothing.
        MediaItem.SubtitleConfiguration.Builder(android.net.Uri.parse(s.url)).setMimeType(MimeTypes.TEXT_VTT).setLabel(s.lang).setId("yt$i")
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED).build()
    }
    player.setMediaItem(MediaItem.Builder().setUri(link.url).apply { mime?.let(::setMimeType) }.setSubtitleConfigurations(subConfigs).build(), at)
    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subs.isEmpty())
        .setPreferredTextLanguage(null).build()
    player.prepare()
}

private suspend fun loadComments(key: String, into: MutableList<CommentItem>, next: (String?) -> Unit) {
    val g = withContext(Dispatchers.IO) { runCatching { Yt.service.commentsService.getCommentsObserve(key).awaitFirstOrNull() }.getOrNull() } ?: return
    into += g.comments.orEmpty().filter { !it.isEmpty }
    next(g.nextCommentsKey)
}

@Composable
private fun Glass(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(modifier.background(Palette.surface.copy(alpha = 0.72f), shape).border(1.dp, Color.White.copy(alpha = 0.11f), shape).padding(12.dp), content = content)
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
    Column(modifier.then(if (full) Modifier else Modifier.background(Palette.surface.copy(alpha = 0.72f), shape).border(1.dp, Color.White.copy(alpha = 0.11f), shape))
        .padding(if (full) 0.dp else 12.dp)) {
        Box((if (full) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth().aspectRatio(16f / 9f)).clip(RoundedCornerShape(if (full) 0.dp else 14.dp))
            .background(Color.Black).pointerInput(full) { detectTapGestures(onTap = { showControls = !showControls }, onDoubleTap = { onFull() }) }) {
            AndroidView({ c -> PlayerView(c).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; this.player = player } },
                Modifier.fillMaxSize())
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
            error?.let { Text(it, color = Color.White, modifier = Modifier.align(Alignment.Center).padding(24.dp)) }
            if (duration == 0L && error == null) Spinner(Modifier.align(Alignment.Center))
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
                Text("${time(position)} / ${time(duration)}", style = MaterialTheme.typography.labelMedium, color = Palette.text.copy(alpha = 0.8f))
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
                    val ch = meta?.channelId ?: return@card
                    if (!Yt.signedIn) { App.toast("Sign in to YouTube to subscribe"); return@card }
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
    Row(Modifier.fillMaxWidth().card(RoundedCornerShape(16.dp)) { onOpen() }.background(Palette.surface.copy(alpha = 0.72f), RoundedCornerShape(16.dp))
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
