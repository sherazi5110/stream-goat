package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.app
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import okhttp3.Headers.Companion.toHeaders
import okhttp3.Request
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Loopback HTTP proxy for the built-in player.
 *
 * libVLC's HTTP access and its HLS/DASH module only send a User-Agent and a Referer
 * (modules/access/http/access.c, modules/demux/adaptive/http/HTTPConnection.cpp), but
 * extensions often need Origin, cookies or token headers on every request. The player
 * opens `http://127.0.0.1:<port>/s/<id>` instead; the proxy adds the extension's headers,
 * passes Range through for seeking, and rewrites HLS playlists so every variant playlist,
 * segment and key also goes through the proxy with the same headers.
 */
object StreamProxy {
    private data class Target(val url: String, val headers: Map<String, String>, val expiredOk: Boolean = false, val inline: String? = null,
                              val key: Aes? = null, val pick: Pick? = null, val refused: ((Int) -> Unit)? = null, val length: Long = 0)

    /** Told the qualities a stream offers (the player's Quality menu); says which one to play (null: all of them). */
    fun interface Pick { fun choose(master: HlsVariants.Master): HlsVariants.Variant? }

    /** An AES-128 encrypted segment: the proxy decrypts it, so every player (the Stream Goat player can't) gets plain video. */
    internal class Aes(val keyUrl: String, val iv: ByteArray) {
        override fun toString() = keyUrl + "#" + iv.joinToString("") { "%02x".format(it) }
    }

    private val keys = ConcurrentHashMap<String, ByteArray>()

    private val targets = ConcurrentHashMap<String, Target>()
    @Volatile private var server: HttpServer? = null

    /** Hop-by-hop or recomputed headers that must not be copied between the two sides. */
    private val skipResponse = setOf("transfer-encoding", "connection", "content-encoding", "content-length", "keep-alive")

