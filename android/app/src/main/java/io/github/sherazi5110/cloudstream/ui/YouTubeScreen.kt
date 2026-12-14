package io.github.sherazi5110.cloudstream.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import io.github.sherazi5110.cloudstream.YouTubeActivity

/** Opened once per app start straight away; after that the tab shows this page with the Open button. */
private object YouTubeTab { var opened = false }

/** The YouTube tab: YouTube's TV app without ads, in its own full-screen window. */
@Composable
fun YouTubeScreen() {
    val context = LocalContext.current
    fun open() = context.startActivity(Intent(context, YouTubeActivity::class.java))
    // On a TV it opens straight away; on a phone or tablet the note below comes first.
    val look = io.github.sherazi5110.cloudstream.Settings.youtubeLook
    val mobile = look == "phone" || (look == "auto" && !isTv)
    // The TV app opens straight away on a TV (in its own window, for the remote).
    LaunchedEffect(Unit) { if (isTv && !mobile && !YouTubeTab.opened) { YouTubeTab.opened = true; open() } }
    // Phones and tablets: YouTube inside the tab, under the app's bar.
    if (mobile) { YouTubeInline(); return }
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("YouTube", style = MaterialTheme.typography.headlineMedium)
        Text("YouTube's TV app, with its ads removed. To sign in, choose Sign in there: it shows a code to enter at " +
            "youtube.com/activate on your phone. Back goes back in YouTube; hold Back to come back here.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.muted, modifier = Modifier.widthIn(max = 560.dp))
        if (!isTv) Text("Made for Android TV. This is YouTube's TV app, built for a TV and a remote: on a phone or tablet it works, " +
            "but it isn't designed for touch (swipe to move, tap to pick). You can hide this tab in Settings → Appearance → Tabs.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.warning, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.widthIn(max = 560.dp).background(Palette.warning.copy(alpha = 0.14f), RoundedCornerShape(12.dp)).padding(14.dp))
        PillButton(if (isTv) "Open YouTube" else "Open anyway", Icons.Filled.PlayArrow) { open() }
        if (!isTv) PillButton("Hide this tab", null, primary = false) { io.github.sherazi5110.cloudstream.Settings.showYouTube = false; Nav.select(Tab.HOME) }
    }
}

/** The YouTube tab on phones and tablets: search and YouTube's own sections in the app's style, YouTube below. */
@Composable
private fun YouTubeInline() {
    val activity = LocalContext.current.findActivity() ?: return
    val yt = io.github.sherazi5110.cloudstream.YouTubeWeb
    androidx.compose.runtime.DisposableEffect(Unit) {
        io.github.sherazi5110.cloudstream.Music.pauseForVideo()
        onDispose { yt.pause() }
    }
    androidx.activity.compose.BackHandler(enabled = yt.fullScreen || yt.canGoBack) { yt.back() }
    var query by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    var menu by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val edge = if (isWide) 24.dp else 12.dp
    val sections = listOf("Home" to "https://m.youtube.com/", "Shorts" to "https://m.youtube.com/shorts", "Subscriptions" to "https://m.youtube.com/feed/subscriptions",
        "History" to "https://m.youtube.com/feed/history", "Playlists" to "https://m.youtube.com/feed/playlists")
    fun current(u: String): String? {
        val path = android.net.Uri.parse(u).path.orEmpty().trimEnd('/')
        return when {
            path.isEmpty() -> "Home"
            path.startsWith("/shorts") -> "Shorts"
            path.startsWith("/feed/subscriptions") -> "Subscriptions"
            path.startsWith("/feed/history") -> "History"
            path.startsWith("/feed/playlists") || path.startsWith("/feed/library") -> "Playlists"
            else -> null
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = edge, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            item {
                androidx.compose.material3.OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Search YouTube") },
                    leadingIcon = { androidx.compose.material3.Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(50),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { yt.search(query) }),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Palette.surface, focusedContainerColor = Palette.surface,
                        unfocusedBorderColor = Color.Transparent, focusedBorderColor = Palette.accent),
                    modifier = Modifier.widthIn(min = 260.dp, max = 420.dp))
            }
            val on = current(yt.url)
            sections.forEach { (name, address) -> item { Chip(name, on == name, compact = true) { yt.go(address) } } }
            item {
                androidx.compose.foundation.layout.Box {
                    if (yt.signedIn) Chip("You ▾", false, compact = true, icon = Icons.Filled.AccountCircle) { menu = true }
                    else Chip("Sign in", false, compact = true, icon = Icons.Filled.AccountCircle) { yt.signIn() }
                    androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                        listOf("Your account" to "https://m.youtube.com/feed/you", "Watch later" to "https://m.youtube.com/playlist?list=WL",
                            "Liked videos" to "https://m.youtube.com/playlist?list=LL").forEach { (label, address) ->
                            androidx.compose.material3.DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; yt.go(address) })
                        }
                        androidx.compose.material3.DropdownMenuItem(text = { Text("Sign out") }, onClick = { menu = false; yt.signOut() })
                    }
                }
            }
        }
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { yt.get(activity).also { (it.parent as? android.view.ViewGroup)?.removeView(it) } },
            onRelease = { (it.parent as? android.view.ViewGroup)?.removeView(it) },
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(Color.Black))
    }
}
