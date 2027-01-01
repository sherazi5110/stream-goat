// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

/**
 * The YouTube full-screen player, as in its design: the title and a status line (captions, audio, quality, speed) with
 * Audio on/off and Exit at the top; −10 s, Play/Pause and +10 s in the middle; the timeline and CC, Subtitles, Quality,
 * Audio, Speed and All settings at the bottom; a settings panel for those. The controls hide after 4 s of playing; a
 * tap or any key shows them. With them hidden, ◀ ▶ on a remote jump 10 s.
 */
@Composable
internal fun YtFullscreen(
    player: ExoPlayer, title: String, playing: Boolean, position: Long, duration: Long, speed: Float, height: Int,
    subtitleNames: List<String>, subChoice: Int?, defaultSubtitle: Int?, onPickSubtitle: (Int?) -> Unit, translating: String? = null, onTranslate: ((String) -> Unit)? = null, onSpeed: (Float) -> Unit, onQuality: (Int) -> Unit, onExit: () -> Unit,
) {
    var hud by remember { mutableStateOf(true) }
    var poke by remember { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf<String?>(null) }   // cc, quality, audio, speed, all
    var muted by remember { mutableStateOf(player.volume == 0f) }
    var tracksVersion by remember { mutableIntStateOf(0) }
    var quality by remember { mutableIntStateOf(0) }           // 0 = Auto
    val window = androidx.compose.ui.platform.LocalContext.current.findActivity()?.window
    // A brightness swipe lasts only while full screen.
    DisposableEffect(Unit) { onDispose { window?.attributes = window?.attributes?.apply { screenBrightness = -1f } } }
    DisposableEffect(player) {
        val l = object : Player.Listener { override fun onTracksChanged(tracks: Tracks) { tracksVersion++ } }
        player.addListener(l); onDispose { player.removeListener(l) }
    }
    LaunchedEffect(hud, playing, poke, sheet) { if (hud && playing && sheet == null) { delay(4000); hud = false } }
    val playFocus = remember { FocusRequester() }
    // Also when the settings panel closes: its Done button was selected, and on a TV nothing was selected after.
    LaunchedEffect(hud, sheet == null) { if (hud && sheet == null) runCatching { delay(50); playFocus.requestFocus() } }
    BackHandler { if (sheet != null) sheet = null else onExit() }

    val tracks = remember(tracksVersion) { player.currentTracks }
    val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val captions = subChoice != null
    val ccName = subChoice?.let { subtitleNames.getOrNull(it) }
    val audioName = ytAudioLanguages(player).firstOrNull { it.second.isSelected }?.first?.takeIf { audioGroups.size > 1 }
    val speedText = "${if (speed % 1f == 0f) "${speed.toInt()}.0" else speed.toString()}x"
    val qualityText = if (quality > 0) "${quality}p" else if (height > 0) "Auto (${height}p)" else "Auto"

    Box(Modifier.fillMaxSize().background(Color.Black)
        .onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            if (ytMediaKey(player, e.key)) { poke++; return@onPreviewKeyEvent true }
            // Volume keys change the volume (before, the first press only showed the controls).
            if (e.key == Key.VolumeUp || e.key == Key.VolumeDown || e.key == Key.VolumeMute) return@onPreviewKeyEvent false
            if (!hud) {
                when (e.key) {
                    Key.DirectionLeft -> { player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)); true }
                    Key.DirectionRight -> { player.seekTo(player.currentPosition + 10_000); true }
                    Key.Back, Key.Escape -> false
                    else -> { hud = true; true }
                }
            } else { poke++; false }
        }.focusable()
) {
        AndroidView({ c -> PlayerView(c).apply { useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; this.player = player } },
            Modifier.fillMaxSize(), onRelease = { it.player = null })
        // As in the extension player: double-tap left/right 10 s back/forward, swipe left side brightness, right side volume.
        Gestures(locked = false, onTap = { if (sheet != null) sheet = null else hud = !hud },
            onSeek = { player.seekTo((player.currentPosition + it).coerceAtLeast(0)); poke++ }, onPinch = {})

        // Stopped with an error: the message and Retry (before, full screen just stayed black).
        if (!playing) YtSession.error?.let { YtErrorBox(it, Modifier.align(Alignment.Center)) }
        AnimatedVisibility(hud, enter = fadeIn(), exit = fadeOut()) {
            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0xC7040404), 0.26f to Color(0x1F040404),
                0.64f to Color(0x2E040404), 1f to Color(0xEB040404))).playerSafe().padding(horizontal = if (isTv) 34.dp else 20.dp, vertical = if (isTv) 24.dp else 16.dp)) {
                // Top: title, status, Audio and Exit
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = if (isTv) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("CC: ${if (captions) ccName ?: "On" else "Off"} • Audio: ${if (muted) "Muted" else audioName ?: "On"} • Quality: $qualityText • $speedText",
                            style = MaterialTheme.typography.labelSmall, color = Color(0xFFB0B0B0), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    HudButton(if (muted) "Audio: Muted" else "Audio: On", on = muted) { muted = !muted; player.volume = if (muted) 0f else 1f }
                    Spacer(Modifier.width(8.dp))
                    HudButton("Exit full screen", exit = true) { onExit() }
                }
                Spacer(Modifier.weight(1f))
                // Middle: −10 s · Play/Pause · +10 s
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (isTv) 28.dp else 18.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically) {
                    RoundHud("−10s") { player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)) }
                    RoundHud(if (playing) "Pause" else "Play", main = true, modifier = Modifier.focusRequester(playFocus)) { if (player.isPlaying) player.pause() else player.play() }
                    RoundHud("+10s") { player.seekTo(player.currentPosition + 10_000) }
                }
                Spacer(Modifier.weight(1f))
                // Bottom: timeline and the controls
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(clockOf(position), style = MaterialTheme.typography.labelMedium, color = Color(0xFFDDDDDD))
                    YtSeekBar(position, duration, Modifier.weight(1f), height = if (isTv) 8 else 6) { player.seekTo(it) }
                    Text(clockOf(duration), style = MaterialTheme.typography.labelMedium, color = Color(0xFFDDDDDD))
                }
                LazyRow(Modifier.padding(top = 10.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (subtitleNames.isNotEmpty()) {
                        item { HudButton("CC", on = captions) { onPickSubtitle(if (captions) null else defaultSubtitle) } }
                        item { HudButton("Subtitles / CC") { sheet = "cc" } }
                    }
                    item { HudButton(if (quality > 0) "${quality}p" else if (height > 0) "${height}p" else "Quality") { sheet = "quality" } }
                    if (audioGroups.size > 1) item { HudButton("Audio language") { sheet = "audio" } }
                    item { HudButton(speedText) { sheet = "speed" } }
                    item { HudButton("All settings") { sheet = "all" } }
                }
            }
        }

        // The settings panel: Subtitles, Quality, Audio track, Speed (one part, or all of them)
        sheet?.let { which ->
            val wide = isWide || isTv
            Column(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).playerSafe()
                .padding(end = if (wide) 24.dp else 12.dp, start = if (wide) 0.dp else 12.dp, bottom = if (isTv) 104.dp else 78.dp)
                .then(if (wide) Modifier.width(if (isTv) 380.dp else 320.dp) else Modifier.fillMaxWidth())
                .heightIn(max = 440.dp)
                .background(Palette.ink(0.16f).copy(alpha = 0.96f), RoundedCornerShape(16.dp)).border(1.dp, Color.White.copy(alpha = 0.34f), RoundedCornerShape(16.dp))
                .pointerInput(Unit) { detectTapGestures { } }
                .verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(when (which) { "cc" -> "Subtitles & captions"; "quality" -> "Video quality"; "audio" -> "Audio track"; "speed" -> "Playback speed"; else -> "Settings" },
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    HudButton("Done") { sheet = null }
                }
                if ((which == "cc" || which == "all") && subtitleNames.isNotEmpty()) Section("SUBTITLES / CC") {
                    Option("Off", !captions) { onPickSubtitle(null) }
                    subtitleNames.forEachIndexed { i, n -> Option(n.ifBlank { "Track ${i + 1}" }, subChoice == i) { onPickSubtitle(i) } }
                }
                // Captions in another language: the AI service from Settings when set up, else Google Translate.
                if ((which == "cc" || which == "all") && subtitleNames.isNotEmpty() && onTranslate != null) Section(translating?.let { "TRANSLATING TO ${it.uppercase()}…" } ?: "TRANSLATE CAPTIONS TO") {
                    if (translating == null) io.github.sherazi5110.cloudstream.SubtitleTranslator.languages.forEach { (code, n) -> Option(n, false) { onTranslate(code) } }
                }
                if (which == "quality" || which == "all") Section("VIDEO QUALITY") {
                    val heights = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.flatMap { g -> (0 until g.length).map { g.getTrackFormat(it).height } }
                        .filter { it > 0 }.distinct().sortedDescending()
                    Option(if (height > 0) "Auto ($height" + "p)" else "Auto", quality == 0) { quality = 0; onQuality(0) }
                    heights.forEach { h -> Option(when { h >= 2160 -> "${h}p (4K)"; h >= 1080 -> "${h}p (Full HD)"; h <= 480 -> "${h}p (data saver)"; else -> "${h}p" }, quality == h) {
                        quality = h; onQuality(h)
                    } }
                }
                if ((which == "audio" || which == "all") && audioGroups.isNotEmpty()) Section("AUDIO LANGUAGE") {
                    ytAudioLanguages(player).forEach { (name, g) -> Option(name, g.isSelected) { ytPickAudio(player, g) } }
                }
                if (which == "speed" || which == "all") Section("PLAYBACK SPEED") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s -> item { Chip("${s}x", speed == s, compact = true) { onSpeed(s) } } }
                    }
                }
            }
        }
    }
}

