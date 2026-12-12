package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.background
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
    filter: String,
    onFilter: (String) -> Unit,
    favourites: Set<String>,
    numberOf: (LiveTv.Channel) -> Int,
    now: Long,
    guideVersion: Int,
    toolbar: @Composable () -> Unit,
    onPlay: (LiveTv.Channel) -> Unit,
    onMenu: (LiveTv.Channel) -> Unit,
) {
    var selected by remember { mutableStateOf<LiveTv.Channel?>(null) }
    var preview by remember { mutableStateOf<LiveTv.Channel?>(null) }
    Column(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = TopNavHeight, bottom = 16.dp)) {
        toolbar()
        Row(Modifier.fillMaxSize().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Categories
            Column(Modifier.width(230.dp).fillMaxHeight().background(Palette.surface, RoundedCornerShape(22.dp)).padding(10.dp)) {
                Text("Channels", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(filters, key = { "f|$it" }) { f ->
                        val on = f == filter
                        Text(f, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (on) Palette.onAccent else Palette.text,
                            modifier = Modifier.fillMaxWidth().card(RoundedCornerShape(12.dp), focusScale = 1.02f, onFocus = { onFilter(f) }) { onFilter(f) }
                                .background(if (on) Palette.accent else Color.Transparent, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 9.dp))
                    }
                }
            }
            // Channels
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (shown.isEmpty()) item(key = "none") {
                    Text("No channels here.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.padding(16.dp))
                }
                items(shown, key = { it.key }) { c ->
                    val onNow = remember(c.key, guideVersion, now / 60_000) { LiveTv.nowNext(c, now).first }
                    Row(Modifier.fillMaxWidth().card(RoundedCornerShape(12.dp), focusScale = 1.01f, onFocus = { selected = c }, onLongClick = { onMenu(c) }) {
                            if (preview?.key == c.key) onPlay(c) else { preview = c; selected = c }
                        }.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        ChannelLogo(c, 42.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(c.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            onNow?.let { Text(it.title, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                        if (c.key in favourites) Text("★", color = Palette.accent, modifier = Modifier.padding(horizontal = 6.dp))
                        Text(numberOf(c).toString(), style = MaterialTheme.typography.labelMedium, color = Palette.muted,
                            textAlign = TextAlign.End, modifier = Modifier.width(36.dp))
                    }
                }
            }
            // Preview and what's on
            Column(Modifier.weight(0.8f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp)).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
                    val p = preview
                    if (p != null) LivePreviewPlayer(p)
                    else Text("Press OK to preview a channel", style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
                }
                (selected ?: preview)?.let { c -> ChannelInfo(c, numberOf(c), now, guideVersion, playing = preview?.key == c.key) }
            }
        }
    }
}

@Composable
private fun ChannelInfo(c: LiveTv.Channel, number: Int, now: Long, guideVersion: Int, playing: Boolean) {
    val (onNow, _) = remember(c.key, guideVersion, now / 60_000) { LiveTv.nowNext(c, now) }
    val later = remember(c.key, guideVersion, now / 60_000) { LiveTv.programmes(c, now, now + 6 * 3_600_000L).filter { it.start > now }.take(3) }
    Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(18.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(c, 40.dp)
            Column(Modifier.padding(start = 10.dp)) {
                Text(c.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("● LIVE  ·  CH $number" + if (playing) "  ·  OK again: full screen" else "",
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
private fun LivePreviewPlayer(c: LiveTv.Channel) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val direct = c.url.startsWith("http", true)
    if (!direct) { Text("Press OK again to watch", style = MaterialTheme.typography.bodyMedium, color = Palette.muted); return }
    val player = remember(c.key) {
        androidx.media3.exoplayer.ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(androidx.media3.common.MediaItem.fromUri(StreamProxy.wrap(c.url, c.headers)))
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { context -> androidx.media3.ui.PlayerView(context).apply { useController = false; this.player = player } },
        update = { it.player = player },
        modifier = Modifier.fillMaxSize(),
    )
}
