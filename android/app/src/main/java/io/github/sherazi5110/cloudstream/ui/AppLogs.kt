package io.github.sherazi5110.cloudstream.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sherazi5110.cloudstream.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The app's own log (Android keeps it for this app only), to read, copy or share when something goes wrong. */
object AppLogs {
    suspend fun read(errorsOnly: Boolean, lines: Int = 1500): String = withContext(Dispatchers.IO) {
        runCatching {
            val p = ProcessBuilder("logcat", "-d", "-t", lines.toString(), "-v", "time", "--pid=${android.os.Process.myPid()}",
                if (errorsOnly) "*:W" else "*:D").redirectErrorStream(true).start()
            p.inputStream.bufferedReader().use { it.readText() }.also { p.waitFor() }
        }.getOrElse { "Couldn't read the log: ${it.message}" }.ifBlank { "Nothing logged yet." }
    }

    fun clear() { runCatching { ProcessBuilder("logcat", "-c").start().waitFor() } }
}

@Composable
fun AppLogsSection() {
    val ctx = LocalContext.current
    var errorsOnly by remember { mutableStateOf(true) }
    var text by remember { mutableStateOf("Loading…") }
    var refresh by remember { mutableStateOf(0) }
    LaunchedEffect(errorsOnly, refresh) { text = AppLogs.read(errorsOnly) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Smoothness: Reset, move around (rows, tabs, settings) for a minute, Refresh, and send the line.
        var smooth by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Smoothness.report()) }
        Text("Smoothness", style = MaterialTheme.typography.titleMedium)
        Text("Frames the app drew and how many came late (a late frame is a stutter). Press Reset, move around for a minute, then Refresh.",
            style = MaterialTheme.typography.bodySmall, color = Palette.muted)
        // A phone: on its own line, the buttons left it one word per line.
        if (!isWide) Text(smooth, style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            if (isWide) Text(smooth, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            PillButton("Refresh", null, primary = false, compact = true) { smooth = io.github.sherazi5110.cloudstream.Smoothness.report() }
            PillButton("Reset", null, primary = false, compact = true) { io.github.sherazi5110.cloudstream.Smoothness.reset(); smooth = io.github.sherazi5110.cloudstream.Smoothness.report() }
        }
        Text("App logs", style = MaterialTheme.typography.titleMedium)
        Text("What the app recorded since it started: useful when a video or an extension doesn't work. It stays on this device unless you share it.",
            style = MaterialTheme.typography.bodySmall, color = Palette.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            FilterChip(errorsOnly, { errorsOnly = true }, { Text("Warnings & errors") })
            FilterChip(!errorsOnly, { errorsOnly = false }, { Text("Everything") })
            PillButton("Refresh", null, primary = false, compact = true) { refresh++ }
            PillButton("Copy", null, primary = false, compact = true) {
                val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Stream Goat log", text)); App.toast("Log copied")
            }
            PillButton("Share", null, primary = false, compact = true) {
                runCatching {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "Stream Goat log").putExtra(Intent.EXTRA_TEXT, text.takeLast(90_000)), "Share log")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            PillButton("Clear", null, primary = false, compact = true) { AppLogs.clear(); refresh++ }
        }
        // TV: the log can be selected (with a frame) and ↑/↓ scroll it; before, nothing in it could be selected, so only
        // its last lines could be read. At its top or bottom the selection moves on.
        val logScroll = rememberScrollState(Int.MAX_VALUE)
        var logFocused by remember { mutableStateOf(false) }
        val keyScope = rememberCoroutineScope()
        val step = with(LocalDensity.current) { 160.dp.toPx() }
        Box(Modifier.fillMaxWidth().border(2.dp, if (logFocused) Palette.accent else Color.Transparent, RoundedCornerShape(10.dp))
            .onFocusChanged { logFocused = it.isFocused }
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                val down = when (e.key) { Key.DirectionDown -> true; Key.DirectionUp -> false; else -> return@onKeyEvent false }
                if (if (down) logScroll.value >= logScroll.maxValue else logScroll.value <= 0) return@onKeyEvent false
                keyScope.launch { logScroll.animateScrollBy(if (down) step else -step) }
                true
            }
            .focusable()) {
            SelectionContainer {
                Text(text.takeLast(60_000), fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).background(Palette.surface, RoundedCornerShape(10.dp))
                        .verticalScroll(logScroll).padding(10.dp))
            }
        }
    }
}
