package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** "Remote and mouse": what each key, click and tap does in Live TV (the channel list, the guide and the player). */
object RemoteHelp {
    var show by mutableStateOf(false)
    /** Previous/Next on the live bar: the next channel opens with the bar still up. */
    var barAfterZap = false

    /** TVs: shown by itself the first time Live TV opens. */
    fun firstTime() {
        if (!isTv || io.github.sherazi5110.cloudstream.Settings.remoteHelpSeen) return
        io.github.sherazi5110.cloudstream.Settings.remoteHelpSeen = true
        show = true
    }

    /** One line: the remote key(s), and the same with a mouse or a finger. */
    class Line(val keys: List<String>, val remote: String, val pointer: String)
    class Part(val title: String, val lines: List<Line>)

    val parts = listOf(
        Part("Channel list", listOf(
            Line(listOf("▲", "▼"), "Move through the channels", "Scroll with the wheel, or swipe"),
            Line(listOf("◀", "▶"), "Between the categories and the channels", "Click or tap a category"),
            Line(listOf("OK"), "Preview the channel in the mini player", "Click or tap the channel"),
            Line(listOf("OK"), "Again: watch it full screen", "Click or tap it again, or Watch full screen"),
            Line(listOf("Hold OK"), "Channel menu: favourite, hide", "Hold the channel down (or a long click)"),
            Line(listOf("BACK"), "Up to the top bar", "Use the top bar"),
        )),
        Part("TV guide", listOf(
            Line(listOf("▲", "▼"), "Channels", "Scroll with the wheel, or swipe"),
            Line(listOf("◀", "▶"), "Programmes; past the first or last, an hour earlier or later", "‹ and › beside the date"),
            Line(listOf("OK"), "Preview the channel; OK again for full screen", "Click or tap a programme; Watch or Full screen"),
            Line(listOf("Hold OK"), "Channel menu", "Hold a programme down"),
        )),
        Part("Watching full screen", listOf(
            Line(listOf("▲", "▼"), "Previous or next channel (CH+ and CH− too)", "▲ ▼ buttons on the bar"),
            Line(listOf("OK"), "The bar with buttons: channels, guide, favourite, subtitles, audio, another link", "Tap or click the picture"),
            Line(listOf("◀"), "Channel list over the picture", "Channels button"),
            Line(listOf("▶"), "What's on now and next", "Tap the picture"),
            Line(listOf("MENU"), "Channel menu", "Channel menu on the bar"),
            Line(listOf("BACK"), "Hide the bar; again: back to Live TV", "Back button or gesture"),
        )),
    )
}

@Composable
fun RemoteHelpDialog() {
    if (!RemoteHelp.show) return
    val close = { RemoteHelp.show = false }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(60); runCatching { first.requestFocus() } }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        DialogGlass()
        BoxWithConstraints(Modifier.padding(20.dp).widthIn(max = 900.dp).fillMaxWidth().fillMaxHeight(0.92f)) {
        // Phones: the remote and the mouse texts one under the other, beside narrower keys (side by side, next to
        // the keys, they were squeezed into a few words a line).
        val narrow = maxWidth < 600.dp
        val keysWidth = if (narrow) 100.dp else 150.dp
        Column(Modifier.fillMaxSize().dialogGlass(RoundedCornerShape(22.dp)).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Remote and mouse", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Every key has a button too: with a mouse, an air mouse or touch, click or tap what you see.",
                        style = MaterialTheme.typography.bodySmall, color = Palette.muted)
                }
                PillButton("Close", null, Modifier.focusRequester(first), compact = true) { close() }
            }
            if (narrow) Row(Modifier.padding(top = 14.dp, bottom = 4.dp)) {
                Spacer(Modifier.width(keysWidth))
                Text("REMOTE, THEN MOUSE OR TOUCH", style = MaterialTheme.typography.labelSmall, color = Palette.muted, modifier = Modifier.weight(1f))
            } else Row(Modifier.padding(top = 14.dp, bottom = 4.dp)) {
                Spacer(Modifier.width(keysWidth))
                Text("REMOTE", style = MaterialTheme.typography.labelSmall, color = Palette.muted, modifier = Modifier.weight(1f))
                Text("MOUSE OR TOUCH", style = MaterialTheme.typography.labelSmall, color = Palette.muted, modifier = Modifier.weight(1f))
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                RemoteHelp.parts.forEach { part ->
                    Text(part.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Palette.accent,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    part.lines.forEach { l ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.width(keysWidth), horizontalArrangement = Arrangement.spacedBy(4.dp)) { l.keys.forEach { KeyCap(it) } }
                            if (narrow) Column(Modifier.weight(1f)) {
                                Text(l.remote, style = MaterialTheme.typography.bodyMedium)
                                Text(l.pointer, style = MaterialTheme.typography.bodyMedium, color = Palette.muted)
                            } else {
                                Text(l.remote, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
                                Text(l.pointer, style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

/** A remote key drawn as a key cap. */
@Composable
fun KeyCap(label: String) {
    Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Palette.text,
        modifier = Modifier.background(Palette.surfaceHigh, RoundedCornerShape(7.dp)).border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(7.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp))
}
