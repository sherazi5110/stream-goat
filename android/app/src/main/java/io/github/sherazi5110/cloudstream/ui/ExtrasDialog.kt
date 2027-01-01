// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.Extras

/** "Unlock premium features": join the Telegram channel, and enter the key pinned there. */
object ExtrasUi {
    var show by mutableStateOf(false)
        private set
    private var then: (() -> Unit)? = null

    /** Does [action] when the extras are open; else asks for the key first and does it after. */
    fun use(action: () -> Unit) { if (Extras.open) action() else { then = action; show = true } }
    fun ask() { then = null; show = true }
    internal fun close(unlocked: Boolean) { show = false; val t = then; then = null; if (unlocked) t?.invoke() }
}

@Composable
fun ExtrasDialog() {
    if (!ExtrasUi.show) return
    val context = LocalContext.current
    var code by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { first.requestFocus() } }
    val qr = remember { if (isTv) qrBitmap(TELEGRAM_URL, 360).asImageBitmap() else null }
    fun unlock() { if (Extras.unlock(code)) { App.toast("Premium features unlocked. Thank you!"); ExtrasUi.close(true) } else wrong = true }
    Dialog(onDismissRequest = { ExtrasUi.close(false) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        DialogGlass()
        Column(Modifier.padding(16.dp).widthIn(max = 460.dp).fillMaxWidth().glassPanel(RoundedCornerShape(22.dp), blur = false).verticalScroll(rememberScrollState()).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Unlock premium features", style = MaterialTheme.typography.headlineSmall)
            Text("Free: join our Telegram channel and enter the key pinned there. Once is enough.", style = MaterialTheme.typography.bodyMedium, color = Palette.muted,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
            Column(Modifier.padding(top = 12.dp).fillMaxWidth()) { Extras.Extra.entries.forEach { Text("•  " + it.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp)) } }
            if (qr != null) Image(qr, "Telegram QR code", Modifier.padding(top = 12.dp).size(150.dp).clip(RoundedCornerShape(12.dp)).background(Color.White))
            else PillButton("Join Telegram", null, modifier = Modifier.padding(top = 14.dp).focusRequester(first)) {
                com.lagradost.cloudstream3.CloudStreamApp.openBrowser(TELEGRAM_URL, context.findActivity())
            }
            OutlinedTextField(code, { code = it.take(40); wrong = false }, singleLine = true, isError = wrong, label = { Text("Key") }, placeholder = { Text("GOAT-XXXX-XXXX-XXXX") },
                supportingText = if (wrong) ({ Text("That key isn't right. Check the pinned message.") }) else null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { unlock() }), modifier = Modifier.padding(top = 12.dp).tvKeyboard().remoteStop().fillMaxWidth())
            FlowRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Not now", null, primary = false, compact = true, modifier = if (isTv) Modifier.focusRequester(first) else Modifier) { ExtrasUi.close(false) }
                PillButton("Unlock", null, compact = true) { unlock() }
            }
        }
    }
}

/** The small lock on something the key opens. */
@Composable
internal fun BoxScope.LockBadge() {
    if (!Extras.open) Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp).background(Color.Black.copy(alpha = 0.65f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.Lock, "Locked", tint = Color.White, modifier = Modifier.size(12.dp))
    }
}

/** What a locked page shows: what it is, and the way to open it. */
@Composable
internal fun LockedCard(title: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier.widthIn(max = 460.dp).fillMaxWidth().background(Palette.pane(0.6f), RoundedCornerShape(24.dp)).padding(horizontal = 24.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(60.dp).background(Palette.accent.copy(alpha = 0.18f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Lock, null, tint = Palette.accentText, modifier = Modifier.size(28.dp))
        }
        Text("$title is locked", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        PillButton("Unlock", Icons.Filled.Lock, modifier = Modifier.padding(top = 18.dp)) { ExtrasUi.ask() }
    }
}

private const val WHERE = "It opens with the free key pinned in our Telegram channel."

/** A tab the key opens: the page itself once it was entered. */
@Composable
internal fun LockedTab(tab: Tab, page: @Composable () -> Unit) {
    if (Extras.open) return page()
    val card: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 24.dp + LocalBottomInset.current), contentAlignment = Alignment.Center) { LockedCard(tab.label, WHERE) }
    }
    if (isWide || isTv) card()
    else PhonePage(Unit, header = { if (tab == Tab.SPORTS) PhoneTitles(BarSpot.LIVE) else PhoneTitle(tab.label) }) { card() }
}

/** Settings → Appearance while it's locked; what everyone needs to read and use the app follows it. */
@Composable
internal fun LockedAppearance() = Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) { LockedCard("Appearance", "Themes, fonts and backgrounds open with the free key pinned in our Telegram channel. What you already chose stays.") }
