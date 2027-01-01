// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream

import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.CommonActivity
import io.github.sherazi5110.cloudstream.player.PlayerController
import io.github.sherazi5110.cloudstream.ui.Nav
import io.github.sherazi5110.cloudstream.ui.Tab
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Settings → Phone remote: a web page on the home network that controls the app from a phone, with no app to
 * install there. Scan the QR code on the TV, enter the 4-digit code once, and the phone is paired: arrows and OK,
 * Back, Home, Menu, the volume, a full keyboard that types into any text box (or Search), quick buttons (Settings,
 * Extensions, the extension on Home), and the player's controls (play/pause, ±10 s, the seek bar, Skip intro, Next
 * episode, and choosing the source, quality, audio, subtitles and speed from the phone).
 *
 * Safety: only devices on the home network (private addresses) get an answer; pairing needs the code shown on the
 * TV, which changes after [MAX_WRONG] wrong tries (and pairing pauses for a minute); each paired phone gets its own
 * random key, which the TV can remove (Settings → Phone remote → Remove).
 */
object PhoneRemote {
    private val PORTS = 8780..8790
    private const val MAX_WRONG = 5
    private const val PAUSE_MS = 60_000L

    var running by mutableStateOf(false)
        private set
    var port by mutableStateOf(0)
        private set
    var code by mutableStateOf("")
        private set
    /** Paired phones (newest first). */
    val phones = mutableStateListOf<Phone>()

    data class Phone(val token: String, val name: String, val at: Long, val seen: Long = at)

    // ---------- the player, while one is open (PlayerScreen sets these) ----------
    @Volatile var player: PlayerController? = null
    @Volatile var playNext: (() -> Unit)? = null
    /** A player menu the phone asked for ("subtitles", "audio", "speed"): PlayerScreen opens it and clears this. */
    var sheetRequest by mutableStateOf<String?>(null)

