package io.github.sherazi5110.cloudstream.ui

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.Cloud
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.Debrid
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Settings → Metadata & integrations → Debrid service: pick Real-Debrid, TorBox, AllDebrid or Premiumize, then sign in with a code
 * shown here (opened on a phone: no typing with the remote) or with the account's API key. Signed in, torrent sources
 * play through that account. See [Debrid].
 */
@Composable
internal fun DebridSettings() {
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) { val off = Debrid.onChange { version++ }; onDispose { off() } }
    Heading("Debrid service")
    val active = remember(version) { Debrid.active }
    val kind = remember(version) { Debrid.kind }
    if (active && kind != null) SignedIn(kind, version) else SignInChooser()
}

@Composable
private fun SignedIn(kind: Debrid.Kind, version: Int) {
    var account by remember(version) { mutableStateOf<Debrid.Account?>(null) }
    var error by remember(version) { mutableStateOf<String?>(null) }
    LaunchedEffect(version) { runCatching { Debrid.account() }.onSuccess { account = it }.onFailure { error = it.message } }
    val a = account
    Text(kind.label + (a?.name?.let { " · $it" } ?: ""), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
    when {
        error != null -> Hint("Couldn't check the account: $error")
        a == null -> Hint("Checking the account…")
        !a.premium -> Hint("This account isn't premium right now, so most torrents won't play through it.")
        else -> Hint("Premium" + (a.expires?.let { " until " + java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(it)) } ?: ""))
    }
    Hint("Torrent sources (Torrentio and other add-ons, magnet links) now play through ${kind.label}: ones marked ⚡ Cached start " +
        "right away, others first download there. Nothing is shared from this device.")
    Row(Modifier.padding(top = 6.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
        PillButton("Cloud library", Icons.Filled.Cloud, compact = true) { Nav.open(Screen.CloudLibrary) }
        PillButton("Sign out", Icons.Filled.Logout, primary = false, compact = true) { Debrid.signOut() }
    }
    Hint("Cloud library: what's already on your ${kind.label} account (torrents you added" +
        (if (kind == Debrid.Kind.TORBOX) ", Usenet and web downloads" else "") + "), to play straight away.")
    DebridOptions()
}

/** Prepare links and the torrent result rules (from Nuvio's debrid settings). */
@Composable
private fun DebridOptions() {
    Heading("Prepare links")
    var prepare by remember { mutableIntStateOf(io.github.sherazi5110.cloudstream.Settings.debridPrepare) }
    Hint("Gets the stream of the next ⚡ cached sources ready while one plays, so choosing another (or moving on when one fails) " +
        "starts at once. Services limit how many links you make, so keep this low.")
    ChoiceChips(listOf(0, 1, 2, 3), { if (it == 0) "Off" else if (it == 1) "1 source" else "$it sources" }, { it == prepare }) {
        prepare = it; io.github.sherazi5110.cloudstream.Settings.debridPrepare = it
    }

    Heading("Torrent results")
    var onlyCached by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Settings.debridOnlyCached) }
    SwitchRow("Only ⚡ cached", "Hide torrents the service says aren't ready (they'd have to download there first).", onlyCached) {
        onlyCached = it; io.github.sherazi5110.cloudstream.Settings.debridOnlyCached = it
    }
    var hideCam by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Settings.debridHideCam) }
    SwitchRow("Hide cinema recordings", "CAM, TS and screener copies.", hideCam) {
        hideCam = it; io.github.sherazi5110.cloudstream.Settings.debridHideCam = it
    }
    Text("Order", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
    var sort by remember { mutableStateOf(io.github.sherazi5110.cloudstream.Settings.debridSort) }
    ChoiceChips(listOf("best", "largest", "smallest"), { when (it) { "largest" -> "Largest first"; "smallest" -> "Smallest first"; else -> "Best quality first" } },
        { it == sort }) { sort = it; io.github.sherazi5110.cloudstream.Settings.debridSort = it }
    Text("Largest size", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
    var maxGb by remember { mutableIntStateOf(io.github.sherazi5110.cloudstream.Settings.debridMaxGb) }
    ChoiceChips(listOf(0, 2, 5, 10, 20, 40), { if (it == 0) "Any" else "Up to $it GB" }, { it == maxGb }) {
        maxGb = it; io.github.sherazi5110.cloudstream.Settings.debridMaxGb = it
    }
    Text("Per resolution", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
    var perRes by remember { mutableIntStateOf(io.github.sherazi5110.cloudstream.Settings.debridPerResolution) }
    ChoiceChips(listOf(0, 1, 2, 3, 5), { if (it == 0) "No limit" else "$it each" }, { it == perRes }) {
        perRes = it; io.github.sherazi5110.cloudstream.Settings.debridPerResolution = it
    }
    Text("How many", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
    var max by remember { mutableIntStateOf(io.github.sherazi5110.cloudstream.Settings.debridMaxResults) }
    ChoiceChips(listOf(0, 5, 10, 20, 40), { if (it == 0) "All" else "$it" }, { it == max }) {
        max = it; io.github.sherazi5110.cloudstream.Settings.debridMaxResults = it
    }
    Hint("Direct sources aren't affected. Sizes come from the sources' descriptions (Torrentio's 💾).")
}

@Composable
private fun SignInChooser() {
    var chosen by remember { mutableStateOf<Debrid.Kind?>(null) }
    Hint("Have a Real-Debrid, TorBox, AllDebrid or Premiumize account? Sign in and torrent sources play through it as normal " +
        "streams: fast, nothing shared from this device and no torrent streaming needed.")
    ChoiceChips(Debrid.Kind.entries.toList(), { it.label }, { it == chosen }) { chosen = if (chosen == it) null else it }
    chosen?.let { k -> androidx.compose.runtime.key(k) { SignInFor(k) } }
}

@Composable
private fun SignInFor(kind: Debrid.Kind) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf<Debrid.Code?>(null) }
    var waiting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var key by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }

    // Waits for the code to be entered on the phone, asking the service every few seconds.
    LaunchedEffect(code) {
        val c = code ?: return@LaunchedEffect
        val until = System.currentTimeMillis() + c.expiresInSeconds * 1000L
        while (System.currentTimeMillis() < until) {
            delay(c.intervalSeconds * 1000L)
            val r = runCatching { Debrid.finishCode(kind, c) }
            r.exceptionOrNull()?.let {
                if (it is kotlinx.coroutines.CancellationException) throw it
                // A network hiccup while the code is being entered: keep waiting. The service's own "no" ends it.
                if (it !is Debrid.Problem) return@let
                error = it.message; code = null; return@LaunchedEffect
            }
            r.getOrNull()?.let { App.toast("Signed in to ${kind.label}"); return@LaunchedEffect }
        }
        code = null; error = "The code expired. Get a new one."
    }

    if (kind.codeSignIn) {
        val c = code
        if (c == null) PillButton(if (waiting) "Getting a code…" else "Sign in with a code", Icons.Filled.QrCode, compact = true,
            modifier = Modifier.padding(top = 8.dp)) {
            if (waiting) return@PillButton
            waiting = true; error = null
            scope.launch {
                runCatching { Debrid.startCode(kind) }.onSuccess { code = it }.onFailure { error = it.message }
                waiting = false
            }
        } else CodeBox(kind, c)
    }

    Text(if (kind.codeSignIn) "Or paste your API key" else "Your API key", style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(top = 12.dp))
    fun save() {
        if (key.isBlank() || checking) return
        checking = true; error = null
        scope.launch {
            runCatching { Debrid.signInWithKey(kind, key) }
                .onSuccess { App.toast("Signed in to ${kind.label}") }
                .onFailure { error = it.message }
            checking = false
        }
    }
    OutlinedTextField(key, { key = it.trim() }, singleLine = true, label = { Text("${kind.label} API key") },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }),
        supportingText = { Text("Find it at ${kind.keyPage}") },
        modifier = Modifier.tvKeyboard().remoteStop().fillMaxWidth().padding(top = 4.dp))
    PillButton(if (checking) "Checking…" else "Sign in with this key", null, compact = true, modifier = Modifier.padding(top = 6.dp)) { save() }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
}