private fun label(f: androidx.media3.common.Format): String {
    val lang = f.language?.let { java.util.Locale.forLanguageTag(it).displayLanguage.takeIf { d -> d.isNotBlank() } }
    val parts = listOfNotNull(f.label ?: lang, f.bitrate.takeIf { it > 0 && f.sampleMimeType?.startsWith("audio") == true }?.let { "${it / 1000} kbps" },
        f.channelCount.takeIf { it > 2 }?.let { if (it == 6) "5.1" else "$it ch" })
    return parts.joinToString(" · ").ifBlank { "Track" }
}

private fun clockOf(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0); val h = s / 3600; val m = s % 3600 / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

@Composable
private fun Section(name: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color(0xFF8A8A8A))
        content()
    }
}

@Composable
private fun Option(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Row(Modifier.fillMaxWidth().card(shape, focusScale = 1.02f) { onClick() }
        .background(if (selected) Palette.accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.04f), shape)
        .border(1.dp, if (selected) Palette.accent.copy(alpha = 0.45f) else Color.Transparent, shape).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) Color.White else Color(0xFFB0B0B0), modifier = Modifier.weight(1f),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (selected) Text("Active", style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}

@Composable
private fun HudButton(text: String, on: Boolean = false, exit: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(if (isTv) 11.dp else 9.dp)
    Text(text, style = if (isTv) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium, fontWeight = if (exit) FontWeight.Bold else FontWeight.SemiBold,
        color = if (on) androidx.compose.ui.graphics.lerp(Palette.accent, Color.White, 0.45f) else Color(0xFFF8F8F8), maxLines = 1,
        modifier = Modifier.card(shape, focusScale = 1.04f) { onClick() }
            .background(when { on -> Palette.accent.copy(alpha = 0.22f); exit -> Color.White.copy(alpha = 0.12f); else -> Palette.ink(0.16f).copy(alpha = 0.84f) }, shape)
            .border(1.dp, if (on) Palette.accent.copy(alpha = 0.55f) else Color.White.copy(alpha = if (exit) 0.34f else 0.13f), shape)
            .padding(horizontal = if (isTv) 16.dp else 12.dp, vertical = if (isTv) 10.dp else 7.dp))
}

