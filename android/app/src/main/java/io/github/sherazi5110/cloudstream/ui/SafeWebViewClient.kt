package io.github.sherazi5110.cloudstream.ui

import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * A [WebViewClient] that outlives a crash of the page's renderer. Without it Android closes the whole app when the
 * renderer dies ("Render process's crash wasn't handled by all associated webviews"), which happens on TVs that run
 * low on memory while a page or a video in it plays. Every WebView the app makes uses one of these.
 *
 * [onGone] runs on the main thread after the dead view has been stopped; the view can't be used again, so the screen
 * shows a message, closes, or makes a new one. Unless it says otherwise ([destroy] false), the view is destroyed.
 */
open class SafeWebViewClient(
    private val destroy: Boolean = true,
    private val onGone: (WebView) -> Unit = {},
) : WebViewClient() {
    @androidx.annotation.RequiresApi(26)
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        android.util.Log.w("SafeWebViewClient", "WebView renderer gone (crashed: ${detail.didCrash()}) at ${runCatching { view.url }.getOrNull()}")
        runCatching { view.stopLoading() }
        runCatching { onGone(view) }
        if (destroy) runCatching { view.destroy() }
        // Handled: the app keeps running.
        return true
    }
}
