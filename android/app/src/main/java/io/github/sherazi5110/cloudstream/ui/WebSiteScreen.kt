package io.github.sherazi5110.cloudstream.ui

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.Engine
import io.github.sherazi5110.cloudstream.PlaybackTrace
import io.github.sherazi5110.cloudstream.WebSites
import io.github.sherazi5110.cloudstream.WebSitesApi
import kotlinx.coroutines.launch

/**
 * One of "Your websites", open inside the app. The page works as in a browser (touch, mouse, and the remote moving
 * between its links), with what such sites use to trap people blocked: pop-up windows, jumps to other sites, opening
 * other apps and downloads. When the page starts a video, "Play in Stream Goat" plays it in the app's own player.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebSiteScreen(screen: Screen.WebSite) {
    val scope = rememberCoroutineScope()
    val found = remember { mutableStateListOf<WebSites.Found>() }
    var web by remember { mutableStateOf<WebView?>(null) }
    var title by remember { mutableStateOf(screen.name) }
    var blocked by remember { mutableStateOf<String?>(null) }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(blocked) { if (blocked != null) { kotlinx.coroutines.delay(3500); blocked = null } }
    // TV: the first video found takes the remote's selection (OK plays it; Back returns to the page).
    LaunchedEffect(found.size > 0) { if (isTv && found.isNotEmpty()) runCatching { playFocus.requestFocus() } }

    BackHandler {
        val w = web
        if (w != null && w.canGoBack()) w.goBack() else Nav.back()
    }
    DisposableEffect(Unit) { onDispose { web?.apply { stopLoading(); loadUrl("about:blank"); destroy() } } }

    fun play(f: WebSites.Found) {
        PlaybackTrace.note("web", "play ${f.type} found on one of Your websites")
        web?.onPause()
        scope.launch {
            val data = WebSitesApi.data(f)
            val r = runCatching { WebSitesApi.load(data) }.getOrNull() ?: return@launch
            val p = Engine.playables(r).firstOrNull() ?: return@launch
            Playback.play(WebSitesApi, r, p)
        }
    }

    Column(Modifier.fillMaxSize().background(Palette.background).statusBarsPadding()) {
        // The bar: the site, the reminder that it's the person's own, Reload and Close.
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(blocked ?: "Your website · not checked by Stream Goat · pop-ups and other sites blocked",
                    style = MaterialTheme.typography.bodySmall, color = if (blocked != null) Palette.accent else Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconAction(Icons.Filled.Refresh, "Reload") { web?.reload() }
            IconAction(Icons.Filled.Close, "Close") { Nav.back() }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView({ c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = true
                    // window.open (pop-ups and pop-unders) asks for a new window: refused below.
                    settings.setSupportMultipleWindows(true)
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    isFocusable = true; isFocusableInTouchMode = true
                    webChromeClient = object : android.webkit.WebChromeClient() {
                        override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message?): Boolean {
                            post { blocked = "Blocked a pop-up window" }
                            return false
                        }
                        override fun onReceivedTitle(view: WebView?, t: String?) { if (!t.isNullOrBlank()) post { title = t } }
                    }
                    setDownloadListener { url, _, _, mime, _ ->
                        // A video offered as a download plays instead; anything else (apps, files) is refused.
                        val kind = WebSites.mediaKind(url, mime)
                        post {
                            if (kind != null) found.add(0, WebSites.Found(url, kind, this.url ?: screen.url, title))
                            else blocked = "Blocked a download"
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) {
                            if (url != null && url.startsWith("http")) WebSites.lastPage[screen.url] = url
                        }

                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val u = request.url.toString()
                            val scheme = request.url.scheme?.lowercase()
                            if (scheme != "http" && scheme != "https") { blocked = "Blocked opening another app"; return true }
                            if (request.isForMainFrame && !WebSites.sameSite(u, screen.url)) {
                                blocked = "Blocked a jump to ${WebSites.host(u) ?: "another site"}"
                                return true
                            }
                            return false
                        }

                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                            val u = request.url.toString()
                            val kind = WebSites.mediaKind(u)
                            if (kind != null) view.post {
                                // One per address; a stream's master playlist comes first, so its later parts aren't listed.
                                val fresh = found.none { it.url == u }
                                if (fresh && (kind != ExtractorLinkTypeM3U8 || found.count { it.type == ExtractorLinkTypeM3U8 } < 3))
                                    found.add(WebSites.Found(u, kind, view.url ?: screen.url, title))
                            }
                            return null
                        }
                    }
                    loadUrl(WebSites.lastPage[screen.url] ?: screen.url)
                    requestFocus()
                    web = this
                }
            }, Modifier.fillMaxSize())
        }
        // A video found: play it in the app's player (with its timeline, subtitles and the remote's controls).
        found.firstOrNull()?.let { first ->
            Row(Modifier.fillMaxWidth().background(Palette.surface).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (found.size == 1) "Video found on this page" else "${found.size} videos found on this page",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                PillButton("Play in Stream Goat", Icons.Filled.PlayArrow, Modifier.focusRequester(playFocus), compact = true) { play(first) }
                if (found.size > 1) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        PillButton("Others", null, primary = false, compact = true) { menu = true }
                        androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                            found.forEachIndexed { i, f ->
                                androidx.compose.material3.DropdownMenuItem(text = { Text("${i + 1}. ${f.type.name} · ${PlaybackTrace.where(f.url)}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    onClick = { menu = false; play(f) })
                            }
                        }
                    }
                }
            }
        }
    }
}

private val ExtractorLinkTypeM3U8 = com.lagradost.cloudstream3.utils.ExtractorLinkType.M3U8
