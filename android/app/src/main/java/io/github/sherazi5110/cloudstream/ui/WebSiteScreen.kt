package io.github.sherazi5110.cloudstream.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.Engine
import io.github.sherazi5110.cloudstream.PlaybackTrace
import io.github.sherazi5110.cloudstream.Sniffer
import io.github.sherazi5110.cloudstream.WebSites
import io.github.sherazi5110.cloudstream.WebSitesApi
import io.github.sherazi5110.cloudstream.WebSniffScript
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * One of "Your websites", open inside the app. The page works as in a browser (touch, mouse, and the remote moving
 * between its links), with what such sites use to trap people blocked: pop-up windows, jumps to other sites, opening
 * other apps and downloads. Whatever player the page uses, its videos are found (from what the page loads and from
 * the player itself, in every frame), read (a stream's qualities, audio languages, subtitles; a file's size), ads and
 * previews left out, and the best one offered: "Play in Stream Goat" plays it in the app's own player, with the
 * headers its server expects and the page's subtitles.
 */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface", "AddJavascriptInterface")
@Composable
fun WebSiteScreen(screen: Screen.WebSite) {
    val scope = rememberCoroutineScope()
    val found = remember { mutableStateListOf<WebSites.Found>() }
    val subs = remember { mutableStateListOf<WebSites.Sub>() }
    val hidden = remember { mutableStateListOf<String>() }      // parts of a stream already listed
    val frames = remember { mutableListOf<JavaScriptReplyProxy>() }
    var web by remember { mutableStateOf<WebView?>(null) }
    var title by remember { mutableStateOf(screen.name) }
    var blocked by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(WebSites.all().any { it.url == screen.url }) }
    val playFocus = remember { FocusRequester() }
    val shown = found.filter { it.score > 0 && it.url !in hidden }.sortedByDescending { it.score }
    LaunchedEffect(blocked) { if (blocked != null) { kotlinx.coroutines.delay(3500); blocked = null } }
    // TV: the first video found takes the remote's selection (OK plays it; Back returns to the page).
    LaunchedEffect(shown.isNotEmpty()) { if (isTv && shown.isNotEmpty()) runCatching { playFocus.requestFocus() } }

    BackHandler {
        val w = web
        if (w != null && w.canGoBack()) w.goBack() else Nav.back()
    }
    DisposableEffect(Unit) { onDispose { web?.apply { stopLoading(); loadUrl("about:blank"); destroy() } } }

    /** Reads a candidate (in the background): what a stream holds, how big a file is. */
    fun check(f: WebSites.Found) = scope.launch {
        val (hls, bytes) = withContext(Dispatchers.IO) {
            runCatching {
                val b = okhttp3.Request.Builder().url(f.url).apply { f.headers.forEach { (k, v) -> header(k, v) } }
                when (f.type) {
                    ExtractorLinkType.M3U8 -> com.lagradost.cloudstream3.app.baseClient.newCall(b.build()).execute()
                        .use { r -> Sniffer.readHls(r.body.string().take(400_000), f.url) to 0L }
                    ExtractorLinkType.VIDEO -> com.lagradost.cloudstream3.app.baseClient.newCall(b.head().build()).execute()
                        .use { r -> null to (r.header("Content-Length")?.toLongOrNull() ?: 0L) }
                    else -> null to 0L
                }
            }.getOrDefault(null to 0L)
        }
        hls?.takeIf { it.master }?.let { h -> h.parts.forEach { if (it !in hidden) hidden += it } }
        val i = found.indexOfFirst { it.url == f.url }
        if (i < 0) return@launch
        found[i] = f.copy(label = Sniffer.describe(f.type, hls, bytes, f.label), score = Sniffer.scoreAfter(f, hls, bytes, f.url in hidden), checked = true)
    }

    /** A video the page asked for or its player lists: kept once, then read. */
    fun offer(url: String, type: ExtractorLinkType, referer: String?, label: String?, pageTitle: String?) {
        if (found.any { it.url == url } || url.startsWith("blob:")) return
        val ua = web?.settings?.userAgentString
        val ref = referer?.takeIf { it.startsWith("http") } ?: web?.url ?: screen.url
        val headers = buildMap {
            put("Referer", ref)
            runCatching { android.net.Uri.parse(ref).let { put("Origin", "${it.scheme}://${it.host}") } }
            ua?.let { put("User-Agent", it) }
            CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }?.let { put("Cookie", it) }
        }
        val f = WebSites.Found(url, type, web?.url ?: screen.url, pageTitle?.takeIf { it.isNotBlank() } ?: title, ref, headers, WebSites.cleanLabel(label))
        found.add(f)
        if (f.score > 0) check(f)
    }

    fun offerSub(s: WebSites.Sub) { if (subs.none { it.url == s.url }) subs.add(s) }

    /** What the page's player told the script: its sources (with names) and subtitle tracks. */
    fun fromScript(message: String) {
        val o = runCatching { JSONObject(message) }.getOrNull() ?: return
        val frame = o.optString("frame")
        o.optJSONArray("sources")?.let { a ->
            for (i in 0 until a.length()) {
                val s = a.getJSONObject(i); val u = s.optString("url")
                if (!u.startsWith("http")) continue
                val t = s.optString("type").lowercase()
                val kind = WebSites.mediaKind(u) ?: when {
                    "hls" in t || "mpegurl" in t -> ExtractorLinkType.M3U8
                    "dash" in t -> ExtractorLinkType.DASH
                    t.startsWith("video/") -> ExtractorLinkType.VIDEO
                    else -> null
                } ?: continue
                offer(u, kind, frame, s.optString("label"), o.optString("title"))
            }
        }
        o.optJSONArray("subs")?.let { a ->
            for (i in 0 until a.length()) {
                val s = a.getJSONObject(i)
                val u = s.optString("url").takeIf { it.startsWith("http") } ?: continue
                offerSub(WebSites.Sub(u, s.optString("lang"), s.optString("label")))
            }
        }
    }

    fun play(f: WebSites.Found) {
        PlaybackTrace.note("web", "play ${f.type} found on one of Your websites (${f.label ?: "no name"}, ${subs.size} subtitles)")
        // One sound at a time: the page's own player stops.
        frames.forEach { runCatching { it.postMessage("pause") } }
        web?.evaluateJavascript("document.querySelectorAll('video,audio').forEach(function(v){v.pause()})", null)
        web?.onPause()
        scope.launch {
            val r = runCatching { WebSitesApi.load(WebSitesApi.data(f.copy(subs = subs.toList()))) }.getOrNull() ?: return@launch
            val p = Engine.playables(r).firstOrNull() ?: return@launch
            Playback.play(WebSitesApi, r, p)
        }
    }

    Column(Modifier.fillMaxSize().background(Palette.background).statusBarsPadding()) {
        // The bar: the site, the reminder that it's the person's own, Save (a pasted link), Reload and Close.
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(blocked ?: if (shown.isEmpty()) "Your website · not checked by Stream Goat · press play on the page and the video is found"
                    else "Your website · not checked by Stream Goat · pop-ups and other sites blocked",
                    style = MaterialTheme.typography.bodySmall, color = if (blocked != null) Palette.accent else Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!saved) IconAction(Icons.Filled.Add, "Save to Your websites") {
                WebSites.add(screen.name, screen.url)?.let { saved = true; App.toast("Saved to Your websites") }
            }
            IconAction(Icons.Filled.Refresh, "Reload") { found.clear(); subs.clear(); hidden.clear(); web?.reload() }
            IconAction(Icons.Filled.Close, "Close") { Nav.back() }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView({ c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = true
                    settings.loadWithOverviewMode = true; settings.useWideViewPort = true
                    // Sites that refuse in-app browsers see Chrome (the "wv" mark and WebView's version word removed).
                    settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(Regex("Version/[\\d.]+ "), "")
                    // window.open (pop-ups and pop-unders) asks for a new window: refused below.
                    settings.setSupportMultipleWindows(true)
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    // Players embedded from other sites need their own cookies.
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    isFocusable = true; isFocusableInTouchMode = true

                    // The player reader, in every frame (or, on an old WebView, the page itself after it loads).
                    val everyFrame = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
                        WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
                    if (everyFrame) {
                        WebViewCompat.addWebMessageListener(this, WebSniffScript.CHANNEL, setOf("*")) { _, message, _, _, reply ->
                            if (reply !in frames) frames += reply
                            message.data?.let { fromScript(it) }
                        }
                        WebViewCompat.addDocumentStartJavaScript(this, WebSniffScript.JS, setOf("*"))
                    } else {
                        addJavascriptInterface(object {
                            @android.webkit.JavascriptInterface fun postMessage(m: String) { post { fromScript(m) } }
                        }, "StreamGoatSniffFallback")
                    }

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
                        post { if (kind != null) offer(url, kind, this.url, null, null) else blocked = "Blocked a download" }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) {
                            if (url != null && url.startsWith("http")) WebSites.lastPage[screen.url] = url
                            if (!everyFrame) view.evaluateJavascript(WebSniffScript.JS, null)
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
                            // The frame that asked for it is the Referer its server expects (an embedded player's, often).
                            val ref = request.requestHeaders?.entries?.firstOrNull { it.key.equals("Referer", true) }?.value
                            WebSites.mediaKind(u)?.let { kind -> view.post { offer(u, kind, ref, null, null) } }
                            Sniffer.subtitleOf(u)?.let { s -> view.post { offerSub(s) } }
                            return null
                        }
                    }
                    loadUrl(WebSites.lastPage[screen.url] ?: screen.url)
                    requestFocus()
                    web = this
                }
            }, Modifier.fillMaxSize())
        }
        // The best video found: play it in the app's player (its timeline, audio languages, subtitles, the remote).
        shown.firstOrNull()?.let { best ->
            Row(Modifier.fillMaxWidth().background(Palette.surface).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(if (shown.size == 1) "Video found" else "${shown.size} videos found", style = MaterialTheme.typography.bodyMedium)
                    Text(listOfNotNull(best.label ?: "Reading it…", subs.size.takeIf { it > 0 }?.let { "$it subtitle${if (it > 1) "s" else ""}" }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                PillButton("Play in Stream Goat", Icons.Filled.PlayArrow, Modifier.focusRequester(playFocus), compact = true) { play(best) }
                if (shown.size > 1) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        PillButton("Others", null, primary = false, compact = true) { menu = true }
                        androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                            shown.forEachIndexed { i, f ->
                                androidx.compose.material3.DropdownMenuItem(text = { Text("${i + 1}. ${f.label ?: f.type.name} · ${PlaybackTrace.where(f.url)}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    onClick = { menu = false; play(f) })
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A pasted link, whatever it is: a video's own address (an .m3u8, .mpd, .mp4…) plays at once in the app's player; a
 * page opens in the site view (where a video it plays is found). False when it isn't a web address.
 */
fun openPastedLink(scope: kotlinx.coroutines.CoroutineScope, raw: String, name: String = ""): Boolean {
    val url = WebSites.normalize(raw) ?: return false
    val kind = WebSites.mediaKind(url)
    if (kind == null) { Nav.open(Screen.WebSite(url, name.trim().ifBlank { WebSites.host(url) ?: url })); return true }
    val title = name.trim().ifBlank { url.substringBefore('?').substringAfterLast('/').ifBlank { "Video" } }
    // Its own address: no page it came from (some servers refuse a Referer that is the video itself).
    val f = WebSites.Found(url, kind, "", title, "", emptyMap())
    scope.launch {
        val r = runCatching { WebSitesApi.load(WebSitesApi.data(f)) }.getOrNull() ?: return@launch
        Engine.playables(r).firstOrNull()?.let { Playback.play(WebSitesApi, r, it) }
    }
    return true
}