@Composable
private fun RoundHud(text: String, main: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(text, style = if (main) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White,
        textAlign = TextAlign.Center,
        modifier = modifier.card(shape, focusScale = 1.06f) { onClick() }
            .background(if (main) Palette.accent else Palette.ink(0.16f).copy(alpha = 0.84f), shape).border(1.dp, if (main) Palette.accent else Color.White.copy(alpha = 0.13f), shape)
            .padding(horizontal = if (main) (if (isTv) 28.dp else 22.dp) else (if (isTv) 22.dp else 16.dp), vertical = if (main) (if (isTv) 16.dp else 13.dp) else (if (isTv) 14.dp else 10.dp)))
}

/** Play/pause, play, pause, fast-forward and rewind on a remote or keyboard (YouTube has no media session, so before nothing happened). */
internal fun ytMediaKey(player: Player, key: Key): Boolean = when (key) {
    Key.MediaPlayPause -> { if (player.isPlaying) player.pause() else player.play(); true }
    Key.MediaPlay -> { player.play(); true }
    Key.MediaPause -> { player.pause(); true }
    Key.MediaFastForward -> { player.seekTo(player.currentPosition + 10_000); true }
    Key.MediaRewind -> { player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)); true }
    else -> false
}

/** [ytMediaKey] for the YouTube watch page. */
internal fun Modifier.ytMediaKeys(player: Player): Modifier = onPreviewKeyEvent { e ->
    e.type == KeyEventType.KeyDown && ytMediaKey(player, e.key)
}
