package io.github.sherazi5110.cloudstream.ui

import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.filled.PlayArrow

/**
 * Live TV as a channel list, as in the Live TV design: on TVs and tablets three glass panels — filters, channels (number,
 * logo, name, what's on with a live progress line, ★) and the selected channel's panel (Favourite, Watch now, On now,
 * the guide for the next 24 hours, Copy stream). On phones the channel list alone, with the filters as chips; a tap opens
 * the channel's panel from the bottom. OK on a TV plays at once; a tap selects, a second tap plays.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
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
    phone: Boolean = false,
    countryPicker: (@Composable () -> Unit)? = null,
) {
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(800); RemoteHelp.firstTime() }
    var selected by remember { mutableStateOf<LiveTv.Channel?>(null) }
    var sheet by remember { mutableStateOf<LiveTv.Channel?>(null) }
    val tv = isTv
    // The channel panel follows the selection once the remote rests on a channel (a moment): redrawing it at every
    // press, while holding ↓ through a long list, is what made the list lag on TV boxes.
    var resting by remember { mutableStateOf<LiveTv.Channel?>(null) }
    LaunchedEffect(selected) { if (tv && resting != null) kotlinx.coroutines.delay(220); resting = selected }
    // The selected channel as the list has it now: after a filter, a search or hiding it, the panel kept showing (and
    // Watch now played) a channel no longer in the list.
    val byKey = remember(shown) { shown.associateBy { it.key } }
    val info = resting?.let { s -> byKey[s.key] } ?: shown.firstOrNull()
    // Read by each row through its own derived state, so moving the selection redraws two rows, not all of them.
    val selectedKey = remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    androidx.compose.runtime.SideEffect { selectedKey.value = if (phone) null else info?.key }
    // A category is shown once the remote rests on it: passing over five on the way filtered the whole list five
    // times, each time freezing the remote for a moment.
    var pendingFilter by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pendingFilter) { pendingFilter?.let { kotlinx.coroutines.delay(350); onFilter(it); pendingFilter = null } }
    Column(Modifier.fillMaxSize().padding(start = if (phone) 12.dp else 20.dp, end = if (phone) 12.dp else 20.dp, top = 4.dp, bottom = if (phone) 0.dp else 12.dp)) {
        toolbar()
        if (phone) LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            countryPicker?.let { p -> item(key = "country") { p() } }
            items(filters, key = { "pf|$it" }) { f -> Chip(listOfNotNull(f, counts[f]?.toString()).joinToString(" "), f == filter, compact = true) { onFilter(f) } }
        }
        Row(Modifier.fillMaxSize().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!phone) GlassPane(Modifier.width(210.dp).fillMaxHeight()) {
                PaneHead("FILTERS", "Regions")
                countryPicker?.let { Box(Modifier.padding(bottom = 8.dp)) { it() } }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    items(filters, key = { "f|$it" }) { f ->
                        val on = f == filter
                        Row(Modifier.fillMaxWidth().card(RoundedCornerShape(12.dp), focusScale = 1.02f, onFocus = { if (f != filter) pendingFilter = f }) { pendingFilter = null; onFilter(f) }
                            .background(if (on) Palette.accentBrush else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(f, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (on) Palette.onAccent else Palette.text.copy(alpha = 0.75f), modifier = Modifier.weight(1f))
                            counts[f]?.let { Text(it.toString(), style = MaterialTheme.typography.labelSmall, color = if (on) Palette.onAccent else Palette.muted) }
                        }
                    }
                }
            }
            GlassPane(if (phone) Modifier.weight(1f).fillMaxHeight() else Modifier.width(390.dp).fillMaxHeight()) {
                PaneHead("CHANNELS", "${shown.size} channels")
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = if (phone) 90.dp + LocalBottomInset.current else 4.dp)) {
                    if (shown.isEmpty()) item(key = "none") {
                        Text("No matching live channels", style = MaterialTheme.typography.bodyMedium, color = Palette.muted, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp))
                    }
                    items(shown, key = { it.key }) { c ->
                        val isSelected by remember(c.key) { androidx.compose.runtime.derivedStateOf { selectedKey.value == c.key } }
                        ChannelRow(c, numberOf(c), now, guideVersion, selected = isSelected, favourite = c.key in favourites,
                            onFocus = { selected = c }, onLongClick = { onMenu(c) }) {
                            when {
                                tv -> onPlay(c)
                                phone -> sheet = c
                                selected?.key == c.key -> onPlay(c)
                                else -> selected = c
                            }
                        }
                    }
                }
            }
            if (!phone) GlassPane(Modifier.weight(1f).fillMaxHeight()) {
                if (info != null) Inspector(info, numberOf(info), now, guideVersion, info.key in favourites, { onFavourite(info) }) { onPlay(info) }
            }
        }
    }
    sheet?.let { c ->
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { sheet = null }, containerColor = Palette.pane(0.97f)) {
            Box(Modifier.padding(horizontal = 18.dp).padding(bottom = 24.dp)) {
                Inspector(c, numberOf(c), now, guideVersion, c.key in favourites, { onFavourite(c) }, guideRows = 3) { sheet = null; onPlay(c) }
            }
        }
    }
}

@Composable
private fun GlassPane(modifier: Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(modifier.background(Palette.pane(0.72f), shape).then(if (Palette.isGlass) Modifier.frost(shape) else Modifier.border(1.dp, Color.White.copy(alpha = 0.11f), shape))
        .padding(12.dp), content = content)
}

@Composable
private fun PaneHead(title: String, right: String) {
    Column(Modifier.padding(bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold, color = Palette.muted, modifier = Modifier.weight(1f))
            Text(right, style = MaterialTheme.typography.labelSmall, color = Palette.muted.copy(alpha = 0.8f))
        }
        Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(1.dp).background(Color.White.copy(alpha = 0.10f)))
    }
}

@Composable
private fun ChannelRow(c: LiveTv.Channel, number: Int, now: Long, guideVersion: Int, selected: Boolean, favourite: Boolean,
                       onFocus: () -> Unit, onLongClick: () -> Unit, onClick: () -> Unit) {
    val onNow = remember(c.key, guideVersion, now / 60_000) { LiveTv.nowNext(c, now).first }
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().card(shape, focusScale = 1.02f, onFocus = onFocus, onLongClick = onLongClick, onClick = onClick)
        .background(if (selected) Palette.accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.035f), shape)
        .border(1.dp, if (selected) Palette.accent.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.06f), shape)
        .padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(number.toString(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Palette.muted,
            textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(34.dp).padding(end = 10.dp))
        ChannelLogo(c, 40.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (favourite) Text("★", color = Color(0xFFFBBF24), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
            }
            (onNow?.title ?: c.groupLabel)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (onNow != null) {
                val p = ((now - onNow.start).toFloat() / (onNow.stop - onNow.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.10f), RoundedCornerShape(1.dp))) {
                    Box(Modifier.fillMaxWidth(p).fillMaxHeight().background(Palette.accent, RoundedCornerShape(1.dp)))
                }
            }
        }
    }
}

/** The selected channel: Favourite and Watch now, what's on now, the guide, and Copy stream. */
@Composable
private fun Inspector(c: LiveTv.Channel, number: Int, now: Long, guideVersion: Int, favourite: Boolean, onFavourite: () -> Unit,
                      guideRows: Int = Int.MAX_VALUE, onWatch: () -> Unit) {
    val (onNow, _) = remember(c.key, guideVersion, now / 60_000) { LiveTv.nowNext(c, now) }
    val later = remember(c.key, guideVersion, now / 60_000) { LiveTv.programmes(c, now, now + 24 * 3_600_000L).filter { it.start > now } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(c, 48.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Text("● LIVE", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFF8888),
                        modifier = Modifier.padding(start = 8.dp).background(Palette.accent.copy(alpha = 0.2f), RoundedCornerShape(50))
                            .border(1.dp, Palette.accent.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp))
                }
                Text(listOfNotNull("CH $number", c.country?.takeIf { it.isNotBlank() }?.let { LiveTv.countryName(it) }, c.groupLabel).joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(if (favourite) "★ Saved" else "☆ Favourite", false, compact = true) { onFavourite() }
            PillButton("Watch now", Icons.Filled.PlayArrow, compact = true) { onWatch() }
        }
        Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
        // On now
        Column(Modifier.padding(top = 12.dp).fillMaxWidth().background(Color.White.copy(alpha = 0.045f), RoundedCornerShape(14.dp))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp)).padding(14.dp)) {
            if (onNow != null) {
                Row {
                    Text("ON NOW", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = Palette.muted, modifier = Modifier.weight(1f))
                    Text("${clock(onNow.start)} – ${clock(onNow.stop)}", style = MaterialTheme.typography.labelSmall, color = Palette.text.copy(alpha = 0.75f))
                }
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(onNow.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${((onNow.stop - now) / 60_000).coerceAtLeast(0)} min left", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                        color = Color(0xFFFF7A7A), modifier = Modifier.padding(start = 8.dp))
                }
                LinearProgressIndicator(progress = { ((now - onNow.start).toFloat() / (onNow.stop - onNow.start).coerceAtLeast(1)).coerceIn(0f, 1f) },
                    color = Palette.accent, trackColor = Color.White.copy(alpha = 0.15f), modifier = Modifier.padding(vertical = 10.dp).fillMaxWidth().height(5.dp))
                onNow.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.text.copy(alpha = 0.7f), maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            } else Text("No guide for this channel.", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
        }
        if (later.isNotEmpty()) {
            Row(Modifier.padding(top = 16.dp, bottom = 8.dp)) {
                Text("UPCOMING GUIDE", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = Palette.muted, modifier = Modifier.weight(1f))
                Text("Local time", style = MaterialTheme.typography.labelSmall, color = Palette.muted.copy(alpha = 0.8f))
            }
            later.take(guideRows).forEachIndexed { i, p ->
                Row(Modifier.padding(bottom = 6.dp).fillMaxWidth().background(Color.White.copy(alpha = 0.03f), RoundedCornerShape(12.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(clock(p.start), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color(0xFFFF7A7A), modifier = Modifier.width(52.dp))
                    Text(p.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(if (i == 0) "Up next" else "Scheduled", style = MaterialTheme.typography.labelSmall, color = Palette.muted)
                }
            }
        }
        Spacer(Modifier.weight(1f, fill = false))
        Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val kind = if (c.url.substringBefore('?').endsWith(".m3u8", true)) "HLS stream" else if (c.url.startsWith("http")) "Direct stream" else "Add-on stream"
            Text(kind, style = MaterialTheme.typography.labelSmall, color = Palette.muted, modifier = Modifier.weight(1f))
            Text("Copy stream", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.card(RoundedCornerShape(8.dp)) {
                val cm = io.github.sherazi5110.cloudstream.App.context.getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText(c.name, c.url))
                io.github.sherazi5110.cloudstream.App.toast("Stream address copied")
            }.padding(horizontal = 8.dp, vertical = 4.dp))
        }
    }
}

