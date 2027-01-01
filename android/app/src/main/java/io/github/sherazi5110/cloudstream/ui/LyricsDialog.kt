// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.Lyrics
import io.github.sherazi5110.cloudstream.Music
import io.github.sherazi5110.cloudstream.PhoneLink
import io.github.sherazi5110.cloudstream.player.SubtitleStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Bigger files than this aren't a song's lyrics. */
private const val MAX_LYRICS = 300_000

private const val EXAMPLE = "1\n00:00:20,000 --> 00:00:35,000\nThe first line of the song\n\n2\n00:00:49,000 --> 00:01:30,000\nThe next line"

/**
 * Your own lyrics for a song: a subtitle or lyrics file, or pasted text (TVs: sent from a phone, there's nothing to
 * paste from). Kept for the song; shared with other listeners unless that's switched off.
 */
@Composable
internal fun LyricsDialog(t: Music.Track) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mine = remember(t.url) { Lyrics.own(t.url) }
    var text by remember(t.url) { mutableStateOf(mine.orEmpty()) }
    var share by remember(t.url) { mutableStateOf(if (mine != null) Lyrics.isShared(t.url) else Lyrics.sharing) }
    var problem by remember(t.url) { mutableStateOf<String?>(null) }
    // What's in the box, a moment after typing stops (reading a whole album's text at every letter is slow).
    val about by produceState(mine?.let(Lyrics::about), text) { delay(if (text.length > 5_000) 250 else 60); value = withContext(Dispatchers.Default) { Lyrics.about(text) } }
    fun close() { MusicUi.lyricsFor = null }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching {
                val bytes = context.contentResolver.openInputStream(uri)!!.use { s -> s.readNBytesSafe(MAX_LYRICS + 1) }
                if (bytes.size > MAX_LYRICS) null else SubtitleStyle.decode(bytes)
            } }
            val got = r.getOrNull()
            when {
                r.isFailure -> problem = "Couldn't open that file: ${r.exceptionOrNull()?.message}"
                got == null || Lyrics.about(got) == null -> problem = "No lyrics in that file. Choose a .srt, .vtt, .lrc, .ass or .txt file."
                else -> { problem = null; text = got.trim() }
            }
        }
    }

    SimpleDialog(
        if (mine != null) "Your lyrics" else "Add lyrics", ::close, confirm = "Save", onConfirm = {
            if (Lyrics.about(text) == null) { problem = if (isTv) "Send the lyrics from your phone, or choose a file first." else "Choose a file or paste the lyrics first."; return@SimpleDialog }
            saveLyrics(t, text, share)
            close()
        },
        extra = {
            if (mine != null) PillButton("Remove", Icons.Filled.Delete, primary = false, compact = true) { removeLyrics(t); close() }
            else if (Lyrics.isFromListener(t.url)) PillButton("These are wrong", Icons.Filled.ThumbDown, primary = false, compact = true) { wrongLyrics(t); close() }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Hint(when {
                mine != null -> "These show instead of the lyrics found by themselves."
                Lyrics.isFromListener(t.url) -> "The lyrics showing now were shared by another listener. If they're wrong, say so, or add better ones here."
                isTv -> "From a subtitle or lyrics file, or sent from your phone. They're kept for this song."
                else -> "Choose a subtitle or lyrics file (.srt, .vtt, .lrc), or paste the text with its times. They're kept for this song."
            })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Choose a file", Icons.Filled.FolderOpen, primary = false, compact = true) {
                    // Every kind: phones don't know .srt and .lrc files as text.
                    runCatching { open.launch(arrayOf("*/*")) }.onFailure { problem = "This device has no file picker." + if (isTv) " Send them from your phone." else " Paste the text instead." }
                }
                if (!isTv) PillButton("Paste", Icons.Filled.ContentPaste, primary = false, compact = true) {
                    val clip = runCatching { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull()
                    if (clip.isNullOrBlank()) problem = "Nothing copied yet: copy the lyrics first."
                    else if (clip.length > MAX_LYRICS) problem = "That's too long for a song's lyrics."
                    else { problem = null; text = clip.trim() }
                }
            }
            if (isTv) FromPhone(t, text) { problem = null; text = it }
            else OutlinedTextField(text, { if (it.length <= MAX_LYRICS) { text = it; problem = null } }, Modifier.fillMaxWidth(), minLines = 6, maxLines = 9,
                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                placeholder = { androidx.compose.material3.Text(EXAMPLE, style = MaterialTheme.typography.bodyMedium, color = Palette.muted.copy(alpha = 0.6f)) })
            val note = problem ?: about?.let { "✓ $it" } ?: if (text.isNotBlank()) "No lyrics in this text yet." else null
            note?.let { androidx.compose.material3.Text(io.github.sherazi5110.cloudstream.I18n.tr(it), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                color = if (problem != null) Palette.error else Palette.text) }
            SwitchRow("Share with other listeners", "Everyone who plays this song in Stream Goat can see them. Only the lyrics and the song's name are sent, nothing about you.", share) { share = it }
        }
    }
}

