package io.github.sherazi5110.cloudstream.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.BuildConfig
import io.github.sherazi5110.cloudstream.Settings
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

/** The donation pop-up: shown once every time the app starts (no setting turns it off). */
object Donate {
    const val URL = "https://buymeacoffee.com/syedalihamza"
    /** Closed in this run of the app: it doesn't come back until the next start, and the Reddit banner may show. */
    var done by mutableStateOf(false)
}

private val CoffeeGold = Color(0xFFFFC94D)

@Composable
fun DonateBanner() {
    var show by remember { mutableStateOf(false) }
    // A moment after the app opens, not over "Who's watching?" or a video.
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1200)
        snapshotFlow { !ProfileUi.picker && Nav.top !is Screen.Player && Nav.top !is Screen.WebPlayer && Nav.top !is Screen.YtWatch }
            .collect { if (it && !Donate.done) show = true }
    }
    if (!show) return
    val context = LocalContext.current
    fun close() { Donate.done = true; show = false }
    fun open() {
        val ok = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Donate.URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (ok) close() else App.toast("No browser here: scan the QR code with your phone")
    }
    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        DialogGlass()
        DonateCard(App.isTv, ::open, ::close)
    }
}

/** The pop-up itself (also drawn on its own for the screenshot tests). */
@Composable
fun DonateCard(tv: Boolean, onDonate: () -> Unit, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    // A moment first: the pop-up's window isn't ready at once, and the request failed (nothing was selected on TV).
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(60); runCatching { first.requestFocus() } }
    BoxWithConstraints(Modifier.padding(20.dp).widthIn(max = 760.dp).fillMaxWidth()) {
        val wide = tv || maxWidth > 560.dp
        val shape = RoundedCornerShape(26.dp)
        Box(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(Color(0xFF120B06), Color(0xFF2A1A0B), Color(0xFF3C1018))), shape)
                .border(1.dp, CoffeeGold.copy(alpha = 0.5f), shape)
                // Scrolls on a small phone (or one on its side), where the buttons were cut off.
                .verticalScroll(rememberScrollState())
                .padding(if (wide) 28.dp else 20.dp)
        ) {
            val text: @Composable ColumnScope.() -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(40.dp)
                    Box(Modifier.padding(start = 10.dp).size(40.dp).background(CoffeeGold, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                        Text("☕", fontSize = 20.sp)
                    }
                }
                Text("Keep Stream Goat free", color = Color.White, fontWeight = FontWeight.ExtraBold,
                    fontSize = if (wide) 28.sp else 23.sp, lineHeight = 32.sp, modifier = Modifier.padding(top = 14.dp))
                Text("Buy me a coffee", color = CoffeeGold, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(top = 4.dp))
                Text("Stream Goat is free, has no ads and is made by one person in their spare time. " +
                    "If it's part of your day, a coffee keeps new features and fixes coming.",
                    color = Color(0xFFE6D8C8), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                val buttons: @Composable () -> Unit = {
                    PillButton("☕  Donate now", null, Modifier.focusRequester(first), compact = true) { onDonate() }
                    PillButton("Maybe later", null, primary = false, compact = true) { onClose() }
                }
                if (wide) Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { buttons() }
                else Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { buttons() }
                if (tv) Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    KeyHint("OK", "Select"); KeyHint("BACK", "Close")
                }
            }
            val qr: @Composable () -> Unit = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val bitmap = remember { qrBitmap(Donate.URL, 420).asImageBitmap() }
                    Image(bitmap, "QR code for the donation page",
                        Modifier.size(if (wide) 190.dp else 150.dp).background(Color.White, RoundedCornerShape(14.dp)).padding(8.dp))
                    Text("Scan with your phone", color = Color(0xFFB9A994), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
            if (wide) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 24.dp), content = text); qr()
            } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.fillMaxWidth(), content = text)
                Spacer(Modifier.height(18.dp)); qr()
            }
            Box(Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-10).dp).size(40.dp)
                .card(RoundedCornerShape(50)) { onClose() }.background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(50)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, "Close", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }
}