private fun clock(t: Long) = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(t))

/**
 * The phone's channel list (the phone design): logo, name, what's on and how long is left, a progress line, and the
 * star. A tap opens the channel's panel from the bottom (Watch now, its guide), holding one its menu.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun PhoneLiveList(
    title: String, shown: List<LiveTv.Channel>, favourites: Set<String>, numberOf: (LiveTv.Channel) -> Int, now: Long, guideVersion: Int,
    onPlay: (LiveTv.Channel) -> Unit, onMenu: (LiveTv.Channel) -> Unit, onFavourite: (LiveTv.Channel) -> Unit,
) {
    var sheet by remember { mutableStateOf<LiveTv.Channel?>(null) }
    val edge = phoneEdge
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = edge, end = edge, top = 8.dp, bottom = 16.dp + LocalBottomInset.current)) {
        item(key = "|title") { PhoneHeading(title, Modifier.padding(bottom = 4.dp)) { Text("${shown.size}", style = MaterialTheme.typography.bodyMedium) } }
        if (shown.isEmpty()) item(key = "|none") {
            Text("No matching live channels", style = MaterialTheme.typography.bodyLarge, color = Palette.muted, modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp))
        }
        items(shown, key = { it.key }) { c -> PhoneChannel(c, now, guideVersion, c.key in favourites, { onFavourite(c) }, { onMenu(c) }) { sheet = c } }
    }
    sheet?.let { c ->
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { sheet = null }, containerColor = Palette.surface.copy(alpha = 1f)) {
            Box(Modifier.padding(horizontal = edge).padding(bottom = 24.dp)) {
                Inspector(c, numberOf(c), now, guideVersion, c.key in favourites, { onFavourite(c) }, guideRows = 3) { sheet = null; onPlay(c) }
            }
        }
    }
}

@Composable
private fun PhoneChannel(c: LiveTv.Channel, now: Long, guideVersion: Int, favourite: Boolean, onFavourite: () -> Unit, onLongClick: () -> Unit, onClick: () -> Unit) {
    val onNow = remember(c.key, guideVersion, now / 60_000) { LiveTv.nowNext(c, now).first }
    val dead = remember(c.key, guideVersion) { LiveTv.health(c)?.ok == false }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).card(RoundedCornerShape(14.dp), focusScale = 1f, onLongClick = onLongClick, onClick = onClick).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(c, 56.dp)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(c.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val left = onNow?.let { ((it.stop - now) / 60_000).coerceAtLeast(0) }
                // The time left keeps its room: a long programme name gives way.
                Row {
                    Text(if (dead) "Not working" else onNow?.title ?: c.groupLabel ?: "Live", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (left != null && !dead) Text(" · $left min left", style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false)
                }
                if (onNow != null) PhoneProgress((now - onNow.start).toFloat() / (onNow.stop - onNow.start).coerceAtLeast(1), Modifier.padding(top = 7.dp))
            }
        }
        IconAction(if (favourite) Icons.Filled.Star else Icons.Filled.StarBorder, if (favourite) "Remove from favourites" else "Add to favourites",
            tint = if (favourite) Palette.text else Palette.muted) { onFavourite() }
    }
}
