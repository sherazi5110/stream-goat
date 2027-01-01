// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * What's playing, in a pill: round picture with the progress around it, the title and who made it, play/pause and
 * close as their own buttons (the remote reaches each). Tap the pill to open the player. Used at the top of the
 * YouTube and Podcasts sections on tablets and TVs, and at the bottom of Podcasts on phones.
 */
@Composable
fun PlayerPill(
    art: String?,
    title: String,
    subtitle: String,
    progress: Float,
    playing: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    extra: (@Composable () -> Unit)? = null,
    maxWidth: Dp = 420.dp,
) {
    val accent = Palette.accent
    ActionRow(onClick = onOpen, modifier = modifier.widthIn(max = maxWidth).height(56.dp).barGlass(RoundedCornerShape(50)),
        shape = RoundedCornerShape(50), padding = androidx.compose.foundation.layout.PaddingValues(start = 6.dp, end = 6.dp),
        actions = {
            extra?.invoke()
            IconAction(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play") { onToggle() }
            IconAction(Icons.Filled.Close, "Close") { onClose() }
        }) {
        Box(Modifier.size(44.dp).drawBehind {
            val stroke = 2.5.dp.toPx()
            drawCircle(Color.White.copy(alpha = 0.14f), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            drawArc(accent, -90f, 360f * progress.coerceIn(0f, 1f), false,
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }.padding(4.dp)) {
            NetImage(art, Modifier.fillMaxSize().clip(CircleShape).background(Palette.surfaceHigh, CircleShape))
        }
        Column(Modifier.weight(1f, fill = false).padding(start = 10.dp, end = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Tablets and TVs: what's playing across the page (a podcast's episode, a YouTube video): its picture, name and channel,
 * the timeline with how much is left, −15 · Pause · +30, the speed and Close. OK or a tap on the name opens the whole player.
 */
@Composable
internal fun PlayerBar(
    title: String, subtitle: String, position: Long, duration: Long, playing: Boolean, live: Boolean, art: @Composable (Modifier) -> Unit, speed: Float,
    onOpen: () -> Unit, onToggle: () -> Unit, onSeek: (Long) -> Unit, onSpeed: (Float) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier,
    /** In the row of the tab's own bar, as high as that. */ slim: Boolean = false,
    /** Over the page: nothing of it shows through. */ solid: Boolean = false,
) = BoxWithConstraints(modifier.fillMaxWidth()) {
    // The timeline and the speed where there's room for them; else a thin line under the name.
    val roomy = maxWidth >= 720.dp; val some = maxWidth >= 480.dp
    val shape = RoundedCornerShape(50)
    Row(Modifier.fillMaxWidth().height(if (slim) 54.dp else 68.dp).then(if (solid) Modifier.background(Palette.panel, shape) else Modifier).barGlass(shape).padding(horizontal = if (slim) 5.dp else 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(if (roomy) 0.42f else 1f).card(shape, focusScale = 1.01f) { onOpen() }.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            art(Modifier)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (!roomy && some && !live && duration > 0) "${barTime(duration - position)} left · $subtitle" else subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!roomy && duration > 0) PhoneProgress(position.toFloat() / duration, Modifier.padding(top = 3.dp))
            }
        }
        if (roomy && !live) {
            YtSeekBar(position, duration, Modifier.weight(0.58f), height = 5) { onSeek(it) }
            Text(if (duration > 0) barTime(duration - position) + " left" else "", style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1)
        } else if (roomy) Spacer(Modifier.weight(0.58f))
        if (!live) BarButton("−15", "Back 15 seconds") { onSeek((position - 15_000).coerceAtLeast(0)) }
        Box(Modifier.size(if (slim) 44.dp else 50.dp).card(CircleShape, focusScale = 1.08f) { onToggle() }.background(Palette.chosen, CircleShape), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", tint = Palette.onChosen, modifier = Modifier.size(26.dp))
        }
        if (!live) BarButton("+30", "Forward 30 seconds") { onSeek(if (duration > 0) (position + 30_000).coerceAtMost(duration) else position + 30_000) }
        if (some && !live) BarButton((if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()) + "×", "Speed") {
            val all = listOf(1f, 1.2f, 1.5f, 1.8f, 2f, 0.8f); onSpeed(all[(all.indexOf(speed) + 1) % all.size])
        }
        IconAction(Icons.Filled.Close, "Close") { onClose() }
    }
}

@Composable
private fun BarButton(text: String, says: String, onClick: () -> Unit) = Box(Modifier.height(42.dp).card(CircleShape, focusScale = 1.06f, onClick = onClick)
    .then(Modifier.semantics { contentDescription = says }).background(Palette.surfaceHigh, CircleShape).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
    Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Palette.text, maxLines = 1)
}

private fun barTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/**
 * The remote's media keys (Play/Pause, Play, Pause, Next, Previous, Fast-forward, Rewind) for what plays outside the
 * video players: the song in Music, the episode in Podcasts and the YouTube video in its pill. The video players
 * handle their own keys. Returns true when the key was used.
 */
internal fun mediaKey(e: androidx.compose.ui.input.key.KeyEvent): Boolean {
    if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return false
    if (Nav.top is Screen.Player || Nav.top is Screen.WebPlayer || Nav.top is Screen.YtWatch) return false
    val k = e.key
    val music = io.github.sherazi5110.cloudstream.Music
    val pod = io.github.sherazi5110.cloudstream.PodcastPlayer
    fun toggle(playing: Boolean, t: () -> Unit) = when (k) {
        androidx.compose.ui.input.key.Key.MediaPlay -> { if (!playing) t(); true }
        androidx.compose.ui.input.key.Key.MediaPause -> { if (playing) t(); true }
        else -> { t(); true }
    }
    val isToggle = k == androidx.compose.ui.input.key.Key.MediaPlayPause || k == androidx.compose.ui.input.key.Key.MediaPlay ||
        k == androidx.compose.ui.input.key.Key.MediaPause
    // The section open decides first, then whatever is playing.
    val target = when {
        Nav.tab == Tab.PODCASTS && pod.episode != null -> "pod"
        Nav.tab == Tab.MUSIC && music.current != null -> "music"
        Nav.tab == Tab.YOUTUBE && YtSession.item != null -> "yt"
        music.current != null && music.playing -> "music"
        pod.episode != null && pod.playing -> "pod"
        else -> return false
    }
    return when (target) {
        "music" -> when {
            isToggle -> toggle(music.playing) { music.toggle() }
            k == androidx.compose.ui.input.key.Key.MediaNext -> { music.next(); true }
            k == androidx.compose.ui.input.key.Key.MediaPrevious -> { music.previous(); true }
            k == androidx.compose.ui.input.key.Key.MediaFastForward -> { music.seekTo(music.position + 10_000); true }
            k == androidx.compose.ui.input.key.Key.MediaRewind -> { music.seekTo((music.position - 10_000).coerceAtLeast(0)); true }
            else -> false
        }
        "pod" -> when {
            isToggle -> toggle(pod.playing) { pod.toggle() }
            k == androidx.compose.ui.input.key.Key.MediaFastForward || k == androidx.compose.ui.input.key.Key.MediaNext -> { pod.skip(30_000); true }
            k == androidx.compose.ui.input.key.Key.MediaRewind || k == androidx.compose.ui.input.key.Key.MediaPrevious -> { pod.skip(-15_000); true }
            else -> false
        }
        else -> when {
            isToggle -> toggle(YtSession.playing) { YtSession.toggle() }
            k == androidx.compose.ui.input.key.Key.MediaFastForward -> { YtSession.skip(10_000); true }
            k == androidx.compose.ui.input.key.Key.MediaRewind -> { YtSession.skip(-10_000); true }
            else -> false
        }
    }
}
