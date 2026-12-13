package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sherazi5110.cloudstream.LiveTv
import io.github.sherazi5110.cloudstream.StreamProxy

/**
 * Live TV as a compact channel list (TVs and tablets; Settings → Live TV → Layout), like IPTV players: categories on
 * the left, channels in the middle (logo, name, what's on, number, ★), and on the right a preview with what's on now
 * and next. The first OK on a channel previews it in the panel; OK again plays it full screen.
 */
@Composable
internal fun LiveChannelList(
    shown: List<LiveTv.Channel>,
    filters: List<String>,
    counts: Map<String, Int>,
    filter: String,
    onFilter: (String) -> Unit,
    favourites: Set<String>,
    numberOf: (LiveTv.Channel) -> Int,
    now: Long,
    guideVersion: Int,
    toolbar: @Composable () -> Unit,
    onPlay: (LiveTv.Channel) -> Unit,
    onMenu: (LiveTv.Channel) -> Unit,
    onFavourite: (LiveTv.Channel) -> Unit = {},
) {
    // List (channels and a preview) or Guide (the time grid); kept in Settings → Live TV → Layout.
    var mode by remember { mutableStateOf(if (io.github.sherazi5110.cloudstream.Settings.liveLayout == "guide") "guide" else "list") }
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(800); RemoteHelp.firstTime() }
    var selected by remember { mutableStateOf<LiveTv.Channel?>(null) }
    var preview by remember { mutableStateOf<LiveTv.Channel?>(null) }
    val tv = isTv
    // The page already starts below the top bar: no second gap above the search row.
    Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp)) {
        toolbar()
        Row(Modifier.fillMaxSize().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // Categories, with how many channels each has
            Column(Modifier.width(220.dp).fillMaxHeight().background(Palette.surface, RoundedCornerShape(22.dp)).padding(10.dp)) {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).background(Palette.surfaceHigh, RoundedCornerShape(50)).padding(3.dp)) {
                    listOf("list" to "Channels", "guide" to "Guide").forEach { (m, label) ->
                        val on = mode == m
                        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1,
                            color = if (on) Palette.onAccent else Palette.text,
                            modifier = Modifier.weight(1f).card(RoundedCornerShape(50), focusScale = 1.02f) {
                                mode = m; io.github.sherazi5110.cloudstream.Settings.liveLayout = m
                            }.background(if (on) Palette.accent else Color.Transparent, RoundedCornerShape(50)).padding(vertical = 7.dp))
                    }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(filters, key = { "f|$it" }) { f ->
                        val on = f == filter
                        Row(Modifier.fillMaxWidth().card(RoundedCornerShape(12.dp), focusScale = 1.02f, onFocus = { onFilter(f) }) { onFilter(f) }
                            .background(if (on) Palette.accent else Color.Transparent, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(f, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (on) Palette.onAccent else Palette.text, modifier = Modifier.weight(1f))
                            counts[f]?.let { Text(it.toString(), style = MaterialTheme.typography.labelSmall, color = if (on) Palette.onAccent else Palette.muted) }
                        }
                    }
                }
            }
            if (mode == "guide") {
                LiveGuide(shown, favourites, numberOf, now, guideVersion, preview, onPreview = { preview = it; selected = it },
                    onPlay = onPlay, onMenu = onMenu, onFavourite = onFavourite, modifier = Modifier.weight(1f).fillMaxHeight())
                return@Row
            }
            // Channels: logo, name, what's on, ★ and number, close together like IPTV players
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (shown.isEmpty()) item(key = "none") {
                    Text("No channels here.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.padding(16.dp))
                }
                items(shown, key = { it.key }) { c ->
                    val onNow = remember(c.key, guideVersion, now / 60_000) { LiveTv.nowNext(c, now).first }
                    val previewing = preview?.key == c.key
                    Row(Modifier.fillMaxWidth().card(RoundedCornerShape(12.dp), focusScale = 1.01f, onFocus = { selected = c }, onLongClick = { onMenu(c) }) {
                            if (previewing) onPlay(c) else { preview = c; selected = c }
                        }.background(if (previewing) Palette.accent.copy(alpha = 0.16f) else Color.Transparent, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(3.dp).height(28.dp).background(if (previewing) Palette.accent else Color.Transparent, RoundedCornerShape(2.dp)))
                        Text(numberOf(c).toString(), style = MaterialTheme.typography.labelMedium, color = if (previewing) Palette.accent else Palette.muted,
                            textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(40.dp).padding(end = 10.dp))
                        ChannelLogo(c, 36.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(c.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (previewing) Palette.accent else Palette.text)
                            val sub = onNow?.title ?: c.groupLabel
                            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                        if (previewing) Text("▶", color = Palette.accent, modifier = Modifier.padding(horizontal = 6.dp))
                        if (c.key in favourites) Text("★", color = Palette.accent, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
            // Preview and what's on: as wide as the list, like IPTV players
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp)).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
                    val p = preview
                    if (p != null) LivePreviewPlayer(p)
                    else Text(if (tv) "Press OK to preview a channel" else "Tap a channel to preview it", style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
                }
                val info = selected ?: preview ?: shown.firstOrNull()
                if (info != null) {
                    if (!tv && preview?.key == info.key) PillButton("Watch full screen", Icons.Filled.Fullscreen, compact = true) { onPlay(info) }
                    ChannelInfo(info, numberOf(info), now, guideVersion, playing = preview?.key == info.key, tv = tv)
                }
            }
        }
    }
}

