// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView

/** A video is playing away from its watch page. */
internal val ytBarOn: Boolean get() = YtSession.item != null && Nav.top !is Screen.YtWatch

/** Tablets and TVs: that video, in the row of the tab's own bar (search, For you…). */
@Composable
fun YtBar(modifier: Modifier = Modifier) {
    if (!ytBarOn) return
    val item = YtSession.item ?: return
    val drawn = androidx.compose.ui.platform.LocalInspectionMode.current
    PlayerBar(YtSession.meta?.title ?: item.title, YtSession.meta?.author ?: item.subtitle.substringBefore('•').trim(),
        YtSession.position, YtSession.duration, YtSession.playing, item.live, { m ->
            // The video itself goes on in it (Audio mode: its picture).
            Box(m.padding(start = 4.dp).width(75.dp).height(42.dp).clip(RoundedCornerShape(14.dp)).background(Color.Black)) {
                if (drawn || YtSession.audioOnly) NetImage(item.videoId?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" } ?: item.thumbnail, Modifier.fillMaxSize())
                else AndroidView({ c -> PlayerView(c).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; isFocusable = false; player = YtSession.player } }, Modifier.fillMaxSize(), onRelease = { it.player = null })
            }
        }, YtSession.speed, onOpen = { Nav.open(Screen.YtWatch(item)) }, onToggle = { YtSession.toggle() }, onSeek = { YtSession.player.seekTo(it.coerceAtLeast(0)) },
        onSpeed = { YtSession.speed = it; YtSession.player.setPlaybackSpeed(it) }, onClose = { YtSession.close() }, modifier = modifier, slim = true)
}

/**
 * Phones: the YouTube video carrying on away from its watch page, in a bar above the tabs (the video, its title,
 * play/pause, close). Tablets and TVs have [YtBar]. Hidden on the watch page itself and in the main player.
 */
@Composable
fun YtMiniPlayer(modifier: Modifier = Modifier) {
    // TVs: no mini player (leaving the watch page stops the video there).
    // TVs and tablets: the bar at the top of the YouTube section instead (YtBar).
    if (isTv || isWide) return
    val item = YtSession.item ?: return
    if (Nav.top is Screen.YtWatch || Nav.top is Screen.Player || Nav.top is Screen.WebPlayer) return
    // Only in the YouTube tab (leaving it pauses the video).
    if (Nav.tab != Tab.YOUTUBE) return
    val open = { Nav.open(Screen.YtWatch(item)) }
    val title = YtSession.meta?.title ?: item.title
    val by = YtSession.meta?.author ?: item.subtitle.substringBefore('•').trim()
    val video: @Composable (Modifier) -> Unit = { m ->
        Box(m.clip(RoundedCornerShape(10.dp)).background(Color.Black)) {
            AndroidView({ c -> PlayerView(c).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; player = YtSession.player } },
                Modifier.fillMaxSize(), onRelease = { it.player = null })
        }
    }
    val buttons: @Composable () -> Unit = {
        IconAction(if (YtSession.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (YtSession.playing) "Pause" else "Play") { YtSession.toggle() }
        IconAction(Icons.Filled.Close, "Close") { YtSession.close() }
    }
    run {
        // Phones: a bar above the tabs.
        Column(modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp)).background(Palette.surface)) {
            Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                video(Modifier.width(112.dp).height(63.dp).card(RoundedCornerShape(10.dp), focusScale = 1f) { open() })
                Column(Modifier.weight(1f).padding(horizontal = 10.dp).card(RoundedCornerShape(8.dp), focusScale = 1f) { open() }) {
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(by, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                buttons()
            }
            ProgressLine(if (YtSession.duration > 0) YtSession.position.toFloat() / YtSession.duration else 0f)
        }
    }
}
