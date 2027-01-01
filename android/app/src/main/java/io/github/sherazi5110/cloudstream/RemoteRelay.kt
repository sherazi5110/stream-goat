// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream

import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Phone remote over the internet: the phone doesn't need to be on the same Wi-Fi (mobile data works too).
 *
 * The TV keeps a connection open to a small relay (a Cloudflare Worker, `relay/` in the repository) in a "room"
 * named by a random id; the phone page joins the same room. The QR code carries the room and a random key after
 * `#`, which browsers never send to a server: every command and answer is encrypted with that key (AES-GCM), so the
 * relay only passes along bytes it can't read. Old commands replayed by anyone in between are refused.
 * "New link" in Settings makes a new room and key, which unpairs every phone.
 */
object RemoteRelay {
    /**
     * The relay: a Cloudflare Pages address in front of the Worker (`relay/`), so the link has no account name in it.
     * The Worker's own workers.dev address still works for phones that saved it.
     */
    const val BASE = "https://stream-goat-remote.pages.dev"

    var connected by mutableStateOf(false)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val random = SecureRandom()
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "remote-relay").apply { isDaemon = true } }
    private val client by lazy {
        OkHttpClient.Builder().pingInterval(25, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS)
            .connectTimeout(20, TimeUnit.SECONDS).build()
    }
    @Volatile private var socket: WebSocket? = null
    @Volatile private var wanted = false
    private var backoff = 2_000L
    /** Command ids already done (a replayed command is ignored). */
    private val seen = LinkedHashSet<String>()

    private val room: String get() = Settings.remoteRelayRoom.ifBlank { newIds(); Settings.remoteRelayRoom }
    private val keyText: String get() = Settings.remoteRelayKey.ifBlank { newIds(); Settings.remoteRelayKey }

    /** The QR code's address. */
    val phoneUrl: String get() = "$BASE/#r=$room&k=$keyText"

    private fun newIds() {
        fun rnd(n: Int) = Base64.encodeToString(ByteArray(n).also { random.nextBytes(it) }, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        Settings.remoteRelayRoom = rnd(18)
        Settings.remoteRelayKey = rnd(32)
    }

    @Synchronized
    fun start() {
        wanted = true
        if (socket == null) connect()
    }

    @Synchronized
    fun stop() {
        wanted = false
        main.removeCallbacksAndMessages(null)
        socket?.close(1000, "off"); socket = null
        connected = false
    }

    /** A new room and key: every phone paired through the internet has to scan the new code. */
    fun newLink() {
        stop()
        newIds()
        start()
    }

    @Synchronized
    private fun connect() {
        if (!wanted) return
        val request = Request.Builder().url("${BASE.replaceFirst("https://", "wss://")}/ws?role=tv&room=$room").build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (webSocket !== socket) return
                backoff = 2_000L
                main.post { connected = true }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (webSocket !== socket || text.startsWith("{")) return   // the relay's own notes (a phone joined…)
                pool.execute { runCatching { answer(webSocket, text) } }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = lost(webSocket)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = lost(webSocket)
        })
    }

    private fun lost(webSocket: WebSocket) {
        synchronized(this) { if (webSocket !== socket) return; socket = null }
        main.post { connected = false }
        if (!wanted) return
        val wait = backoff
        backoff = (backoff * 2).coerceAtMost(60_000L)
        main.postDelayed({ synchronized(this) { if (socket == null) connect() } }, wait)
    }

    private fun answer(webSocket: WebSocket, text: String) {
        val o = JSONObject(decrypt(text) ?: return)
        val id = o.optString("id").takeIf { it.length in 8..64 } ?: return
        // Fresh commands only (5 minutes either way, for phones whose clock is off) and each one once.
        if (Math.abs(System.currentTimeMillis() - o.optLong("ts")) > 5 * 60_000L) return reply(webSocket, id, 400, JSONObject().put("error", "The phone's clock is off: check its time"))
        synchronized(seen) {
            if (!seen.add(id)) return
            while (seen.size > 500) seen.remove(seen.first())
        }
        val (status, body) = PhoneRemote.command(o.optString("m"), o.optString("p"), o.optJSONObject("b") ?: JSONObject())
            ?: (404 to JSONObject().put("error", "Not found"))
        reply(webSocket, id, status, body)
    }

    private fun reply(webSocket: WebSocket, id: String, status: Int, body: JSONObject) {
        webSocket.send(encrypt(JSONObject().put("id", id).put("s", status).put("b", body).toString()))
    }

    // ---------- AES-GCM: base64(iv 12 bytes + ciphertext and tag) ----------

    private fun key() = SecretKeySpec(Base64.decode(keyText, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP), "AES")

    private fun encrypt(plain: String): String {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
        return Base64.encodeToString(iv + c.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(text: String): String? = runCatching {
        val all = Base64.decode(text, Base64.NO_WRAP)
        if (all.size < 29) return null
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all, 0, 12)) }
        c.doFinal(all, 12, all.size - 12).decodeToString()
    }.getOrNull()
}
