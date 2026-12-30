package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.sherazi5110.cloudstream.Settings

/** The weekly donation reminder: shows at most once a week, never on the first start or over a video. */
object DonatePrompt {
    private const val WEEK = 7L * 24 * 3600 * 1000
    var show by mutableStateOf(false)

    /** Due now? The first start only notes the time, so the first reminder comes a week later. */
    fun due(now: Long = System.currentTimeMillis()): Boolean {
        val last = Settings.donatePromptAt
        if (last <= 0L || last > now) { Settings.donatePromptAt = now; return false }
        return now - last >= WEEK
    }
}

/**
 * Asked for in AppRoot, outside the players: a while after the app opens (not over what you came to do), a PayPal
 * QR code to scan with a phone, Donate (opens the link here) and Not now. The remote starts on Not now.
 */
@Composable
fun DonatePromptDialog() {
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(20_000)
        // Not in the same start as the Telegram invite: one pop-up at a time.
        if (!TelegramPrompt.shownThisStart && DonatePrompt.due()) DonatePrompt.show = true
    }
    if (!DonatePrompt.show) return
    val context = LocalContext.current
    val close = { DonatePrompt.show = false; Settings.donatePromptAt = System.currentTimeMillis() }
    val notNow = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { notNow.requestFocus() } }
    val qr = remember { if (isTv) qrBitmap(PAYPAL_URL, 360).asImageBitmap() else null }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        DialogGlass()
        Column(Modifier.padding(24.dp).widthIn(max = 440.dp).fillMaxWidth().glassPanel(RoundedCornerShape(22.dp), blur = false).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Enjoying Stream Goat?", style = MaterialTheme.typography.headlineSmall)
            Text("It's free, with no ads. If it's useful to you, a small donation helps keep it going." +
                if (isTv) " Scan with your phone:" else "",
                style = MaterialTheme.typography.bodyMedium, color = Palette.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
            // TVs: the QR code to scan with a phone. Phones and tablets: buttons (you can't scan your own screen).
            if (isTv) {
                Image(qr!!, "PayPal QR code", Modifier.padding(top = 14.dp).size(200.dp).clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Color.White))
                Text("PayPal", style = MaterialTheme.typography.labelLarge, color = Palette.muted, modifier = Modifier.padding(top = 6.dp))
            }
            FlowRow(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Not now", null, primary = false, compact = true, modifier = Modifier.focusRequester(notNow)) { close() }
                if (!isTv) PillButton("Join Telegram", null, primary = false, compact = true) {
                    close()
                    com.lagradost.cloudstream3.CloudStreamApp.openBrowser(TELEGRAM_URL, context.findActivity())
                }
                PillButton(if (isTv) "Donate" else "Donate with PayPal", Icons.Filled.Favorite, compact = true) {
                    close()
                    com.lagradost.cloudstream3.CloudStreamApp.openBrowser(PAYPAL_URL, context.findActivity())
                }
            }
            Text("Shows once a week. Also in Settings → About.", style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

/**
 * The Telegram invite (new in 14.0.6): at start, on the first launch after installing or updating, and at the next
 * starts (at most once a day) until "Don't show again" is ticked or Join is pressed.
 */
object TelegramPrompt {
    var show by mutableStateOf(false)
    var shownThisStart = false

    fun due(now: Long = System.currentTimeMillis()): Boolean =
        !Settings.telegramPromptDone && now - Settings.telegramPromptAt >= 20L * 3600 * 1000
}

@Composable
fun TelegramPromptDialog() {
    LaunchedEffect(Unit) {
        if (TelegramPrompt.shownThisStart || !TelegramPrompt.due()) return@LaunchedEffect
        kotlinx.coroutines.delay(2_500)
        TelegramPrompt.shownThisStart = true
        Settings.telegramPromptAt = System.currentTimeMillis()
        TelegramPrompt.show = true
    }
    if (!TelegramPrompt.show) return
    val context = LocalContext.current
    var never by remember { mutableStateOf(false) }
    val close = { TelegramPrompt.show = false; if (never) Settings.telegramPromptDone = true }
    val join = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { join.requestFocus() } }
    val qr = remember { if (isTv) qrBitmap(TELEGRAM_URL, 360).asImageBitmap() else null }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        DialogGlass()
        Column(Modifier.padding(24.dp).widthIn(max = 440.dp).fillMaxWidth().glassPanel(RoundedCornerShape(22.dp), blur = false).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Join us on Telegram", style = MaterialTheme.typography.headlineSmall)
            Text("News about Stream Goat, test builds before they're released, and help when something doesn't work." +
                if (isTv) " Scan with your phone:" else "",
                style = MaterialTheme.typography.bodyMedium, color = Palette.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
            if (qr != null) Image(qr, "Telegram QR code", Modifier.padding(top = 14.dp).size(200.dp).clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Color.White))
            // "Don't show again": a row the remote can select (OK ticks it).
            Row(Modifier.padding(top = 12.dp).card(RoundedCornerShape(10.dp), focusScale = 1.02f) { never = !never }.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Checkbox(never, onCheckedChange = null,
                    colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = Palette.accent))
                Text("Don't show again", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
            }
            FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // The remote starts on Close (TVs) or Join (phones and tablets).
                PillButton(if (isTv) "Close" else "Not now", null, primary = false, compact = true,
                    modifier = if (isTv) Modifier.focusRequester(join) else Modifier) { close() }
                if (!isTv) PillButton("Join Telegram", null, compact = true, modifier = Modifier.focusRequester(join)) {
                    never = true; close()
                    com.lagradost.cloudstream3.CloudStreamApp.openBrowser(TELEGRAM_URL, context.findActivity())
                }
            }
            Text("Also in Settings → About.", style = MaterialTheme.typography.bodySmall, color = Palette.muted, modifier = Modifier.padding(top = 12.dp))
        }
    }
}