    private val main = Handler(Looper.getMainLooper())
    private val random = SecureRandom()
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "phone-remote").apply { isDaemon = true } }
    @Volatile private var wrong = 0
    @Volatile private var pausedUntil = 0L

    /** At start: on if it was left on. */
    fun autoStart() { if (Settings.phoneRemote) { runCatching { start() }; RemoteService.start(App.context) } }

    fun setEnabled(on: Boolean) {
        Settings.phoneRemote = on
        if (on) { start(); RemoteService.start(App.context) } else { stop(); RemoteService.stop(App.context) }
    }

    /** The app is on screen (MainActivity between onResume and onPause). */
    @Volatile var appVisible = false

    /** Android 10+ lets an app in the background open its screen only with "Display over other apps". */
    fun canOpenFromBackground(): Boolean = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q ||
        android.provider.Settings.canDrawOverlays(App.context)

    /** Brings Stream Goat to the front (from the phone, with the app in the background or closed). */
    private fun bringToFront(): Boolean = runCatching {
        App.context.startActivity(android.content.Intent(App.context, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        true
    }.getOrDefault(false)

    @Synchronized
    fun start(): Boolean {
        // Over the internet too (no same Wi-Fi needed), whether or not the home network works.
        RemoteRelay.start()
        if (server?.isClosed == false) return true
        loadPhones()
        if (code.isBlank()) code = Settings.phoneRemoteCode.takeIf { it.matches(Regex("\\d{4}")) } ?: newCode()
        val socket = PORTS.firstNotNullOfOrNull { p ->
            runCatching { ServerSocket().apply { reuseAddress = true; bind(java.net.InetSocketAddress(p), 32) } }.getOrNull()
        } ?: return false
        server = socket
        port = socket.localPort
        running = true
        pool.execute {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: continue
                pool.execute { client.use { runCatching { handle(it) } } }
            }
        }
        return true
    }

    @Synchronized
    fun stop() {
        RemoteRelay.stop()
        runCatching { server?.close() }
        server = null
        running = false
    }

    /** A new pairing code (phones already paired stay paired). */
    fun newCode(): String {
        val c = "%04d".format(random.nextInt(10_000))
        code = c
        Settings.phoneRemoteCode = c
        wrong = 0
        return c
    }

    fun remove(phone: Phone) {
        phones.removeAll { it.token == phone.token }
        savePhones()
    }

    /** The address to open on the phone (null without a home network). */
    val address: String? get() = if (!running) null else lanAddress()?.let { "http://${it.hostAddress}:$port" }
    val qrUrl: String? get() = address?.let { "$it/?c=$code" }

    private fun loadPhones() {
        val list = runCatching {
            val a = JSONArray(Settings.phoneRemotePhones)
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                Phone(it.getString("token"), it.optString("name", "Phone"), it.optLong("at"), it.optLong("seen", it.optLong("at")))
            }
        }.getOrDefault(emptyList())
        phones.clear(); phones.addAll(list)
    }

    private fun savePhones() {
        Settings.phoneRemotePhones = JSONArray(phones.toList().map {
            JSONObject().put("token", it.token).put("name", it.name).put("at", it.at).put("seen", it.seen)
        }).toString()
    }

    // ---------- the web server ----------

    private fun lanAddress(): InetAddress? = HomeNetwork.address()

    private fun fromHomeNetwork(a: InetAddress): Boolean = HomeNetwork.isHome(a)

    private fun handle(socket: Socket) {
        socket.soTimeout = 15_000
        val out = socket.getOutputStream()
        if (!fromHomeNetwork(socket.inetAddress)) return respond(out, 403, "text/plain", "Only devices on the same network")
        val input = BufferedInputStream(socket.getInputStream())
        val requestLine = readLine(input) ?: return
        val (method, target) = requestLine.split(' ').let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "/") }
        var length = 0
        var agent = ""
        while (true) {
            val line = readLine(input) ?: return
            if (line.isEmpty()) break
            if (line.startsWith("content-length:", true)) length = line.substringAfter(':').trim().toIntOrNull() ?: 0
            if (line.startsWith("user-agent:", true)) agent = line.substringAfter(':').trim()
        }
        if (length > 16 * 1024) return respond(out, 413, "text/plain", "Too long")
        val body = ByteArray(length).also { var r = 0; while (r < length) { val n = input.read(it, r, length - r); if (n < 0) break; r += n } }.decodeToString()
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "").split('&').filter { it.isNotEmpty() }
            .associate { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }
        if (method == "GET" && (path == "/" || path == "/index.html"))
            return respond(out, 200, "text/html; charset=utf-8", App.context.assets.open("remote/index.html").use { it.readBytes() }.decodeToString())
        if (method == "POST" && path == "/pair") return pair(out, body, agent)
        val o = if (method == "POST") runCatching { JSONObject(body) }.getOrNull() ?: JSONObject() else JSONObject()
        val token = o.optString("token").ifBlank { query["token"].orEmpty() }
        if (!known(token)) return json(out, 401, JSONObject().put("error", "Not paired: enter the code shown on the TV"))
        val (status, reply) = command(method, path, o) ?: return respond(out, 404, "text/plain", "Not found")
        json(out, status, reply)
    }

    /**
     * One command from the phone (already paired: on the home network, or through the internet relay with its key).
     * Null for an unknown one.
     */
    internal fun command(method: String, path: String, o: JSONObject): Pair<Int, JSONObject>? {
        val ok = 200 to JSONObject().put("ok", true)
        return when {
            method == "GET" && path == "/state" -> 200 to state()
            method == "POST" && path == "/open" -> { val done = onMain { bringToFront() } == true
                200 to JSONObject().put("ok", done).put("error", if (done) "" else "Open Stream Goat on the TV") }
            method == "POST" && path == "/key" -> {
                // In the background: the first press brings the app back (the key itself would go nowhere).
                if (!appVisible) {
                    val done = onMain { bringToFront() } == true
                    200 to JSONObject().put("ok", false).put("error", if (done) "Opening Stream Goat on the TV" else "Open Stream Goat on the TV")
                } else { onMain { key(o.optString("key")) }; ok }
            }
            method == "POST" && path == "/text" -> {
                if (!appVisible) { onMain { bringToFront() }; 200 to JSONObject().put("ok", false).put("error", "Opening Stream Goat on the TV: type again in a moment") }
                else {
                    val into = onMain { text(o.optString("text").take(40_000), o.optBoolean("submit")) }
                    200 to JSONObject().put("ok", true).put("into", into ?: "search")
                }
            }
            method == "GET" && path == "/field" -> 200 to (onMain { fieldInfo() } ?: JSONObject().put("field", false))
            method == "POST" && path == "/player" -> { val msg = onMain { playerAction(o) }; 200 to JSONObject().put("ok", msg == null).put("error", msg ?: "") }
            method == "POST" && path == "/options" -> 200 to (onMain { options(o.optString("kind")) } ?: JSONObject().put("items", JSONArray()))
            method == "POST" && path == "/pick" -> { val msg = onMain { pick(o.optString("kind"), o.optString("id")) }; 200 to JSONObject().put("ok", msg == null).put("error", msg ?: "") }
            method == "POST" && path == "/volume" -> { onMain { volume(o.optString("dir")) }; ok }
            method == "GET" && path == "/extensions" -> 200 to (onMain { extensions() } ?: JSONObject().put("items", JSONArray()))
            method == "POST" && path == "/go" -> {
                if (!appVisible) {
                    val done = onMain { bringToFront() } == true
                    // Done once the app is on screen.
                    if (done) main.postDelayed({ go(o.optString("to"), o.optString("name")) }, 700)
                    200 to JSONObject().put("ok", done).put("error", if (done) "" else "Open Stream Goat on the TV")
                } else { val msg = onMain { go(o.optString("to"), o.optString("name")) }; 200 to JSONObject().put("ok", msg == null).put("error", msg ?: "") }
            }
            else -> null
        }
    }

    private fun pair(out: OutputStream, body: String, agent: String) {
        val given = runCatching { JSONObject(body).optString("code") }.getOrDefault("").trim()
        val now = SystemClock.elapsedRealtime()
        val ok = synchronized(this) {
            if (now < pausedUntil) null
            else if (MessageDigest.isEqual(given.toByteArray(), code.toByteArray())) true
            else {
                if (++wrong >= MAX_WRONG) { pausedUntil = now + PAUSE_MS; main.post { newCode() } }
                false
            }
        }
        when (ok) {
            null -> json(out, 429, JSONObject().put("error", "Too many wrong codes: wait a minute, then use the new code on the TV"))
            false -> json(out, 403, JSONObject().put("error", "Wrong code: use the 4 digits shown on the TV"))
            true -> {
                val token = ByteArray(24).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }
                val phone = Phone(token, deviceName(agent), System.currentTimeMillis())
                onMain { phones.add(0, phone); while (phones.size > 8) phones.removeAt(phones.lastIndex); savePhones() }
                App.toast("Phone remote: ${phone.name} paired")
                json(out, 200, JSONObject().put("token", token))
            }
        }
    }

    private fun known(token: String): Boolean {
        if (token.isBlank()) return false
        val p = phones.toList().firstOrNull { MessageDigest.isEqual(it.token.toByteArray(), token.toByteArray()) } ?: return false
        // Last seen, saved at most once a minute.
        val now = System.currentTimeMillis()
        if (now - p.seen > 60_000) main.post {
            val i = phones.indexOfFirst { it.token == p.token }
            if (i >= 0) { phones[i] = p.copy(seen = now); savePhones() }
        }
        return true
    }

    private fun deviceName(agent: String): String = when {
        "iPhone" in agent -> "iPhone"
        "iPad" in agent -> "iPad"
        "Android" in agent -> Regex("Android [\\d.]+; ([^;)]+)").find(agent)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotBlank() && it != "K" }?.let { it.take(30) } ?: "Android phone"
        "Macintosh" in agent -> "Mac"
        "Windows" in agent -> "Windows PC"
        else -> "Phone"
    }

    // ---------- what the phone asks for ----------

    private fun key(name: String) {
        val activity = CommonActivity.activity ?: return
        if (name == "back") {
            // Back only where the app has somewhere to go back to: the remote never closes the app.
            val d = (activity as? androidx.activity.ComponentActivity)?.onBackPressedDispatcher ?: return
            if (d.hasEnabledCallbacks()) d.onBackPressed()
            return
        }
        if (name == "home") {
            if (player != null || Nav.stack.isNotEmpty() || Nav.tab != Tab.HOME) Nav.select(Tab.HOME)
            return
        }
        val code = when (name) {
            "up" -> KeyEvent.KEYCODE_DPAD_UP
            "down" -> KeyEvent.KEYCODE_DPAD_DOWN
            "left" -> KeyEvent.KEYCODE_DPAD_LEFT
            "right" -> KeyEvent.KEYCODE_DPAD_RIGHT
            "ok" -> KeyEvent.KEYCODE_DPAD_CENTER
            "menu" -> KeyEvent.KEYCODE_MENU
            "playpause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            else -> return
        }
        val t = SystemClock.uptimeMillis()
        activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        activity.dispatchKeyEvent(KeyEvent(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
    }

    /**
     * Typing on the phone: the phone's box mirrors the text box selected on the TV (any box: an address, a password, a
     * name, in a dialog too), so typing, deleting and pasting there do the same on the TV. Without a selected box it
     * goes into Search. Returns where it went ("field" or "search").
     */
    private fun text(text: String, submit: Boolean): String {
        if (io.github.sherazi5110.cloudstream.ui.TvKeyboard.setText(text, submit)) return "field"
        if (Nav.tab != Tab.SEARCH || Nav.stack.isNotEmpty()) Nav.select(Tab.SEARCH)
        Nav.searchQuery = text
        if (submit && text.isNotBlank()) Nav.searchSubmitted = text
        return "search"
    }

    /** The selected text box's text, for the phone's box to start from. */
    private fun fieldInfo(): JSONObject {
        val f = io.github.sherazi5110.cloudstream.ui.TvKeyboard.field() ?: return JSONObject().put("field", false).put("text", Nav.searchQuery)
        return JSONObject().put("field", true).put("text", f.text).put("password", f.password).put("number", f.number).put("multi", f.multiLine)
    }

    /** Quick buttons: open a part of the app, or show another extension on Home. Null when done. */
    private fun go(to: String, name: String): String? {
        when (to) {
            "home" -> Nav.select(Tab.HOME)
            "search" -> Nav.select(Tab.SEARCH)
            "library" -> Nav.select(Tab.LIBRARY)
            "settings" -> Nav.select(Tab.MORE)
            "extensions" -> Nav.select(Tab.EXTENSIONS)
            "live" -> Nav.select(Tab.LIVE)
            "extension" -> {
                val home = io.github.sherazi5110.cloudstream.ui.homeState
                val api = (home.providers.ifEmpty { Engine.providers().filter { it.hasMainPage } }).firstOrNull { it.name == name } ?: return "That extension isn't installed"
                home.choose(api)
                Nav.select(Tab.HOME)
            }
            else -> return "Unknown"
        }
        return null
    }

    /** The extensions Home can show, and the one it shows. */
    private fun extensions(): JSONObject {
        val home = io.github.sherazi5110.cloudstream.ui.homeState
        return JSONObject().put("current", home.api?.name ?: "")
            .put("items", JSONArray(home.providers.ifEmpty { Engine.providers().filter { it.hasMainPage } }.map { it.name }))
    }

    /** The player's choices (sources, quality, audio, subtitles) for the phone to list. */
    private fun options(kind: String): JSONObject {
        val c = player ?: return JSONObject().put("items", JSONArray()).put("error", "Nothing is playing")
        val items = JSONArray()
        fun add(id: String, label: String, detail: String?, on: Boolean) =
            items.put(JSONObject().put("id", id).put("label", label).put("detail", detail.orEmpty()).put("on", on))
        when (kind) {
            "sources" -> c.ranked().forEach { l ->
                val q = when { l.quality <= 0 -> ""; l.quality >= 2160 -> "4K"; else -> "${l.quality}p" }
                add(l.url.hashCode().toString(), l.name, listOf(q, l.source.takeIf { it != l.name }.orEmpty(), if (l.isM3u8) "HLS" else "")
                    .filter { it.isNotBlank() }.joinToString(" · "), l.url == c.current?.url)
            }
            "quality" -> {
                add("auto", "Auto", "Changes with your connection", c.variant == null)
                c.variants.forEachIndexed { i, v -> add(i.toString(), v.label, v.bandwidth?.let { "${it / 1000} kbps" }, v == c.variant) }
            }
            "audio" -> { val now = c.audioTrack(); c.audioTracks().filter { it.id != -1 }.forEach { add(it.id.toString(), it.name, null, it.id == now) } }
            "subtitles" -> {
                val spu = c.spuTrack()
                add("off", "Off", null, spu == -1 && c.selectedSubtitle == null)
                c.spuTracks().filter { it.id != -1 }.forEach { add("spu:${it.id}", it.name, "In the video", it.id == spu && c.selectedSubtitle == null && c.liveTranslation == null) }
                c.subtitles.forEach { add("ext:${it.url.hashCode()}", it.lang, "From ${c.api.name}", it.url == c.selectedSubtitle) }
                c.addedFiles.forEach { (f, n) -> add("file:${f.absolutePath.hashCode()}", n, "Added", f.absolutePath == c.selectedSubtitle) }
            }
        }
        return JSONObject().put("items", items).put("empty", when (kind) {
            "sources" -> if (c.searching) "Looking for sources…" else "No sources found"
            "quality" -> "This source has one quality"
            "audio" -> "This video has one audio track"
            else -> "No subtitles"
        })
    }

    /** Null when done, else why not. */
    private fun pick(kind: String, id: String): String? {
        val c = player ?: return "Nothing is playing"
        when (kind) {
            "sources" -> c.play(c.ranked().firstOrNull { it.url.hashCode().toString() == id } ?: return "That source is gone")
            "quality" -> c.setQuality(if (id == "auto") null else c.variants.getOrNull(id.toIntOrNull() ?: -1) ?: return "That quality is gone")
            "audio" -> c.pickAudio(id.toIntOrNull() ?: return "Unknown")
            "subtitles" -> when {
                id == "off" -> c.pickSpu(-1)
                id.startsWith("spu:") -> c.pickSpu(id.removePrefix("spu:").toIntOrNull() ?: return "Unknown")
                id.startsWith("ext:") -> c.pickSubtitle(c.subtitles.firstOrNull { it.url.hashCode().toString() == id.removePrefix("ext:") } ?: return "Those subtitles are gone")
                id.startsWith("file:") -> c.selectFile(c.addedFiles.firstOrNull { it.first.absolutePath.hashCode().toString() == id.removePrefix("file:") }?.first ?: return "Those subtitles are gone")
                else -> return "Unknown"
            }
            else -> return "Unknown"
        }
        return null
    }

    private fun volume(dir: String) {
        val audio = App.context.getSystemService(android.content.Context.AUDIO_SERVICE) as? AudioManager ?: return
        val adjust = when (dir) { "up" -> AudioManager.ADJUST_RAISE; "down" -> AudioManager.ADJUST_LOWER; "mute" -> AudioManager.ADJUST_TOGGLE_MUTE; else -> return }
        runCatching { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, adjust, AudioManager.FLAG_SHOW_UI) }
    }

    /** Null when done, else why not. */
    private fun playerAction(o: JSONObject): String? {
        val c = player ?: return "Nothing is playing"
        when (o.optString("action")) {
            "toggle" -> c.togglePause()
            "seekBy" -> if (c.isLive) return "Live: can't seek" else c.seekBy(o.optLong("ms").coerceIn(-600_000, 600_000))
            "seekTo" -> if (c.isLive || c.length <= 0) return "Can't seek this" else c.seekTo(o.optLong("ms").coerceIn(0, c.length))
            "skip" -> if (c.activeSegment != null) c.skipSegment() else return "Nothing to skip now"
            "next" -> if (c.next != null) playNext?.invoke() else return "No next episode"
            "speed" -> c.setRate(o.optDouble("rate", 1.0).toFloat().coerceIn(0.25f, 3f))
            "play" -> c.resume()
            "pause" -> c.pause()
            "subtitles", "audio", "speedMenu" -> sheetRequest = o.optString("action")
            else -> return "Unknown"
        }
        return null
    }

    private fun state(): JSONObject {
        val o = JSONObject().put("tab", Nav.tab.name.lowercase()).put("search", Nav.searchQuery)
            .put("visible", appVisible).put("canOpen", canOpenFromBackground())
            .put("field", appVisible && io.github.sherazi5110.cloudstream.ui.TvKeyboard.fieldFocused)
            .put("fieldId", io.github.sherazi5110.cloudstream.ui.TvKeyboard.serial)
            .put("home", io.github.sherazi5110.cloudstream.ui.homeState.api?.name ?: "")
            .put("screen", when { player != null -> "player"; Nav.stack.isNotEmpty() -> "page"; else -> Nav.tab.name.lowercase() })
        val c = player ?: return o.put("playing", JSONObject.NULL)
        val p = JSONObject()
            .put("title", c.response.name)
            .put("episode", c.playable.label)
            .put("poster", c.response.posterUrl ?: "")
            .put("playing", c.playing)
            .put("buffering", c.buffering && !c.started)
            .put("time", c.time)
            .put("length", c.length)
            .put("speed", c.speed.toDouble())
            .put("live", c.isLive)
            .put("hasNext", c.next != null)
            .put("skip", c.activeSegment?.let { it.kind.name.lowercase() } ?: JSONObject.NULL)
        return o.put("playing", p)
    }

    // ---------- plumbing ----------

    /** Runs [f] on the main thread and waits for it (a second at most). */
    private fun <T> onMain(f: () -> T): T? {
        if (Looper.myLooper() == Looper.getMainLooper()) return runCatching(f).getOrNull()
        var result: T? = null
        val done = CountDownLatch(1)
        main.post { try { result = runCatching(f).getOrNull() } finally { done.countDown() } }
        done.await(1, TimeUnit.SECONDS)
        return result
    }

    private fun readLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
            if (sb.length > 8192) return null
        }
    }

    private fun ok(out: OutputStream) = json(out, 200, JSONObject().put("ok", true))

    private fun json(out: OutputStream, code: Int, o: JSONObject) = respond(out, code, "application/json; charset=utf-8", o.toString())

    private fun respond(out: OutputStream, code: Int, type: String, body: String) {
        val bytes = body.toByteArray()
        val status = when (code) { 200 -> "OK"; 401 -> "Unauthorized"; 403 -> "Forbidden"; 404 -> "Not Found"; 413 -> "Payload Too Large"; 429 -> "Too Many Requests"; else -> "Error" }
        out.write(("HTTP/1.1 $code $status\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-store\r\n" +
            "X-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nConnection: close\r\n\r\n").toByteArray())
        out.write(bytes)
        out.flush()
    }
}
