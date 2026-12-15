package io.github.sherazi5110.cloudstream

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

/**
 * An invisible browser for "Your websites", never shown: it reads pages that are built by their scripts (or ask the
 * browser to wait first), and finds a title's videos the way a person's browser would load them, whatever player the
 * site uses. Pop-ups, jumps to other sites and other apps are refused, as in the extension itself.
 */
@SuppressLint("SetJavaScriptEnabled")
object SiteWeb {
    /** The browser's own identity, without the in-app mark some sites refuse ("; wv"). */
    @Volatile var userAgent: String? = null
        private set

    private fun make(blockOtherSites: String?, auto: Boolean, onSniff: ((String) -> Unit)? = null,
                     onRequest: ((String, String?) -> Unit)? = null, onFinished: ((WebView, String?) -> Unit)? = null): WebView =
        WebView(App.context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = !auto
            settings.setSupportMultipleWindows(true)
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.blockNetworkImage = true                   // pictures aren't needed to read a page or find a video
            settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(Regex("Version/[\\d.]+ "), "")
            userAgent = settings.userAgentString
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            if (onSniff != null && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
                WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                WebViewCompat.addWebMessageListener(this, WebSniffScript.CHANNEL, setOf("*")) { _, m, _, _, _ -> m.data?.let(onSniff) }
                if (auto) WebViewCompat.addDocumentStartJavaScript(this, WebSniffScript.AUTO, setOf("*"))
                WebViewCompat.addDocumentStartJavaScript(this, WebSniffScript.JS, setOf("*"))
            }
            webChromeClient = object : android.webkit.WebChromeClient() {
                override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message?) = false
            }
            setDownloadListener { url, _, _, mime, _ -> onRequest?.invoke(url, mime) }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val scheme = request.url.scheme?.lowercase()
                    if (scheme != "http" && scheme != "https") return true
                    return blockOtherSites != null && request.isForMainFrame && !WebSites.sameSite(request.url.toString(), blockOtherSites)
                }
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val ref = request.requestHeaders?.entries?.firstOrNull { it.key.equals("Referer", true) }?.value
                    onRequest?.invoke(request.url.toString(), ref)
                    return null
                }
                override fun onPageFinished(view: WebView, url: String?) { onFinished?.invoke(view, url) }
            }
        }

    /** A page's HTML after its scripts ran (null when it didn't load in [timeoutMs]). */
    suspend fun html(url: String, timeoutMs: Long = 20_000): String? = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val main = Handler(Looper.getMainLooper())
            var web: WebView? = null
            var done = false
            fun finish(result: String?) {
                if (done) return
                done = true
                web?.apply { stopLoading(); destroy() }; web = null
                if (cont.isActive) cont.resume(result)
            }
            // Read again and again until the page has its pictures and stops changing (sites built by their scripts
            // fill in a moment later), at most [timeoutMs]; the last reading counts.
            var reads = 0; var last = ""; var started = false
            fun read(view: WebView) {
                main.postDelayed({
                    if (done) return@postDelayed
                    view.evaluateJavascript("document.documentElement.outerHTML") { r ->
                        val h = runCatching { JSONArray("[$r]").getString(0) }.getOrNull().orEmpty()
                        reads++
                        val pictures = Regex("<img|background-image").findAll(h).count()
                        val settled = h.length > 2000 && h.length == last.length && (pictures >= 6 || reads >= 4)
                        last = h
                        if (settled || reads >= 14) finish(h.ifBlank { null }) else read(view)
                    }
                }, 1500)
            }
            web = make(blockOtherSites = url, auto = false, onFinished = { v, _ -> if (!started) { started = true; read(v) } })
            web?.loadUrl(url)
            main.postDelayed({ finish(last.ifBlank { null }) }, timeoutMs)
            cont.invokeOnCancellation { main.post { finish(null) } }
        }
    }

    /**
     * The videos a title's page plays, found as the player loads them (in every frame), each read (a stream's
     * qualities, audio and subtitles; a file's size), ads and parts left out, the best first; and the page's subtitles.
     */
    suspend fun videos(page: String, timeoutMs: Long = 25_000): Pair<List<WebSites.Found>, List<WebSites.Sub>> {
        val found = java.util.concurrent.CopyOnWriteArrayList<WebSites.Found>()
        val subs = java.util.concurrent.CopyOnWriteArrayList<WebSites.Sub>()
        fun offer(url: String, type: ExtractorLinkType, referer: String?, label: String?) {
            if (found.any { it.url == url } || url.startsWith("blob:")) return
            val ref = referer?.takeIf { it.startsWith("http") } ?: page
            val headers = buildMap {
                put("Referer", ref)
                runCatching { android.net.Uri.parse(ref).let { put("Origin", "${it.scheme}://${it.host}") } }
                userAgent?.let { put("User-Agent", it) }
                CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }?.let { put("Cookie", it) }
            }
            found += WebSites.Found(url, type, page, "", ref, headers, WebSites.cleanLabel(label))
        }
        val web = withContext(Dispatchers.Main) {
            make(blockOtherSites = page, auto = true,
                onSniff = { m -> runCatching { readScript(JSONObject(m), ::offer) { s -> if (subs.none { it.url == s.url }) subs += s } } },
                onRequest = { u, ref ->
                    WebSites.mediaKind(u)?.let { offer(u, it, ref, null) }
                    Sniffer.subtitleOf(u)?.let { s -> if (subs.none { it.url == s.url }) subs += s }
                }).also { it.loadUrl(page) }
        }
        try {
            // Wait for a video, then a little more for the rest (other qualities, a master playlist, subtitles).
            val start = System.currentTimeMillis()
            var firstAt = 0L
            while (System.currentTimeMillis() - start < timeoutMs) {
                delay(500)
                if (firstAt == 0L && found.any { it.score > 0 }) firstAt = System.currentTimeMillis()
                if (firstAt > 0 && System.currentTimeMillis() - firstAt > 4_000) break
            }
        } finally {
            withContext(Dispatchers.Main) { web.stopLoading(); web.destroy() }
        }
        return check(found.filter { it.score > 0 }) to subs.toList()
    }

    /** What the reader in the page said: its player's sources and subtitle tracks. */
    private fun readScript(o: JSONObject, offer: (String, ExtractorLinkType, String?, String?) -> Unit, sub: (WebSites.Sub) -> Unit) {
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
                offer(u, kind, frame, s.optString("label"))
            }
        }
        o.optJSONArray("subs")?.let { a ->
            for (i in 0 until a.length()) {
                val s = a.getJSONObject(i)
                val u = s.optString("url").takeIf { it.startsWith("http") } ?: continue
                sub(WebSites.Sub(u, s.optString("lang"), s.optString("label")))
            }
        }
    }

    /** Reads each candidate (a stream's master playlist and contents, a file's size), hides the parts, best first. */
    private suspend fun check(list: List<WebSites.Found>): List<WebSites.Found> = withContext(Dispatchers.IO) {
        val hidden = HashSet<String>()
        val read = list.map { f ->
            val (hls, bytes) = runCatching {
                val b = okhttp3.Request.Builder().url(f.url).apply { f.headers.forEach { (k, v) -> header(k, v) } }
                when (f.type) {
                    ExtractorLinkType.M3U8 -> com.lagradost.cloudstream3.app.baseClient.newCall(b.build()).execute()
                        .use { r -> Sniffer.readHls(r.body.string().take(400_000), f.url) to 0L }
                    ExtractorLinkType.VIDEO -> com.lagradost.cloudstream3.app.baseClient.newCall(b.head().build()).execute()
                        .use { r -> null to (r.header("Content-Length")?.toLongOrNull() ?: 0L) }
                    else -> null to 0L
                }
            }.getOrDefault(null to 0L)
            hls?.takeIf { it.master }?.let { hidden += it.parts }
            Triple(f, hls, bytes)
        }
        read.map { (f, hls, bytes) -> f.copy(label = Sniffer.describe(f.type, hls, bytes, f.label), score = Sniffer.scoreAfter(f, hls, bytes, f.url in hidden), checked = true) }
            .filter { it.score > 0 }.sortedByDescending { it.score }
    }
}
