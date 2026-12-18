package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.app
import okhttp3.Headers.Companion.toHeaders
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.RandomAccessFile
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Loopback HTTP proxy for the player (Android port of the Linux app's StreamProxy).
 *
 * libVLC only sends a User-Agent and a Referer, but extensions often need Origin, cookies or
 * token headers on every request. The player opens `http://127.0.0.1:<port>/s/<id>/<name>`
 * instead; the proxy adds the extension's headers, passes Range through for seeking, and
 * rewrites HLS playlists so every variant playlist, segment and key goes through it too.
 */
object StreamProxy {
    private data class Target(val url: String, val headers: Map<String, String>, val expiredOk: Boolean = false,
        /** A playlist given inline (a data: address), served as is. */ val inline: String? = null,
        /** An unfinished download (its id), served from the phone where saved and from the source elsewhere. */
        val download: String? = null)

    /**
     * Every segment of every playlist read gets an address here, so hours of Live TV (a new segment every few
     * seconds) grew this without end. The least recently used go first, far beyond one film's segments (3 hours in
     * 2-second parts, with its audio and subtitles, is about 16,000), so nothing playing loses its address.
     */
    private val targets: MutableMap<String, Target> = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, Target>(1024, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Target>?) = size > 30_000
        })
    @Volatile private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "stream-proxy").apply { isDaemon = true } }

    private val skipResponse = setOf("transfer-encoding", "connection", "content-encoding", "content-length", "keep-alive")

    @Synchronized
    private fun start(): ServerSocket = server ?: ServerSocket(0, 64, InetAddress.getByName("127.0.0.1")).also { s ->
        server = s
        pool.execute {
            while (!s.isClosed) {
                val socket = runCatching { s.accept() }.getOrNull() ?: continue
                // A bad request (an extension's odd header…) fails that one request, never the app (#119).
                pool.execute { socket.use { runCatching { handle(it) }.onFailure { e -> android.util.Log.w("StreamProxy", "request failed", e) } } }
            }
        }
    }

    /** Returns a loopback URL that fetches [url] with [headers]. */
    fun wrap(url: String, headers: Map<String, String>, expiredOk: Boolean = false): String {
        if (url.startsWith("data:", true)) wrapData(url, headers)?.let { return it }
        val s = start()
        val id = id(url + if (expiredOk) "#expired-ok" else "", headers)
        targets[id] = Target(url, headers, expiredOk)
        // Keep the original file name/extension: the player uses it to guess the format.
        val name = runCatching { URI(url).path.substringAfterLast('/') }.getOrNull().orEmpty()
            .ifBlank { "stream" }.let { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        return "http://127.0.0.1:${s.localPort}/s/$id/${Disguise.segmentName(name)}"
    }

    /** A loopback URL that plays the unfinished download [id] while it keeps downloading. */
    fun wrapDownload(id: String, file: String): String {
        val s = start()
        val key = "dl-$id"
        targets[key] = Target("", emptyMap(), download = id)
        val name = URLEncoder.encode(File(file).name, "UTF-8").replace("+", "%20")
        return "http://127.0.0.1:${s.localPort}/s/$key/$name"
    }

    private fun id(url: String, headers: Map<String, String>): String {
        val digest = MessageDigest.getInstance("SHA-256").digest((url + "\n" + headers.toSortedMap()).toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c == -1) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
        }
    }

    // ---------- casting ----------

    /** The same proxy on the Wi-Fi address while casting: the Chromecast fetches through the phone (with the headers). */
    @Volatile private var castServer: ServerSocket? = null

    /** A URL the Chromecast on the same Wi-Fi can open for [url], or null without a Wi-Fi address. */
    fun wrapForCast(url: String, headers: Map<String, String>): String? {
        val ip = lanAddress() ?: return null
        val loop = wrap(url, headers)
        val cast = synchronized(this) {
            castServer ?: ServerSocket(0, 64, ip).also { s ->
                castServer = s
                pool.execute {
                    while (!s.isClosed) {
                        val socket = runCatching { s.accept() }.getOrNull() ?: continue
                        pool.execute { socket.use { handle(it) } }
                    }
                }
            }
        }
        return loop.replace("http://127.0.0.1:${start().localPort}/", "http://${ip.hostAddress}:${cast.localPort}/")
    }

    /** Casting ended: nothing on the network can reach the proxy any more. */
    fun stopCasting() = synchronized(this) { runCatching { castServer?.close() }; castServer = null }

    private fun lanAddress(): InetAddress? = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress }
    }.getOrNull()

    /** Playlists sent to the Chromecast point at the proxy's Wi-Fi address, not this device's own (127.0.0.1). */
    private fun forPeer(socket: Socket, text: String): String {
        if (socket.localAddress.isLoopbackAddress) return text
        return text.replace("http://127.0.0.1:${start().localPort}/", "http://${socket.localAddress.hostAddress}:${socket.localPort}/")
    }

    private fun handle(socket: Socket) {
        val input = BufferedInputStream(socket.getInputStream())
        val out = socket.getOutputStream()
        val requestLine = readLine(input) ?: return
        val (method, path) = requestLine.split(" ").let { (it.getOrNull(0) ?: "GET") to (it.getOrNull(1) ?: "/") }
        var range: String? = null
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            if (line.startsWith("range:", ignoreCase = true)) range = line.substringAfter(':').trim()
        }
        val id = path.removePrefix("/s/").substringBefore('/')
        val target = targets[id] ?: return respond(out, 404, emptyList(), null)
        target.inline?.let { text -> return respond(out, 200, listOf("Content-Type" to "application/vnd.apple.mpegurl"), forPeer(socket, text).toByteArray()) }
        target.download?.let { dl ->
            if (Downloads.byId(dl)?.hls == true) return runCatching { serveStreamDownload(out, path, dl) }.getOrElse { }
            return runCatching { serveDownload(out, method, range, dl) }.getOrElse { }
        }
        val headers = cleanHeaders(target.headers).toMutableMap()
        range?.let { headers["Range"] = it }
        val request = Request.Builder().url(target.url).headers(headers.toHeaders())
            .apply { if (method == "HEAD") head() }
            .build()
        try {
            (if (target.expiredOk) ExpiredCertTrust.client(app.baseClient) else app.baseClient).newCall(request).execute().use { response ->
                val type = response.header("Content-Type").orEmpty()
                val copied = response.headers.filter { (n, _) -> n.lowercase() !in skipResponse }
                val stream = if (method != "HEAD") BufferedInputStream(response.body.byteStream(), 64 * 1024) else null
                // A playlist is recognised by its first line too: many extensions serve it from a .php address as
                // text/plain, and unrewritten its segments pointed at the proxy itself (nothing played).
                if (stream != null && (isPlaylist(target.url, type) || startsWithPlaylist(stream))) {
                    val text = stream.readBytes().toString(Charsets.UTF_8)
                    if (text.trimStart().startsWith("#EXTM3U")) {
                        val bytes = forPeer(socket, rewrite(text, response.request.url.toString(), target.headers, target.expiredOk)).toByteArray()
                        respond(out, response.code, listOf("Content-Type" to "application/vnd.apple.mpegurl"), bytes)
                    } else respond(out, response.code, copied, text.toByteArray())
                    return
                }
                var length = response.header("Content-Length")?.toLongOrNull()
                var body = stream
                var headersOut = copied
                // Some sites hide video segments behind a fake picture header (they're served as .jpg/.png with an
                // image type): the player then treats the video as a broken image and only the sound plays. The real
                // MPEG-TS starts a little further in; skip to it and say it's video.
                if (body != null && range == null && response.code == 200) {
                    val skip = Disguise.junkBefore(body)
                    if (skip > 0) {
                        body.skip(skip.toLong())
                        length = length?.minus(skip)
                        headersOut = copied.filter { (n, _) -> !n.equals("Content-Type", true) } + ("Content-Type" to "video/mp2t")
                    }
                }
                val head = buildString {
                    append("HTTP/1.1 ${response.code} ${response.message.ifBlank { "OK" }}\r\n")
                    headersOut.forEach { (n, v) -> append("$n: $v\r\n") }
                    length?.let { append("Content-Length: $it\r\n") }
                    append("Access-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n")
                }
                out.write(head.toByteArray())
                body?.use { it.copyTo(out, 64 * 1024) }
                out.flush()
            }
        } catch (t: Throwable) {
            // The player closing a connection mid-stream (seek, stop) lands here too.
            runCatching { respond(out, 502, emptyList(), null) }
        }
    }

    /**
     * Plays a download that isn't finished. One continuous answer for the whole range the player asks for: bytes the
     * phone has come from the file; bytes it doesn't have yet come from the source (a few MB at a time, checking the
     * file again in between). With one connection saving from the start just ahead, it waits for it instead.
     */
    private fun serveDownload(out: OutputStream, method: String, range: String?, id: String) {
        val item = Downloads.byId(id) ?: return respond(out, 404, emptyList(), null)
        val total = item.total
        if (total <= 0) return respond(out, 404, emptyList(), null)
        val m = range?.let { Regex("bytes=(\\d*)-(\\d*)").find(it) }
        var start = m?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        var end = m?.groupValues?.get(2)?.toLongOrNull()?.coerceAtMost(total - 1) ?: (total - 1)
        if (m != null && m.groupValues[1].isEmpty() && m.groupValues[2].isNotEmpty()) {   // "bytes=-500": the last 500
            start = (total - m.groupValues[2].toLong()).coerceAtLeast(0); end = total - 1
        }
        if (start >= total || start > end) {
            return respond(out, 416, listOf("Content-Range" to "bytes */$total"), null)
        }
        val type = when (File(item.file.orEmpty()).extension.lowercase()) {
            "mp4", "m4v" -> "video/mp4"; "mkv" -> "video/x-matroska"; "webm" -> "video/webm"
            "ts" -> "video/mp2t"; "mov" -> "video/quicktime"; "avi" -> "video/x-msvideo"; else -> "application/octet-stream"
        }
        val head = buildString {
            append(if (range != null) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: $type\r\nAccept-Ranges: bytes\r\nContent-Length: ${end - start + 1}\r\n")
            if (range != null) append("Content-Range: bytes $start-$end/$total\r\n")
            append("Access-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n")
        }
        out.write(head.toByteArray())
        if (method == "HEAD") return out.flush()
        val buf = ByteArray(256 * 1024)
        var pos = start
        var waited = 0L
        while (pos <= end) {
            val (file, have) = Downloads.saved(id, pos) ?: return
            if (have > 0) {
                val want = minOf(buf.size.toLong(), have, end - pos + 1).toInt()
                // The file can be moved into place as it finishes: then read it again from its new name.
                val n = runCatching { RandomAccessFile(file, "r").use { raf -> raf.seek(pos); raf.read(buf, 0, want) } }.getOrDefault(-1)
                if (n <= 0) { Thread.sleep(200); continue }
                out.write(buf, 0, n)
                pos += n; waited = 0
                continue
            }
            if (Downloads.nearlyThere(id, pos) && waited < 20_000) { Thread.sleep(300); waited += 300; continue }
            // Not saved yet: fetch up to 8 MB of it from the source, then look at the file again.
            val now = Downloads.byId(id) ?: return
            val to = minOf(end, pos + 8L * 1024 * 1024 - 1)
            val headers = now.headers.toMutableMap().apply { put("Range", "bytes=$pos-$to") }
            val got = runCatching {
                app.baseClient.newCall(Request.Builder().url(now.source ?: return).headers(headers.toHeaders()).build()).execute().use { r ->
                    if (r.code != 206 && !(r.code == 200 && pos == 0L)) return@use 0L
                    val input = r.body.byteStream()
                    var copied = 0L
                    while (pos + copied <= to) {
                        val k = input.read(buf, 0, minOf(buf.size.toLong(), to - pos - copied + 1).toInt())
                        if (k < 0) break
                        out.write(buf, 0, k); copied += k
                    }
                    copied
                }
            }.getOrElse { if (it is java.net.SocketException) throw it else 0L }
            pos += got
            if (got == 0L) {
                // The source won't send it (expired link, no parts): wait for the download if it's still going.
                if (now.state != Downloads.State.RUNNING || waited >= 120_000) return
                Thread.sleep(1000); waited += 1000
            }
        }
        out.flush()
    }

    /** A stream download being watched: its playlist, then each piece (saved on the phone or fetched). */
    private fun serveStreamDownload(out: OutputStream, path: String, id: String) {
        val name = path.substringAfterLast('/').substringBefore('?')
        if (name.endsWith(".m3u8")) {
            val text = Downloads.hlsPlaylist(id, name) ?: return respond(out, 404, emptyList(), null)
            return respond(out, 200, listOf("Content-Type" to "application/vnd.apple.mpegurl"), text.toByteArray())
        }
        val piece = when {
            name.startsWith("ainit") -> "ainit"
            name.startsWith("init") -> "init"
            name.startsWith("apiece-") -> "a" + name.removePrefix("apiece-").substringBefore('.')
            else -> name.removePrefix("piece-").substringBefore('.')
        }
        val bytes = Downloads.hlsPiece(id, piece) ?: return respond(out, 404, emptyList(), null)
        respond(out, 200, listOf("Content-Type" to if (name.endsWith(".ts")) "video/mp2t" else "video/mp4"), bytes)
    }

    private fun respond(out: OutputStream, code: Int, headers: List<Pair<String, String>>, body: ByteArray?) {
        val head = buildString {
            append("HTTP/1.1 $code ${if (code in 200..299) "OK" else "Error"}\r\n")
            headers.forEach { (n, v) -> append("$n: $v\r\n") }
            append("Content-Length: ${body?.size ?: 0}\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n")
        }
        out.write(head.toByteArray())
        body?.let { out.write(it) }
        out.flush()
    }

    private fun isPlaylist(url: String, contentType: String): Boolean {
        val type = contentType.lowercase()
        return "mpegurl" in type || runCatching { URI(url).path.lowercase().endsWith(".m3u8") }.getOrDefault(false)
    }

    private fun startsWithPlaylist(input: BufferedInputStream): Boolean {
        input.mark(64)
        val head = ByteArray(64)
        var n = 0
        while (n < head.size) { val r = input.read(head, n, head.size - n); if (r <= 0) break; n += r }
        input.reset()
        return String(head, 0, n, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\r', '\n', '\t').startsWith("#EXTM3U")
    }

    private val uriAttribute = Regex("URI=\"([^\"]+)\"")

    /**
     * A playlist given as a data: address: served from here, with every segment, key and variant in it fetched
     * through the proxy with [headers] (libVLC can't open data: addresses; ExoPlayer, in the official app, can).
     */
    fun wrapData(url: String, headers: Map<String, String>): String? {
        val text = DataUrl.decode(url)?.takeIf { it.trimStart('\uFEFF', ' ', '\r', '\n').startsWith("#EXTM3U") } ?: return null
        val s = start()
        val id = id(url, headers)
        // Addresses in it are absolute (there's no page to be relative to); the base only matters for odd ones.
        val base = headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value ?: "https://localhost/"
        targets[id] = Target(url, headers, inline = rewrite(text, base, headers))
        return "http://127.0.0.1:${s.localPort}/s/$id/playlist.m3u8"
    }

    /** Points every URI in an HLS playlist (segments, variants, keys, maps) back at the proxy. */
    fun rewrite(playlist: String, baseUrl: String, headers: Map<String, String>, expiredOk: Boolean = false): String {
        val base = URI(baseUrl)
        fun proxied(ref: String) = resolveLoose(base, ref)?.let { wrap(it, headers, expiredOk) } ?: ref
        return vodEnd(playlist.lineSequence().joinToString("\n") { line ->
            when {
                line.isBlank() -> line
                line.startsWith("#") -> uriAttribute.replace(line) { m -> "URI=\"${proxied(m.groupValues[1])}\"" }
                else -> proxied(line)
            }
        })
    }

    private val extinf = Regex("#EXTINF:\\s*([0-9.]+)")
    private val mediaSequence = Regex("#EXT-X-MEDIA-SEQUENCE:\\s*(\\d+)")

    /**
     * A whole film or episode whose playlist doesn't say it has ended (NetMirror): VLC took it for a live stream,
     * showed 27:46:39 (its "live" length) and seeked inside a live window (37:00 landed at 1:37). Such a playlist
     * gets the end marker. Only when it's clearly not live: at least 10 minutes of segments, counted from the first
     * one (live channels list a short, moving window), and not an event that's still growing.
     */
    internal fun vodEnd(text: String): String {
        if ("#EXT-X-ENDLIST" in text || "#EXT-X-PLAYLIST-TYPE:EVENT" in text) return text
        if ((mediaSequence.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L) > 0L) return text
        val seconds = extinf.findAll(text).sumOf { it.groupValues[1].toDoubleOrNull() ?: 0.0 }
        if (seconds < 600) return text
        val typed = if ("#EXT-X-PLAYLIST-TYPE" in text) text else text.replaceFirst("#EXTM3U", "#EXTM3U\n#EXT-X-PLAYLIST-TYPE:VOD")
        return typed.trimEnd() + "\n#EXT-X-ENDLIST\n"
    }

    /**
     * Headers as the network allows them: extensions sometimes hide invisible characters in a Referer (Yacine TV's
     * "http://yacinneeee.live" followed by zero-width marks), which made the request throw and closed the app (#119).
     * Anything outside visible ASCII is dropped; headers left empty are left out.
     */
    fun cleanHeaders(h: Map<String, String>): Map<String, String> = h.mapNotNull { (k, v) ->
        val name = k.filter { it in '!'..'~' && it != ':' }
        val value = v.filter { it == '\t' || it in ' '..'~' }.trim()
        if (name.isEmpty() || value.isEmpty()) null else name to value
    }.toMap()
}

/** data: addresses (RFC 2397): some extensions (NetMirror) hand the player its playlist inline, base64 or plain. */
object DataUrl {
    /** The text of a data: address, or null when it isn't one. */
    fun decode(url: String): String? {
        if (!url.startsWith("data:", true)) return null
        val comma = url.indexOf(',').takeIf { it > 0 } ?: return null
        val meta = url.substring(5, comma)
        val body = url.substring(comma + 1)
        return runCatching {
            if (meta.endsWith(";base64", true)) String(java.util.Base64.getMimeDecoder().decode(body), Charsets.UTF_8)
            else java.net.URLDecoder.decode(body.replace("+", "%2B"), "UTF-8")
        }.getOrNull()
    }
}

/** Video segments disguised as pictures (a fake image header in front of MPEG-TS). */
object Disguise {
    private val imageExt = Regex("\\.(jpe?g|png|gif|webp|bmp|ico|txt|html|css|js)$", RegexOption.IGNORE_CASE)

    /** A segment named like a picture or a page gets a .ts name, so the player doesn't open it as one. */
    fun segmentName(name: String): String = if (imageExt.containsMatchIn(name)) imageExt.replace(name, ".ts") else name

    /**
     * How many bytes of junk come before the MPEG-TS data in [input] (0 when it starts with it or isn't TS at all).
     * TS is recognised by its sync byte (0x47) repeating every 188 bytes. [input] is reset, so nothing is consumed.
     */
    fun junkBefore(input: java.io.InputStream): Int {
        val peek = 64 * 1024
        input.mark(peek)
        val buf = ByteArray(peek)
        var n = 0
        while (n < peek) { val r = input.read(buf, n, peek - n); if (r <= 0) break; n += r }
        input.reset()
        return junkBefore(buf, n)
    }

    fun junkBefore(buf: ByteArray, n: Int): Int {
        fun ts(at: Int) = (0 until 4).all { at + it * 188 < n && buf[at + it * 188] == 0x47.toByte() }
        if (n < 188 * 4 || ts(0)) return 0
        for (i in 1 until n - 188 * 3) if (ts(i)) return i
        return 0
    }
}

/**
 * [ref] resolved against [base], with what java.net.URI refuses percent-encoded first: spaces, and the square
 * brackets NetMirror puts in subtitle addresses (hi.[CC].m3u8), which made the whole playlist fail (a 502 for the
 * player). Null when it still can't be read; the caller then leaves that line as it was.
 */
internal fun resolveLoose(base: java.net.URI, ref: String): String? = runCatching {
    val safe = buildString {
        for (b in ref.trim().toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xff
            if (c in 0x21..0x7e && c.toChar() !in "[]{}|\\^`\"<>") append(c.toChar()) else append("%%%02X".format(c))
        }
    }
    base.resolve(safe).toString()
}.getOrNull()