/** TVs: the QR code of a page where a phone sends the lyrics; then the first rows of what came. */
@Composable
private fun FromPhone(t: Music.Track, text: String, onText: (String) -> Unit) {
    var noNetwork by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    DisposableEffect(t.url) { noNetwork = !PhoneLink.start(t); started = true; onDispose { PhoneLink.stop() } }
    LaunchedEffect(PhoneLink.lyrics) { PhoneLink.lyrics?.let(onText) }
    if (text.isNotBlank()) {
        androidx.compose.material3.Text(text.lines().take(7).joinToString("\n") + if (text.lines().size > 7) "\n…" else "",
            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
            modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(10.dp)).padding(12.dp))
        return
    }
    if (!started) return
    val url = PhoneLink.qrUrl
    if (noNetwork || url == null) {
        Hint(if (noNetwork) "This TV isn't connected to a home network (Wi-Fi or Ethernet), so a phone can't reach it."
            else if (PhoneLink.stoppedForWrongCodes) "Stopped after too many wrong codes. Open this again to use your phone." else "Stopped after 10 minutes. Open this again to use your phone.")
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        val bitmap = remember(url) { qrBitmap(url, 360).asImageBitmap() }
        Image(bitmap, "QR code to open the page on your phone", Modifier.size(150.dp).background(Color.White, RoundedCornerShape(12.dp)).padding(6.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Scan the code with your phone (on the same Wi-Fi), then paste the lyrics or choose a file there.", style = MaterialTheme.typography.bodyMedium)
            Text("No camera? On the phone open", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
            Text(PhoneLink.address.orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("and enter the code", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
            Text(PhoneLink.code, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 5.sp, color = Palette.accentText)
        }
    }
}

/** At most [n] bytes (a whole film chosen by mistake isn't read into memory). */
private fun java.io.InputStream.readNBytesSafe(n: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (out.size() < n) { val r = read(buffer, 0, minOf(buffer.size, n - out.size())); if (r < 0) break; out.write(buffer, 0, r) }
    return out.toByteArray()
}

// These outlive the dialog: it closes at once and a message says how it went.

private fun saveLyrics(t: Music.Track, text: String, share: Boolean) {
    Lyrics.saveOwn(t.url, text)
    Lyrics.sharing = share
    MusicUi.lyricsVersion++
    val timed = Lyrics.timed(Lyrics.read(text))
    App.scope.launch {
        if (share && timed) {
            val why = Lyrics.share(t)
            App.toast(if (why == null) "Lyrics saved and shared" else "Lyrics saved, not shared: $why")
        } else {
            App.toast(if (share) "Lyrics saved. Without times they aren't shared." else "Lyrics saved")
            if (!Lyrics.takeBack(t.url)) App.toast("The shared copy couldn't be removed: check your internet, then save again")
        }
    }
}

private fun removeLyrics(t: Music.Track) {
    Lyrics.removeOwn(t.url)
    MusicUi.lyricsVersion++
    App.toast("Lyrics removed")
    App.scope.launch { Lyrics.takeBack(t.url) }
}

private fun wrongLyrics(t: Music.Track) {
    val id = Lyrics.wrong(t.url) ?: return
    MusicUi.lyricsVersion++
    App.toast("Thanks. These won't show again here.")
    App.scope.launch { Lyrics.report(id) }
}
