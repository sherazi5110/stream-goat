package io.github.sherazi5110.cloudstream.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.yt.Yt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sign in to YouTube Music, as MeeTube does: Google's own sign-in page in the app (the password goes only to Google);
 * once it hands the session to YouTube, its youtube.com cookies make YouTube Music's Home, Quick picks, library and
 * most-played yours.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YtWebSignIn(onClose: () -> Unit) {
    var status by remember { mutableStateOf("Sign in with your Google account") }
    var done by remember { mutableStateOf(false) }
    val url = "https://accounts.google.com/ServiceLogin?service=youtube&prompt=select_account" +
        "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Dm%26next%3D%252F"
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Palette.background)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Sign in to YouTube Music", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(status, style = MaterialTheme.typography.bodySmall, color = Palette.muted)
                }
                IconAction(Icons.Filled.Close, "Close") { onClose() }
            }
            Box(Modifier.fillMaxSize()) {
                AndroidView({ c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        // Google refuses "embedded browsers": the WebView's own marker is left out.
                        settings.userAgentString = WebSettings.getDefaultUserAgent(c).replace("; wv", "")
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : SafeWebViewClient(onGone = { App.toast("The sign-in page stopped: try again"); onClose() }) {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val scheme = request.url.scheme.orEmpty()
                                return scheme != "http" && scheme != "https"
                            }
                            override fun onPageFinished(view: WebView, address: String?) {
                                CookieManager.getInstance().flush()
                                val host = android.net.Uri.parse(address ?: return).host ?: return
                                if (done || !(host == "youtube.com" || host.endsWith(".youtube.com"))) return
                                // Back on YouTube: signed in once its cookies make a signature.
                                App.scope.launch {
                                    withContext(Dispatchers.IO) { Yt.refreshWebAccount() }
                                    if (Yt.webSignedIn && !done) {
                                        done = true
                                        status = "Signed in"
                                        App.toast("Signed in to YouTube Music")
                                        onClose()
                                    } else if ("/oops" == android.net.Uri.parse(address).path) status = "YouTube refused this sign-in: try again"
                                }
                            }
                        }
                        loadUrl(url)
                    }
                }, Modifier.fillMaxSize())
            }
        }
    }
}
