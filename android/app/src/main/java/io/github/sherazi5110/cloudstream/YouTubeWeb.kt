package io.github.sherazi5110.cloudstream

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * YouTube's phone site inside the YouTube tab (not a window of its own), with its ads removed. One web view per app
 * window, kept while you switch tabs, so YouTube stays where you left it; its sign-in and history stay in the web
 * view's own storage (cookies kept between app starts).
 */
object YouTubeWeb {
    const val HOME = "https://m.youtube.com/"
    private val blockedHosts = setOf("googleads.g.doubleclick.net", "pagead2.googlesyndication.com", "static.doubleclick.net",
        "www.googleadservices.com", "ad.doubleclick.net", "securepubads.g.doubleclick.net", "imasdk.googleapis.com")
    private var orientationBefore = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    private var web: WebView? = null
    private var owner: Activity? = null
    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null

    /** The address showing, whether Back can go back in YouTube, and whether a video is full screen. */
    var url by mutableStateOf(HOME)
        private set
    var canGoBack by mutableStateOf(false)
        private set
    var fullScreen by mutableStateOf(false)
        private set
    var signedIn by mutableStateOf(false)
        private set

    fun get(activity: Activity): WebView {
        web?.takeIf { owner === activity }?.let { return it }
        web?.destroy()
        owner = activity
        return build(activity).also { web = it; it.loadUrl(HOME) }
    }

    fun go(address: String) { web?.loadUrl(address) }
    fun search(q: String) { if (q.isNotBlank()) go("https://m.youtube.com/results?search_query=" + java.net.URLEncoder.encode(q.trim(), "UTF-8")) }
    fun back() { if (fullScreen) exitFullScreen() else web?.goBack() }

    /** Leaving the tab: the video stops and the sign-in is saved. */
    fun pause() {
        web?.evaluateJavascript("document.querySelectorAll('video').forEach(function(v){v.pause()})", null)
        CookieManager.getInstance().flush()
    }

    fun signIn() = go("https://accounts.google.com/ServiceLogin?service=youtube&passive=true&continue=" +
        java.net.URLEncoder.encode("https://m.youtube.com/signin?action_handle_signin=true&app=m&next=https%3A%2F%2Fm.youtube.com%2F", "UTF-8"))

    fun signOut() {
        CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush(); web?.post { checkSignedIn(); go(HOME) } }
        web?.clearCache(false)
    }

    private fun checkSignedIn() {
        val c = CookieManager.getInstance().getCookie("https://m.youtube.com").orEmpty()
        signedIn = "LOGIN_INFO=" in c || "SAPISID=" in c || "__Secure-3PSID=" in c
    }

    private fun exitFullScreen() { customCallback?.onCustomViewHidden() }

    @SuppressLint("SetJavaScriptEnabled")
    private fun build(activity: Activity): WebView = WebView(activity).apply {
        // See-through: the app's background shows behind YouTube (inline.js clears YouTube's own).
        setBackgroundColor(Color.TRANSPARENT)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        // Google refuses to sign in "embedded browsers": the web view's own markers ("; wv", "Version/4.0") are left out.
        settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(Regex("Version/[\\d.]+ "), "")
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        val script = listOf("youtube/adblock.js", "youtube/inline.js")
            .joinToString("\n") { runCatching { activity.assets.open(it).bufferedReader().readText() }.getOrDefault("") }.trim()
        if (script.isNotEmpty() && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT))
            WebViewCompat.addDocumentStartJavaScript(this, script, setOf("https://www.youtube.com", "https://youtube.com", "https://m.youtube.com"))
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val host = request.url.host.orEmpty(); val path = request.url.path.orEmpty()
                if (host in blockedHosts || path.startsWith("/pagead/") || path.startsWith("/api/stats/ads") || path.startsWith("/ptracking"))
                    return WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))
                return null
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme.orEmpty()
                return scheme != "http" && scheme != "https"
            }
            override fun onPageStarted(view: WebView, address: String?, favicon: android.graphics.Bitmap?) {
                if (script.isNotEmpty() && !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) view.evaluateJavascript(script, null)
            }
            override fun doUpdateVisitedHistory(view: WebView, address: String?, isReload: Boolean) {
                address?.let { this@YouTubeWeb.url = it }
                canGoBack = view.canGoBack()
                checkSignedIn()
            }
            override fun onPageFinished(view: WebView, address: String?) { checkSignedIn(); CookieManager.getInstance().flush() }
        }
        webChromeClient = object : WebChromeClient() {
            // A video full screen: over the whole app window, with the system bars hidden.
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                val decor = activity.window.decorView as? FrameLayout ?: return callback.onCustomViewHidden()
                customView = view; customCallback = callback
                view.setBackgroundColor(Color.BLACK)
                decor.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                // Phones turn sideways for a video; tablets and TVs keep how they're held.
                orientationBefore = activity.requestedOrientation
                if (!App.isTv && activity.resources.configuration.smallestScreenWidthDp < 600)
                    activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                WindowCompat.getInsetsController(activity.window, decor).hide(WindowInsetsCompat.Type.systemBars())
                fullScreen = true
            }
            override fun onHideCustomView() {
                val decor = activity.window.decorView as? FrameLayout
                customView?.let { decor?.removeView(it) }
                customView = null; customCallback = null
                decor?.let { WindowCompat.getInsetsController(activity.window, it).show(WindowInsetsCompat.Type.systemBars()) }
                activity.requestedOrientation = orientationBefore
                fullScreen = false
            }
        }
        // Turning the screen: YouTube redraws for the new width. If its page stays on grey placeholders, load it again.
        addOnLayoutChangeListener { v, l, t, r, b, ol, ot, or, ob ->
            if (r - l == or - ol && b - t == ob - ot) return@addOnLayoutChangeListener
            val w = v as WebView
            w.evaluateJavascript("window.dispatchEvent(new Event('resize'))", null)
            w.removeCallbacks(stuckCheck); w.postDelayed(stuckCheck, 3000)
        }
        checkSignedIn()
    }

    private val stuckCheck = Runnable {
        val w = web ?: return@Runnable
        w.evaluateJavascript(
            "(function(){var p=location.pathname;if(p.indexOf('/watch')==0||p.indexOf('/shorts')==0)return 'ok';" +
                "var real=document.querySelectorAll('ytm-rich-item-renderer,ytm-video-with-context-renderer,ytm-compact-video-renderer,ytm-media-item,ytm-shorts-lockup-view-model,ytm-reel-item-renderer').length;" +
                "var grey=document.querySelector('[class*=skeleton],[class*=Skeleton]');return real==0&&grey?'stuck':'ok'})()",
        ) { if (it?.contains("stuck") == true) w.reload() }
    }
}
