// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride

/**
 * The YouTube timeline: tap or drag to move, and with a remote select it and press ◀ ▶ to go back or forward 10 s
 * (it couldn't be selected with a remote before). Thicker with a white ring while selected.
 */
@Composable
internal fun YtSeekBar(position: Long, duration: Long, modifier: Modifier = Modifier, height: Int = 6, onSeek: (Long) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val p = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val h = if (focused) height + 4 else height
    BoxWithConstraints(modifier.height(22.dp)
        .onFocusChanged { focused = it.isFocused }
        .onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown || duration <= 0) return@onKeyEvent false
            when (e.key) {
                Key.DirectionLeft -> { onSeek((position - 10_000).coerceAtLeast(0)); true }
                Key.DirectionRight -> { onSeek((position + 10_000).coerceAtMost(duration)); true }
                else -> false
            }
        }
        .focusable()
        // Named for screen readers (and the remote tests), which read it as "Timeline".
        .semantics { contentDescription = "Timeline" }
        .pointerInput(duration) { detectTapGestures { o -> if (duration > 0) onSeek((o.x / size.width * duration).toLong()) } }
        .pointerInput(duration) { detectHorizontalDragGestures { change, _ -> if (duration > 0) onSeek((change.position.x / size.width * duration).toLong().coerceIn(0, duration)) } },
        contentAlignment = Alignment.CenterStart) {
        Box(Modifier.fillMaxWidth().height(h.dp).background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
            .then(if (focused) Modifier.border(1.dp, Color.White, RoundedCornerShape(50)) else Modifier))
        Box(Modifier.fillMaxWidth(p).height(h.dp).background(Palette.accent, RoundedCornerShape(50)))
        if (focused) Box(Modifier.offset(x = maxWidth * p - 8.dp).size(16.dp).background(Color.White, CircleShape))
    }
}

/** The video's audio languages (original, dubbed…), one per language rather than one per bitrate. */
internal fun ytAudioLanguages(player: Player): List<Pair<String, androidx.media3.common.Tracks.Group>> =
    player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.map { g ->
        val f = g.getTrackFormat(0)
        val lang = f.language?.let { java.util.Locale.forLanguageTag(it).displayName.takeIf { d -> d.isNotBlank() } }
        val kind = f.label?.substringAfter(" (", "")?.removeSuffix(")")?.takeIf { it.isNotBlank() }?.let {
            when (it) { "original" -> "original"; "dubbed-auto" -> "auto-dubbed"; "dubbed" -> "dubbed"; "descriptive" -> "described"; else -> it }
        }
        (listOfNotNull(lang ?: f.label, kind).joinToString(" · ").ifBlank { "Audio" }) to g
    }.distinctBy { it.first }

internal fun ytPickAudio(player: Player, group: androidx.media3.common.Tracks.Group) {
    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, (0 until group.length).toList())).build()
}