/** The code to enter on the service's page: a QR code on a TV, "copy and open" on a phone. */
@Composable
private fun CodeBox(kind: Debrid.Kind, c: Debrid.Code) {
    val page = c.url.removePrefix("https://").removePrefix("www.")
    if (!isTv) Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        Text("Your code", style = MaterialTheme.typography.bodyMedium)
        Text(c.code, fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 3.sp, color = Palette.accentText)
        PillButton("Copy the code and open ${kind.label}", Icons.Filled.OpenInBrowser, compact = true) {
            runCatching {
                (App.context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(android.content.ClipData.newPlainText("${kind.label} code", c.code))
                App.context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(c.directUrl ?: c.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { App.toast("Open $page in a browser and enter ${c.code}") }
        }
        Hint("Sign in there and allow Stream Goat, then come back: this screen moves on by itself.")
    } else Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        val target = c.directUrl ?: c.url
        val qr = remember(target) { qrBitmap(target, 360).asImageBitmap() }
        Image(qr, "QR code for $page", Modifier.size(150.dp).background(Color.White, RoundedCornerShape(8.dp)).padding(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Scan the code with your phone, or open", style = MaterialTheme.typography.bodyMedium)
            Text(page, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("and enter this code:", style = MaterialTheme.typography.bodyMedium)
            Text(c.code, fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 3.sp, color = Palette.accentText)
            Hint("Then allow Stream Goat. This screen moves on by itself.")
        }
    }
}
