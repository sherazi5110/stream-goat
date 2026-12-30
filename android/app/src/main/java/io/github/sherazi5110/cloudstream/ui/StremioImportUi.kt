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
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.StremioAccount
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * "Import from my Stremio account": a QR code to allow on a phone (no typing on a TV), or email and password.
 * The account's add-ons are installed here; nothing about the account is kept.
 */
@Composable
fun StremioImportDialog(onClose: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var withEmail by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf<StremioAccount.LinkCode?>(null) }
    var linkError by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    fun runImport(authKey: String, endSession: Boolean) {
        if (importing) return
        importing = true; error = null
        scope.launch {
            runCatching { StremioAccount.import(authKey, endSession) }
                .onSuccess { App.toast(it.summary()); onDone(); onClose() }
                .onFailure { error = it.message; importing = false }
        }
    }

    // The QR code, and waiting for it to be allowed (every 3 s, for up to 10 minutes; a new code after that).
    LaunchedEffect(withEmail, attempt) {
        if (withEmail) return@LaunchedEffect
        link = null; linkError = null
        val code = runCatching { StremioAccount.createLink() }.onFailure { linkError = it.message }.getOrNull() ?: return@LaunchedEffect
        link = code
        repeat(200) {
            delay(3000)
            StremioAccount.readLink(code.code)?.let { runImport(it, endSession = false); return@LaunchedEffect }
        }
        attempt++
    }

    SimpleDialog("Import from Stremio", onClose, extra = {
        PillButton(if (withEmail) "Use a QR code" else "Use email and password", null, primary = false, compact = true) {
            withEmail = !withEmail; error = null
        }
    }) {
        Hint("Your Stremio account's add-ons are added here. Stream Goat doesn't keep your sign-in or password.")
        when {
            importing -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                Spinner(Modifier.size(28.dp)); Text("  Adding your add-ons…", style = MaterialTheme.typography.bodyMedium)
            }
            withEmail -> EmailSignIn { email, password ->
                if (importing) return@EmailSignIn
                importing = true; error = null
                scope.launch {
                    val key = runCatching { StremioAccount.login(email, password) }.onFailure { error = it.message; importing = false }.getOrNull()
                    if (key != null) { importing = false; runImport(key, endSession = true) }
                }
            }
            else -> LinkBox(link, linkError)
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
    }
}

@Composable
private fun EmailSignIn(onSignIn: (String, String) -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    fun go() { if (email.isNotBlank() && password.isNotEmpty()) onSignIn(email, password) }
    OutlinedTextField(email, { email = it.trim() }, singleLine = true, label = { Text("Stremio email") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        modifier = Modifier.tvKeyboard().fillMaxWidth().padding(top = 10.dp))
    OutlinedTextField(password, { password = it }, singleLine = true, label = { Text("Password") },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { go() }),
        modifier = Modifier.tvKeyboard().fillMaxWidth().padding(top = 6.dp))
    PillButton("Sign in and import", null, compact = true, modifier = Modifier.padding(top = 10.dp)) { go() }
    Hint("Signed in with Google or Facebook on Stremio? Use the QR code instead.")
}

/** The page to allow this device on: a QR code on a TV, "open" on a phone. */
@Composable
private fun LinkBox(link: StremioAccount.LinkCode?, error: String?) {
    when {
        error != null -> Hint("$error")
        link == null -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
            Spinner(Modifier.size(28.dp)); Text("  Getting a code from Stremio…", style = MaterialTheme.typography.bodyMedium)
        }
        !isTv -> Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
            Text("Your code", style = MaterialTheme.typography.bodyMedium)
            Text(link.code, fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 3.sp, color = Palette.accentText)
            PillButton("Open Stremio's page", Icons.Filled.OpenInBrowser, compact = true) {
                runCatching { App.context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link.link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { App.toast("Open ${link.link} in a browser") }
            }
            Hint("Sign in to Stremio there and allow this device, then come back: this moves on by itself.")
        }
        else -> Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
            val qr = remember(link.link) { qrBitmap(link.link, 360).asImageBitmap() }
            Image(qr, "QR code for Stremio's sign-in page", Modifier.size(150.dp).background(Color.White, RoundedCornerShape(8.dp)).padding(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Scan the code with your phone, sign in to Stremio and allow this device.", style = MaterialTheme.typography.bodyMedium)
                Text("Code", style = MaterialTheme.typography.bodySmall, color = Palette.muted)
                Text(link.code, fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, letterSpacing = 3.sp, color = Palette.accentText)
                Hint("This screen moves on by itself.")
            }
        }
    }
}