    @Synchronized
    private fun start(): HttpServer = server ?: run {
        // Answers go out at once: small ones otherwise waited for the network's "more to come?" pause (40 ms each).
        System.setProperty("sun.net.httpserver.nodelay", "true")
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 64)
    }.also {
        it.createContext("/s/") { exchange -> handle(exchange) }
        it.createContext("/web/") { exchange ->
            exchange.use {
                val page = pages[exchange.requestURI.path.removePrefix("/web/").substringBefore('/')]
                if (page == null) { exchange.sendResponseHeaders(404, -1); return@use }
                val bytes = page.toByteArray()
                exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
                exchange.responseHeaders.add("Referrer-Policy", "strict-origin-when-cross-origin")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.write(bytes)
            }
        }
        // Players open several connections at once (playlist, segments, a seek).
        it.executor = Executors.newCachedThreadPool { r -> Thread(r, "stream-proxy").apply { isDaemon = true } }
        it.start()
        server = it
    }

    private val pages = ConcurrentHashMap<String, String>()

    /**
     * Serves a web page made by [make] (given the page's origin, http://localhost:<port>) and returns its address.
     * Live TV's YouTube/Twitch players: Twitch only plays in a page whose host is its `parent` (localhost is allowed).
     */
    fun page(make: (origin: String) -> String?): String? {
        val s = start()
        val origin = "http://localhost:${s.address.port}"
        val html = make(origin) ?: return null
        val id = MessageDigest.getInstance("SHA-256").digest(html.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
        pages[id] = html
        return "$origin/web/$id"
    }

    /** Returns a loopback URL that fetches [url] with [headers]; [pick] chooses the quality of an HLS stream with several. */
    fun wrap(url: String, headers: Map<String, String>, expiredOk: Boolean = false, pick: Pick? = null): String = wrap(url, headers, expiredOk, null, pick)

    private fun wrap(url: String, headers: Map<String, String>, expiredOk: Boolean, key: Aes?, pick: Pick? = null): String {
        if (key == null && url.startsWith("data:", true)) wrapData(url, headers, pick)?.let { return it }
        val s = start()
        val id = id(url + (if (expiredOk) "#expired-ok" else "") + (key?.let { "#aes=$it" } ?: ""), headers)
        targets[id] = Target(url, headers, expiredOk, key = key, pick = pick)
        if (pick != null) kept.remove(id)
        // Keep the original file name/extension: players use it to guess the format.
        val name = runCatching { URI(url).path.substringAfterLast('/') }.getOrNull().orEmpty()
            .ifBlank { "stream" }.let { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        return "http://127.0.0.1:${s.address.port}/s/$id/${Disguise.segmentName(name)}"
    }

    /**
     * A big file fetched piece by piece (YouTube's video servers hand a file asked for as a whole over at walking pace,
     * and at full speed in pieces). [refused] is told when the server won't give it (any more): 403, a link that ran out.
     * [length] (ms): written into the file's head where the file leaves it out. YouTube's do, and VLC then ignores jumps
     * and loses the sound that comes in a file of its own.
     */
    fun pieces(url: String, headers: Map<String, String>, refused: (Int) -> Unit, length: Long = 0): String {
        val s = start()
        val id = id("$url#pieces", headers)
        targets[id] = Target(url, headers, refused = refused, length = length)
        return "http://127.0.0.1:${s.address.port}/s/$id/video"
    }

    private const val PIECE = 8L shl 20
    private val askedRange = Regex("bytes=(\\d+)-(\\d*)")
    private val sentRange = Regex("bytes (\\d+)-(\\d+)/(\\d+)")

    private fun servePieces(exchange: HttpExchange, target: Target, refused: (Int) -> Unit) {
        val asked = exchange.requestHeaders.getFirst("Range")?.replace(" ", "")?.let { askedRange.matchEntire(it)?.groupValues }
        val from = asked?.get(1)?.toLongOrNull() ?: 0L
        val upTo = asked?.get(2)?.toLongOrNull() ?: Long.MAX_VALUE
        val base = cleanHeaders(target.headers)
        fun fetch(at: Long, end: Long) = app.baseClient.newCall(Request.Builder().url(target.url).headers((base + ("Range" to "bytes=$at-$end")).toHeaders()).build()).execute()
        var at = from
        var last = -1L
        var tries = 0
        var body: java.io.OutputStream? = null
        while (last < 0 || at <= last) {
            val response = try { fetch(at, minOf(at + PIECE - 1, if (last < 0) upTo else last)) } catch (e: java.io.IOException) {
                if (++tries > 4) { if (body == null) exchange.sendResponseHeaders(502, -1) else throw e; return }
                Thread.sleep(400L * tries); continue
            }
            response.use { r ->
                if (r.code != 206 && r.code != 200) {
                    if (r.code == 416 && body == null) { exchange.sendResponseHeaders(416, -1); return }
                    if (r.code >= 500 && ++tries <= 4) { Thread.sleep(400L * tries); return@use }
                    refused(r.code)
                    if (body == null) exchange.sendResponseHeaders(r.code, -1) else throw java.io.IOException("HTTP ${r.code}")
                    return
                }
                val input = r.body.byteStream()
                // A server that doesn't do pieces sends it all: the part asked for is cut out of it.
                if (r.code == 200 && at > 0) input.skipNBytes(at)
                val out = body ?: run {
                    val total = if (r.code == 206) sentRange.find(r.header("Content-Range").orEmpty())?.groupValues?.get(3)?.toLongOrNull() else r.header("Content-Length")?.toLongOrNull()
                    if (total == null) { exchange.sendResponseHeaders(502, -1); return }
                    last = minOf(upTo, total - 1)
                    exchange.responseHeaders.add("Content-Type", r.header("Content-Type") ?: "application/octet-stream")
                    exchange.responseHeaders.add("Accept-Ranges", "bytes")
                    if (asked != null) exchange.responseHeaders.add("Content-Range", "bytes $from-$last/$total")
                    if (exchange.requestMethod == "HEAD") {
                        exchange.responseHeaders.add("Content-Length", (last - from + 1).toString())
                        exchange.sendResponseHeaders(if (asked != null) 206 else 200, -1); return
                    }
                    exchange.sendResponseHeaders(if (asked != null) 206 else 200, last - from + 1)
                    exchange.responseBody.also { body = it }
                }
                val buffer = ByteArray(64 * 1024)
                while (at <= last) {
                    val n = try { if (at == 0L && target.length > 0) input.readNBytes(buffer, 0, buffer.size).also { sayLength(buffer, it, target.length) }.let { if (it == 0) -1 else it } else input.read(buffer) } catch (e: java.io.IOException) { if (++tries > 4) throw e; Thread.sleep(400L * tries); return@use }
                    if (n < 0) break
                    val take = minOf(n.toLong(), last - at + 1).toInt()
                    out.write(buffer, 0, take)
                    at += take
                    tries = 0
                }
            }
        }
    }

    /** An MP4's head ([size] bytes of it) that says 0 for its length gets the real one, in place: nothing moves. */
    internal fun sayLength(head: ByteArray, size: Int, ms: Long) {
        val name = "mvhd".toByteArray()
        val i = (4..minOf(size, 16 * 1024) - 32).firstOrNull { p -> name.indices.all { head[p + it] == name[it] } } ?: return
        val b = java.nio.ByteBuffer.wrap(head, 0, size)
        // Version 0: times in 4 bytes (made, changed, units per second, length); version 1: made, changed and length in 8.
        if (head[i + 4].toInt() == 0) { if (b.getInt(i + 20) == 0) b.putInt(i + 20, (ms * b.getInt(i + 16) / 1000).toInt()) }
        else if (b.getLong(i + 28) == 0L) b.putLong(i + 28, ms * b.getInt(i + 24) / 1000)
    }

    /** Stable ids, so rewriting the same live playlist again doesn't grow the table. */
    private fun id(url: String, headers: Map<String, String>): String {
        val digest = MessageDigest.getInstance("SHA-256").digest((url + "\n" + headers.toSortedMap()).toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun handle(exchange: HttpExchange) {
        exchange.use {
            val id = exchange.requestURI.path.removePrefix("/s/").substringBefore('/')
            val target = targets[id] ?: return exchange.sendResponseHeaders(404, -1)
            // Fetched ahead (see warm)? Only what's asked for as a whole.
            val ahead = exchange.requestHeaders.getFirst(AHEAD) != null
            val whole = exchange.requestHeaders.getFirst("Range")?.let { it.replace(" ", "") == "bytes=0-" } ?: true
            if (!ahead && whole && exchange.requestMethod == "GET") kept.remove(id)?.let { runCatching { it.get(20, java.util.concurrent.TimeUnit.SECONDS) }.getOrNull() }?.let { k ->
                if (System.currentTimeMillis() - k.at < KEEP_MS) {
                    exchange.responseHeaders.add("Content-Type", k.type)
                    exchange.sendResponseHeaders(200, k.bytes.size.toLong()); exchange.responseBody.write(k.bytes); return
                }
            }
            target.refused?.let { refused ->
                // The player closing the connection (a seek, a stop) lands here too.
                runCatching { servePieces(exchange, target, refused) }
                return
            }
            target.inline?.let { text ->
                if (target.pick != null) warm(text)
                val bytes = text.toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/vnd.apple.mpegurl")
                exchange.sendResponseHeaders(200, bytes.size.toLong()); exchange.responseBody.write(bytes); return
            }
            val headers = cleanHeaders(target.headers).toMutableMap()
            // "bytes=0-" (FFmpeg asks every segment that way) is the whole file: sent as such, so a segment disguised
            // as a picture is still cleaned below.
            val range = exchange.requestHeaders.getFirst("Range")?.takeIf { it.replace(" ", "") != "bytes=0-" }
            if (target.key == null) range?.let { headers["Range"] = it }
            val request = Request.Builder().url(target.url).headers(headers.toHeaders())
                .apply { if (exchange.requestMethod == "HEAD") head() }
                .build()
            try {
                (if (target.expiredOk) ExpiredCertTrust.client(app.baseClient) else app.baseClient).newCall(request).execute().use { response ->
                    val body = response.body
                    val type = response.header("Content-Type").orEmpty()
                    val stream = java.io.BufferedInputStream(body.byteStream(), 64 * 1024)
                    // A playlist served from a .php address as text/plain is recognised by its first line too.
                    if (exchange.requestMethod != "HEAD" && (isPlaylist(target.url, type) || startsWithPlaylist(stream))) {
                        val text = stream.readBytes().toString(Charsets.UTF_8)
                        if (text.trimStart().startsWith("#EXTM3U")) {
                            logPlaylist(id, text)
                            val at = response.request.url.toString()
                            val mine = rewrite(chosen(text, at, target.pick), at, target.headers, target.expiredOk)
                            val bytes = mine.toByteArray()
                            if (target.pick != null) {
                                warm(mine)
                                // mpv asks twice (to see what it is, then to play it).
                                if (!ahead) kept[id] = java.util.concurrent.CompletableFuture.completedFuture(Kept("application/vnd.apple.mpegurl", bytes))
                            }
                            exchange.responseHeaders.add("Content-Type", "application/vnd.apple.mpegurl")
                            exchange.sendResponseHeaders(response.code, bytes.size.toLong())
                            exchange.responseBody.write(bytes)
                            return
                        }
                        val bytes = text.toByteArray()
                        copyHeaders(response, exchange)
                        exchange.sendResponseHeaders(response.code, bytes.size.toLong())
                        exchange.responseBody.write(bytes)
                        return
                    }
                    copyHeaders(response, exchange)
                    val length = response.header("Content-Length")?.toLongOrNull()
                    if (exchange.requestMethod == "HEAD") {
                        length?.let { exchange.responseHeaders.add("Content-Length", it.toString()) }
                        exchange.sendResponseHeaders(response.code, -1)
                        return
                    }
                    target.key?.let { key ->
                        val plain = decrypt(stream.readBytes(), key, target)
                        val skip = Disguise.junkBefore(java.io.BufferedInputStream(plain.inputStream()))
                        exchange.responseHeaders.set("Content-Type", "video/mp2t")
                        exchange.responseHeaders.remove("Content-Range")
                        exchange.sendResponseHeaders(200, (plain.size - skip).toLong())
                        exchange.responseBody.write(plain, skip, plain.size - skip)
                        return
                    }
                    // Video segments hidden behind a fake picture header (only the sound played): skip to the real
                    // MPEG-TS and say it's video.
                    val input = stream
                    var sendLength = length
                    if (range == null && response.code == 200) {
                        val skip = Disguise.junkBefore(input)
                        if (skip > 0) {
                            input.skip(skip.toLong())
                            sendLength = length?.minus(skip)
                            exchange.responseHeaders.set("Content-Type", "video/mp2t")
                        }
                    }
                    // 0 means chunked when the length is unknown.
                    exchange.sendResponseHeaders(response.code, sendLength ?: 0)
                    input.use { it.copyTo(exchange.responseBody, 64 * 1024) }
                }
            } catch (t: Throwable) {
                // The player closing a connection mid-stream (seek, stop) lands here too.
                runCatching { exchange.sendResponseHeaders(502, -1) }
            }
        }
    }

    /** Only the quality that's played, when the playlist offers several: every other one costs requests before the start. */
    private fun chosen(text: String, baseUrl: String, pick: Pick?): String {
        if (pick == null || "#EXT-X-STREAM-INF" !in text) return text
        val master = HlsVariants.parse(text, baseUrl) ?: return text
        return pick.choose(master)?.let { HlsVariants.single(master, it) } ?: text
    }

    private class Kept(val type: String, val bytes: ByteArray) { val at = System.currentTimeMillis() }
    private val kept = ConcurrentHashMap<String, java.util.concurrent.CompletableFuture<Kept?>>()
    private const val KEEP_MS = 60_000L
    private const val AHEAD = "X-Stream-Goat-Ahead"
    private val aheadPool by lazy { Executors.newFixedThreadPool(8) { r -> Thread(r, "stream-ahead").apply { isDaemon = true } } }
    private val aheadClient by lazy {
        okhttp3.OkHttpClient.Builder().proxy(java.net.Proxy.NO_PROXY).connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build()
    }

    /**
     * Fetches what the player is about to ask for. FFmpeg opens every audio language of a stream before the first
     * picture, one after another: its playlist and first two segments (NetMirror has a dozen languages: 13 seconds on
     * a server that answers in a quarter of a second). Here they're fetched side by side and wait for it.
     * [playlist] is the rewritten master: its addresses are this proxy's own.
     */
    private fun warm(playlist: String) {
        val now = System.currentTimeMillis()
        kept.entries.removeIf { (_, f) -> f.isDone && (runCatching { f.getNow(null) }.getOrNull()?.at ?: 0L) < now - KEEP_MS }
        val lines = playlist.lines()
        if (lines.none { it.startsWith("#EXT-X-STREAM-INF") }) return
        val lists = lines.filter { it.startsWith("#EXT-X-MEDIA") && "TYPE=AUDIO" in it }.mapNotNull { uriAttribute.find(it)?.groupValues?.get(1) } +
            lines.filter { it.startsWith("http://127.0.0.1") }
        if (lists.size !in 2..40) return
        lists.distinct().forEach { list ->
            ahead(list) { k ->
                val text = k.bytes.toString(Charsets.UTF_8)
                // Pieces of one big file, or a live channel (it starts further on): only the playlist.
                if (!text.startsWith("#EXTM3U") || "#EXT-X-BYTERANGE" in text || "#EXT-X-ENDLIST" !in text) return@ahead
                val all = text.lines()
                (listOfNotNull(all.firstOrNull { it.startsWith("#EXT-X-MAP") }?.let { uriAttribute.find(it)?.groupValues?.get(1) }) +
                    all.filter { it.startsWith("http://127.0.0.1") }.take(2)).forEach { ahead(it) {} }
            }
        }
    }

    private fun ahead(url: String, then: (Kept) -> Unit) {
        val id = url.substringAfter("/s/", "").substringBefore('/').ifEmpty { return }
        val future = java.util.concurrent.CompletableFuture<Kept?>()
        if (kept.putIfAbsent(id, future) != null) return
        aheadPool.execute {
            val got = runCatching {
                aheadClient.newCall(Request.Builder().url(url).header(AHEAD, "1").build()).execute().use { r ->
                    if (r.code != 200) return@use null
                    val source = r.body.source()
                    // A very big first segment isn't held in memory: the player reads it itself.
                    if (source.request(AHEAD_MAX + 1)) null else Kept(r.header("Content-Type") ?: "application/octet-stream", source.readByteArray())
                }
            }.getOrNull()
            if (got == null) kept.remove(id, future)
            future.complete(got)
            got?.let { runCatching { then(it) } }
        }
    }
    private const val AHEAD_MAX = 16L * 1024 * 1024

    private fun copyHeaders(response: okhttp3.Response, exchange: HttpExchange) {
        response.headers.forEach { (name, value) ->
            if (name.lowercase() !in skipResponse) exchange.responseHeaders.add(name, value)
        }
    }

    private fun isPlaylist(url: String, contentType: String): Boolean {
        val type = contentType.lowercase()
        return "mpegurl" in type || runCatching { URI(url).path.lowercase().endsWith(".m3u8") }.getOrDefault(false)
    }

    private val uriAttribute = Regex("URI=\"([^\"]+)\"")

    /** Points every URI in an HLS playlist (segments, variants, keys, maps) back at the proxy. */
    /** A playlist given as a data: address (NetMirror): served from here, its segments fetched with [headers]. */
    fun wrapData(url: String, headers: Map<String, String>, pick: Pick? = null): String? {
        val text = DataUrl.decode(url)?.takeIf { it.trimStart('\uFEFF', ' ', '\r', '\n').startsWith("#EXTM3U") } ?: return null
        val s = start()
        val id = id(url, headers)
        val base = headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value ?: "https://localhost/"
        targets[id] = Target(url, headers, inline = rewrite(chosen(text, base, pick), base, headers), pick = pick)
        return "http://127.0.0.1:${s.address.port}/s/$id/playlist.m3u8"
    }

    fun rewrite(playlist: String, baseUrl: String, headers: Map<String, String>, expiredOk: Boolean = false): String {
        val base = URI(baseUrl)
        fun resolve(ref: String) = resolveLoose(base, ref) ?: ref
        fun proxied(ref: String, key: Aes? = null) = resolveLoose(base, ref)?.let { wrap(it, headers, expiredOk, key) } ?: ref
        var sequence = mediaSequence.find(playlist)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        var key: Pair<String, ByteArray?>? = null
        val out = StringBuilder()
        for (line in playlist.lineSequence()) {
            when {
                line.isBlank() -> out.append(line)
                line.startsWith("#EXT-X-KEY", true) && "METHOD=AES-128" in line -> {
                    // Decrypted here (see Aes): the line goes, its key is applied to the segments that follow.
                    val uri = uriAttribute.find(line)?.groupValues?.get(1)
                    val iv = ivAttribute.find(line)?.groupValues?.get(1)?.let { hex(it) }
                    key = uri?.let { resolve(it) to iv }
                    if (uri == null) out.append(line) else continue
                }
                line.startsWith("#EXT-X-KEY", true) -> { key = null; out.append(uriAttribute.replace(line) { m -> "URI=\"${proxied(m.groupValues[1])}\"" }) }
                line.startsWith("#") -> out.append(uriAttribute.replace(line) { m -> "URI=\"${proxied(m.groupValues[1])}\"" })
                else -> {
                    val aes = key?.let { (url, iv) -> Aes(url, iv ?: java.nio.ByteBuffer.allocate(16).putLong(8, sequence).array()) }
                    out.append(proxied(line, aes))
                    sequence++
                }
            }
            out.append('\n')
        }
        return vodEnd(out.toString().removeSuffix("\n"))
    }

    private val ivAttribute = Regex("IV=0[xX]([0-9a-fA-F]+)")
    private fun hex(s: String): ByteArray = s.padStart(32, '0').takeLast(32).chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun decrypt(data: ByteArray, key: Aes, target: Target): ByteArray {
        val k = keys.getOrPut(key.keyUrl) {
            val request = Request.Builder().url(key.keyUrl).headers(cleanHeaders(target.headers).toHeaders()).build()
            (if (target.expiredOk) ExpiredCertTrust.client(app.baseClient) else app.baseClient).newCall(request).execute().use { it.body.bytes() }
        }.also { if (keys.size > 64) keys.clear() }
        val cipher = javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(k.copyOf(16), "AES"), javax.crypto.spec.IvParameterSpec(key.iv))
        return runCatching { cipher.doFinal(data) }.getOrElse {
            // Some hosts pad oddly: decrypt without removing padding.
            javax.crypto.Cipher.getInstance("AES/CBC/NoPadding").run {
                init(javax.crypto.Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(k.copyOf(16), "AES"), javax.crypto.spec.IvParameterSpec(key.iv))
                doFinal(data.copyOf(data.size / 16 * 16))
            }
        }
    }

    private val logged = ConcurrentHashMap.newKeySet<String>()

    /** The start of each playlist once (codecs, audio groups, end marker), so a log shows what a source sends. */
    private fun logPlaylist(id: String, text: String) {
        if (!logged.add(id) || logged.size > 200) return
        val lines = text.lineSequence().filter { it.isNotBlank() }.toList()
        val head = lines.filter { it.startsWith("#") && !it.startsWith("#EXTINF") }.take(12)
        val firstUri = lines.firstOrNull { !it.startsWith("#") }?.let { u -> u.substringBefore('?').takeLast(60) }
        val seconds = extinf.findAll(text).sumOf { it.groupValues[1].toDoubleOrNull() ?: 0.0 }.toLong()
        android.util.Log.i("proxy", "playlist ${lines.size} lines, ${seconds}s, first: $firstUri | " + head.joinToString(" | "))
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

    /** Headers as the network allows them: invisible characters some extensions hide in a Referer are dropped. */
    fun cleanHeaders(h: Map<String, String>): Map<String, String> = h.mapNotNull { (k, v) ->
        val name = k.filter { it in '!'..'~' && it != ':' }
        val value = v.filter { it == '\t' || it in ' '..'~' }.trim()
        if (name.isEmpty() || value.isEmpty()) null else name to value
    }.toMap()
}

private fun startsWithPlaylist(input: java.io.BufferedInputStream): Boolean {
    input.mark(64)
    val head = ByteArray(64)
    var n = 0
    while (n < head.size) { val r = input.read(head, n, head.size - n); if (r <= 0) break; n += r }
    input.reset()
    return String(head, 0, n, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\r', '\n', '\t').startsWith("#EXTM3U")
}

/** data: addresses (RFC 2397): some extensions (NetMirror) hand the player its playlist inline. */
object DataUrl {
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

/** Video segments disguised as pictures (a fake image header in front of MPEG-TS). Same as the Android app's. */
object Disguise {
    private val imageExt = Regex("\\.(jpe?g|png|gif|webp|bmp|ico|txt|html|css|js)$", RegexOption.IGNORE_CASE)

    fun segmentName(name: String): String = if (imageExt.containsMatchIn(name)) imageExt.replace(name, ".ts") else name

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
