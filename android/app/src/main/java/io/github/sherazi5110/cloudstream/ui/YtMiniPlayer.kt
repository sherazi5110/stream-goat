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

/**
 * The YouTube video carrying on away from its watch page: on phones a bar above the tabs (the video, its title,
 * play/pause, close); on tablets a floating video in the corner with the same buttons. None on TVs. Hidden on the watch page itself and in the main player.
 */
@Composable
fun YtMiniPlayer(modifier: Modifier = Modifier) {
    // TVs: no mini player (leaving the watch page stops the video there).
    if (isTv) return
    val item = YtSession.item ?: return
    if (Nav.top is Screen.YtWatch || Nav.top is Screen.Player || Nav.top is Screen.WebPlayer) return
    // Not in Music: that tab is for songs (its own player shows there).
    if (Nav.top == null && Nav.tab == Tab.MUSIC) return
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
    val shape = RoundedCornerShape(16.dp)
    if (isWide || isTv) {
        // Tablets and TVs: a floating video in the corner.
        Column(modifier.width(if (isTv) 360.dp else 320.dp).background(Palette.surface.copy(alpha = 0.92f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape).padding(8.dp)) {
            video(Modifier.fillMaxWidth().aspectRatio(16f / 9f).card(RoundedCornerShape(10.dp), focusScale = 1.03f) { open() })
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(by, style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                buttons()
            }
            ProgressLine(if (YtSession.duration > 0) YtSession.position.toFloat() / YtSession.duration else 0f, Modifier.padding(top = 4.dp))
        }
    } else {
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
