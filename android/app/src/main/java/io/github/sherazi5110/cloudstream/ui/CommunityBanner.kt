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

/**
 * "Join our Reddit community": shown once per version (on first install and after each update), unless turned off
 * with "Don't show again" (or Settings → About). Close (✕), Back or tapping outside hides it until the next version.
 */
object Community {
    const val URL = "https://www.reddit.com/r/StreamGoatplayer/"
    const val NAME = "r/StreamGoatplayer"
    /** Opened from Settings → About, whatever the settings say. */
    var forced by mutableStateOf(false)

    fun due(): Boolean = Settings.communityBanner && Settings.communitySeen != BuildConfig.VERSION_NAME
    fun seen() { Settings.communitySeen = BuildConfig.VERSION_NAME }
}

private val RedditOrange = Color(0xFFFF4500)

@Composable
fun CommunityBanner() {
    var show by remember { mutableStateOf(false) }
    // A moment after the app opens, and not over "Who's watching?" or a video.
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1500)
        // After the donation pop-up of this start has closed: never two pop-ups at once.
        snapshotFlow { Donate.done && !ProfileUi.picker && Nav.top !is Screen.Player && Nav.top !is Screen.WebPlayer }
            .collect { if (it && Community.due()) show = true }
    }
    if (!show && !Community.forced) return
    val context = LocalContext.current
    val tv = App.isTv
    fun close() { Community.seen(); show = false; Community.forced = false }
    fun never() { Settings.communityBanner = false; close(); App.toast("Hidden. Turn it back on in Settings → About") }
    fun open() {
        val ok = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Community.URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (ok) close() else App.toast("No browser here: scan the QR code with your phone")
    }
    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        DialogGlass()
        CommunityCard(tv, ::open, ::never, ::close)
    }
}

/** The banner itself (also drawn on its own for the screenshot tests). */
@Composable
fun CommunityCard(tv: Boolean, onOpen: () -> Unit, onNever: () -> Unit, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    // A moment first: the pop-up's window isn't ready at once, and the request failed (nothing was selected on TV).
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(60); runCatching { first.requestFocus() } }
    BoxWithConstraints(Modifier.padding(20.dp).widthIn(max = 760.dp).fillMaxWidth()) {
        val wide = tv || maxWidth > 560.dp
        val shape = RoundedCornerShape(26.dp)
        Box(
            Modifier.fillMaxWidth()
                .background(Brush.linearGradient(listOf(Color(0xFF0E1018), Color(0xFF151B2E), Color(0xFF2A1408))), shape)
                .border(1.dp, RedditOrange.copy(alpha = 0.45f), shape)
                // Scrolls on a small phone (or one on its side), where the buttons were cut off.
                .verticalScroll(rememberScrollState())
                .padding(if (wide) 28.dp else 20.dp)
        ) {
            val text: @Composable ColumnScope.() -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(40.dp)
                    Box(Modifier.padding(start = 10.dp).size(40.dp).background(RedditOrange, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Forum, null, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
                Text("Join our Reddit community", color = Color.White, fontWeight = FontWeight.ExtraBold,
                    fontSize = if (wide) 28.sp else 23.sp, lineHeight = 32.sp, modifier = Modifier.padding(top = 14.dp))
                Text(Community.NAME, color = RedditOrange, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(top = 4.dp))
                Text("Talk about features and performance, get help, share ideas and hear about new versions first.",
                    color = Color(0xFFC9D1E4), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                val buttons: @Composable () -> Unit = {
                    PillButton(if (tv) "Open on this TV" else "Open Reddit", Icons.Filled.OpenInNew, Modifier.focusRequester(first), compact = true) { onOpen() }
                    PillButton("Don't show again", null, primary = false, compact = true) { onNever() }
                }
                if (wide) Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { buttons() }
                else Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { buttons() }
                if (tv) Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    KeyHint("OK", "Select"); KeyHint("BACK", "Close")
                }
            }
            val qr: @Composable () -> Unit = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val bitmap = remember { qrBitmap(Community.URL, 420).asImageBitmap() }
                    Image(bitmap, "QR code for ${Community.NAME}",
                        Modifier.size(if (wide) 190.dp else 150.dp).background(Color.White, RoundedCornerShape(14.dp)).padding(8.dp))
                    Text("Scan with your phone", color = Color(0xFF9AA3B8), fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
            if (wide) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 24.dp), content = text); qr()
            } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.fillMaxWidth(), content = text)
                Spacer(Modifier.height(18.dp)); qr()
            }
            // ✕: tap it, or on TV press Back (it's also reachable with ↑ / →).
            Box(Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-10).dp).size(40.dp)
                .card(RoundedCornerShape(50)) { onClose() }.background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(50)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Close, "Close", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** A remote key drawn as a small key cap, with what it does. */
@Composable
internal fun KeyHint(key: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(key, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
        Text(label, color = Color(0xFF9AA3B8), fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
    }
}
