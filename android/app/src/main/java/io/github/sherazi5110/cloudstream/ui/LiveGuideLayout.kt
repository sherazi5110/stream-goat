package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sherazi5110.cloudstream.LiveTv

private const val HOUR = 3_600_000L
private const val HALF = HOUR / 2

/** A programme block in a row, or the empty time between two. */
private sealed class Slot(val from: Long, val to: Long) {
    class Show(val p: LiveTv.Programme, from: Long, to: Long) : Slot(from, to)
    class Gap(from: Long, to: Long) : Slot(from, to)
}

/** What's selected in the guide: a channel, and the programme on it (null: the channel has no guide). */
private data class Pick(val channel: LiveTv.Channel, val programme: LiveTv.Programme?)

/**
 * The TV guide: the preview and the selected programme on top, under them a time grid of the channels (3 hours at a
 * time, a line at the current time). Remote: ↑/↓ channels, ←/→ programmes (past the edge: an hour earlier or later),
 * OK previews the channel, OK again full screen, hold OK for the channel menu. Mouse and touch: click or tap the same
 * way, ‹ › move the time, the wheel or a swipe scrolls the channels.
 */
@Composable
internal fun LiveGuide(
    shown: List<LiveTv.Channel>,
    favourites: Set<String>,
    numberOf: (LiveTv.Channel) -> Int,
    now: Long,
    guideVersion: Int,
    preview: LiveTv.Channel?,
    onPreview: (LiveTv.Channel) -> Unit,
    onPlay: (LiveTv.Channel) -> Unit,
    onMenu: (LiveTv.Channel) -> Unit,
    onFavourite: (LiveTv.Channel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tv = isTv
    // The window: from the half hour before now, moved an hour at a time.
    var shift by remember { mutableIntStateOf(0) }
    val span = 3 * HOUR
    val winStart = now - now % HALF + shift * HOUR
    val winEnd = winStart + span
    var pick by remember { mutableStateOf<Pick?>(null) }
    // After moving the time with ←/→ the selection goes back to that row's first (or last) programme.
    var refocus by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val nameWidth = 190.dp

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Preview and the selected programme
        val shownPick = pick ?: shown.firstOrNull()?.let { c -> Pick(c, remember(c.key, guideVersion, now / 60_000) { LiveTv.nowNext(c, now).first }) }
        Row(Modifier.fillMaxWidth().height(200.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxHeight().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
                if (preview != null) LivePreviewPlayer(preview)
                else Text(if (tv) "Press OK to preview a channel" else "Tap a programme to preview its channel",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.padding(12.dp))
            }
            Column(Modifier.weight(1f).fillMaxHeight().background(Palette.surface, RoundedCornerShape(16.dp)).padding(14.dp)) {
                shownPick?.let { (c, p) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChannelLogo(c, 30.dp)
                        Text("${numberOf(c)}  ${c.name}", style = MaterialTheme.typography.labelLarge, color = Palette.muted, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp).weight(1f))
                    }
                    Text(p?.title ?: c.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    if (p != null) {
                        val live = p.start <= now && now < p.stop
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${clockOf(p.start)} – ${clockOf(p.stop)}  ·  ${(p.stop - p.start) / 60_000} min", style = MaterialTheme.typography.labelMedium, color = Palette.accent)
                            if (live) Text("NOW", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.White,
                                modifier = Modifier.background(Color(0xFFE53935), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
                            if (live) Text("${(p.stop - now) / 60_000} min left", style = MaterialTheme.typography.labelSmall, color = Palette.muted)
                        }
                        p.description?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 6.dp).weight(1f, fill = false))
                        }
                    } else Text("No guide for this channel", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
                    Spacer(Modifier.weight(1f))
                    // Buttons for a mouse or touch (the remote has OK and hold OK for the same).
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton(if (preview?.key == c.key) "Full screen" else "Watch", Icons.Filled.Fullscreen, compact = true) { onPlay(c) }
                        PillButton(if (c.key in favourites) "Favourite" else "Add to favourites",
                            if (c.key in favourites) Icons.Filled.Star else Icons.Filled.StarBorder, primary = false, compact = true) { onFavourite(c) }
                    }
                }
            }
        }
        // The time bar: the date, half hours, and ‹ › to move the time.
        Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.width(nameWidth).fillMaxHeight().background(Palette.accent, RoundedCornerShape(10.dp)).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(26.dp).card(RoundedCornerShape(50)) { shift-- }, contentAlignment = Alignment.Center) {
                    androidx.compose.material3.Icon(Icons.Filled.ChevronLeft, "An hour earlier", tint = Palette.onAccent)
                }
                Text(java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.getDefault()).format(java.util.Date(winStart)),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Palette.onAccent, maxLines = 1,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
                Box(Modifier.size(26.dp).card(RoundedCornerShape(50)) { shift++ }, contentAlignment = Alignment.Center) {
                    androidx.compose.material3.Icon(Icons.Filled.ChevronRight, "An hour later", tint = Palette.onAccent)
                }
            }
            Row(Modifier.weight(1f).padding(start = 8.dp)) {
                for (i in 0 until (span / HALF).toInt()) {
                    val t = winStart + i * HALF
                    Text(clockOf(t), style = MaterialTheme.typography.labelLarge, fontWeight = if (t % HOUR == 0L) FontWeight.Bold else FontWeight.Normal,
                        color = if (t % HOUR == 0L) Palette.text else Palette.muted, modifier = Modifier.weight(1f).padding(start = 6.dp))
                }
            }
        }
        // The grid, with the line at the current time
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val list = rememberLazyListState()
            LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (shown.isEmpty()) item(key = "none") {
                    Text("No channels here.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.padding(16.dp))
                }
                items(shown, key = { it.key }) { c ->
                    val slots = remember(c.key, guideVersion, winStart) { slotsOf(c, winStart, winEnd) }
                    val previewing = preview?.key == c.key
                    val edge = remember { FocusRequester() }
                    LaunchedEffect(refocus, slots) {
                        if (refocus?.first == c.key) { kotlinx.coroutines.delay(30); runCatching { edge.requestFocus() }; refocus = null }
                    }
                    Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.CenterVertically) {
                        // The channel: click previews it, like its programmes
                        Row(Modifier.width(nameWidth).fillMaxHeight()
                            .background(if (previewing) Palette.accent.copy(alpha = 0.18f) else Palette.surface, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${numberOf(c)}", style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1, modifier = Modifier.width(34.dp))
                            ChannelLogo(c, 28.dp)
                            Text(c.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (previewing) Palette.accent else Palette.text, modifier = Modifier.padding(start = 8.dp).weight(1f))
                            if (c.key in favourites) Text("★", color = Palette.accent)
                        }
                        Row(Modifier.weight(1f).fillMaxHeight().padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            val blocks = slots.filterIsInstance<Slot.Show>()
                            if (blocks.isEmpty()) {
                                GuideBlock(c.name, "No guide", live = true, progress = null, previewing, Modifier.weight(1f).focusRequester(edge),
                                    onFocus = { pick = Pick(c, null) }, onLong = { onMenu(c) },
                                    onEdge = { right -> shift += if (right) 1 else -1; refocus = c.key to right; true }) {
                                    if (previewing) onPlay(c) else onPreview(c)
                                }
                            } else slots.forEach { s ->
                                val w = ((s.to - s.from) / 60_000f).coerceAtLeast(1f)
                                when (s) {
                                    is Slot.Gap -> Spacer(Modifier.weight(w))
                                    is Slot.Show -> {
                                        val p = s.p
                                        val live = p.start <= now && now < p.stop
                                        val first = s === blocks.first(); val last = s === blocks.last()
                                        val wantEdge = refocus?.let { (k, right) -> k == c.key && (if (right) first else last) } ?: false
                                        GuideBlock(p.title, clockOf(p.start), live,
                                            if (live) ((now - p.start).toFloat() / (p.stop - p.start).coerceAtLeast(1)).coerceIn(0f, 1f) else null,
                                            previewing && live, Modifier.weight(w).then(if (wantEdge) Modifier.focusRequester(edge) else Modifier),
                                            onFocus = { pick = Pick(c, p) }, onLong = { onMenu(c) },
                                            onEdge = { right -> if ((right && last) || (!right && first)) { shift += if (right) 1 else -1; refocus = c.key to right; true } else false }) {
                                            if (previewing) onPlay(c) else onPreview(c)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // The current time
            if (now in winStart until winEnd) {
                val gridWidth = maxWidth - nameWidth - 8.dp
                val x = nameWidth + 8.dp + gridWidth * ((now - winStart).toFloat() / span)
                Box(Modifier.offset(x = x).width(2.dp).fillMaxHeight().background(Color(0xFFE53935)))
            }
        }
    }
}

@Composable
private fun GuideBlock(title: String, sub: String, live: Boolean, progress: Float?, previewing: Boolean, modifier: Modifier,
                       onFocus: () -> Unit, onLong: () -> Unit, onEdge: (right: Boolean) -> Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(modifier.fillMaxHeight()
        .onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) false
            else when (e.key) { Key.DirectionRight -> onEdge(true); Key.DirectionLeft -> onEdge(false); else -> false }
        }
        .card(shape, focusScale = 1f, onFocus = onFocus, onLongClick = onLong, onClick = onClick)
        .clip(shape)
        .background(if (live) Palette.surfaceHigh else Palette.surface)
        .then(if (previewing) Modifier.border(2.dp, Palette.accent, shape) else Modifier)) {
        if (progress != null) Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(Palette.accent.copy(alpha = 0.16f)))
        Column(Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = if (live) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = if (live) Palette.accent else Palette.muted, maxLines = 1)
        }
    }
}

/** The programmes inside [from]–[to], cut to it, with the gaps between them. */
private fun slotsOf(c: LiveTv.Channel, from: Long, to: Long): List<Slot> {
    val shows = LiveTv.programmes(c, from, to).filter { it.stop > from && it.start < to }.sortedBy { it.start }
    if (shows.isEmpty()) return emptyList()
    val out = mutableListOf<Slot>()
    var t = from
    for (p in shows) {
        val a = maxOf(p.start, t); val b = minOf(p.stop, to)
        if (b <= a) continue
        if (a > t) out += Slot.Gap(t, a)
        out += Slot.Show(p, a, b)
        t = b
    }
    if (t < to) out += Slot.Gap(t, to)
    return out
}

private fun clockOf(t: Long) = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(t))