@Composable
private fun ChannelInfo(c: LiveTv.Channel, number: Int, now: Long, guideVersion: Int, playing: Boolean, tv: Boolean) {
    val (onNow, _) = remember(c.key, guideVersion, now / 60_000) { LiveTv.nowNext(c, now) }
    val later = remember(c.key, guideVersion, now / 60_000) { LiveTv.programmes(c, now, now + 6 * 3_600_000L).filter { it.start > now }.take(3) }
    Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(18.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(c, 40.dp)
            Column(Modifier.padding(start = 10.dp)) {
                Text(c.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("● LIVE  ·  CH $number" + (c.groupLabel?.let { "  ·  $it" } ?: "") + if (playing && tv) "  ·  OK again: full screen" else if (playing) "  ·  tap again: full screen" else "",
                    style = MaterialTheme.typography.labelSmall, color = Palette.muted)
            }
        }
        if (onNow != null) {
            Text("ON NOW", style = MaterialTheme.typography.labelSmall, color = Palette.muted, modifier = Modifier.padding(top = 4.dp))
            Text(onNow.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${clock(onNow.start)} – ${clock(onNow.stop)}", style = MaterialTheme.typography.labelSmall, color = Palette.muted)
                Spacer(Modifier.weight(1f))
                Text("${((onNow.stop - now) / 60_000).coerceAtLeast(0)} min left", style = MaterialTheme.typography.labelSmall, color = Palette.accent)
            }
            LinearProgressIndicator(progress = { ((now - onNow.start).toFloat() / (onNow.stop - onNow.start).coerceAtLeast(1)).coerceIn(0f, 1f) },
                color = Palette.accent, trackColor = Palette.surfaceHigh, modifier = Modifier.fillMaxWidth().height(4.dp))
            onNow.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        } else Text("No guide for this channel.", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
        if (later.isNotEmpty()) {
            Text("UP NEXT", style = MaterialTheme.typography.labelSmall, color = Palette.muted, modifier = Modifier.padding(top = 4.dp))
            later.forEach { p ->
                Row { Text(clock(p.start), style = MaterialTheme.typography.labelMedium, color = Palette.accent, modifier = Modifier.width(52.dp))
                    Text(p.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

private fun clock(t: Long) = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(t))

/** A small preview of the channel, with sound, in the panel (ExoPlayer, through the stream proxy for the headers). */
@Composable
internal fun LivePreviewPlayer(c: LiveTv.Channel) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val direct = c.url.startsWith("http", true)
    if (!direct) { Text("Press OK again to watch", style = MaterialTheme.typography.bodyMedium, color = Palette.muted); return }
    val player = remember(c.key) {
        // Starts as soon as half a second is loaded (a preview doesn't need the full player's safety margin).
        val quick = androidx.media3.exoplayer.DefaultLoadControl.Builder().setBufferDurationsMs(2_000, 15_000, 500, 1_000).build()
        androidx.media3.exoplayer.ExoPlayer.Builder(ctx).setLoadControl(quick).build().apply { playWhenReady = true }
    }
    // Told it's a live playlist when the address doesn't say so (Samsung TV Plus, Plex redirect to one).
    LaunchedEffect(player) {
        val hls = LiveTv.isHls(c.url, c.headers)
        val uri = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { StreamProxy.wrap(c.url, c.headers) }
        player.setMediaItem(androidx.media3.common.MediaItem.Builder().setUri(uri)
            .apply { if (hls) setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8) }.build())
        player.prepare()
    }
    // "Opening…" until the first picture (or what went wrong).
    var state by remember(player) { mutableStateOf("Opening…") }
    DisposableEffect(player) {
        val l = object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(s: Int) { if (s == androidx.media3.common.Player.STATE_READY) state = "" }
            override fun onPlayerError(e: androidx.media3.common.PlaybackException) { state = previewError(e) }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
    }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { context -> androidx.media3.ui.PlayerView(context).apply { useController = false; this.player = player } },
        update = { it.player = player },
        modifier = Modifier.fillMaxSize(),
    )
    if (state.isNotEmpty()) Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Text(state, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f), textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp))
    }
    Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.BottomCenter) {
        Text(if (isTv) "OK again for full screen" else "Tap again for full screen", style = MaterialTheme.typography.labelSmall, color = Color.White,
            modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp))
    }
}

/** Why the preview didn't open, in words: a refusal (often a country lock), a missing address, no answer… */
private fun previewError(e: androidx.media3.common.PlaybackException): String {
    val code = generateSequence<Throwable>(e) { it.cause }.filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
    val why = when {
        code == 401 || code == 403 || code == 451 -> "Refused (HTTP $code): this channel is probably locked to another country."
        code == 404 || code == 410 -> "The channel's address is gone (HTTP $code)."
        code == 502 -> "Its server didn't answer properly (HTTP 502)."
        code != null -> "Its server said HTTP $code."
        e.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "Couldn't connect to its server."
        e.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Its server didn't answer in time."
        e.errorCode in 4000..4999 -> "This device can't play its video format."
        else -> "It didn't open (${e.errorCodeName})."
    }
    return "$why\n${if (isTv) "OK again" else "Tap again"} tries the full player."
}
