package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.app
import kotlinx.coroutines.CompletableDeferred
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.select.Elements
import java.io.IOException
import java.util.Base64
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Runs one Nuvio plugin (a JavaScript file with getStreams(tmdbId, type, season, episode)) and gives back the list it
 * answers with. The script has a thread and an engine of its own; what it needs from outside (web pages, timers, HTML
 * reading) comes through [Run.host], and nothing else does: it can't see files, other plugins or the app's data.
 * js/nuvio/runtime.js is the other half.
 */
internal object NuvioRuntime {
    class Failed(message: String) : Exception(message)

    private const val TIMEOUT_MS = 60_000L
    /** The most of one answer that's read (Nuvio stops at 1 MB). */
    private const val MAX_BODY = 4 * 1024 * 1024L
    private const val MAX_DOCS = 12

    /** Tests: pages of this computer are allowed. */
    @Volatile internal var allowHome = false

    private val client: OkHttpClient by lazy {
        app.baseClient.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).callTimeout(45, TimeUnit.SECONDS)
            .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 24; maxRequestsPerHost = 8 })
            // A plugin has no business with the router, a NAS or this device. Checked on the connection itself, so a
            // redirect or a name that points home is refused as well.
            .addNetworkInterceptor { chain ->
                val c = chain.connection()
                val direct = c?.route()?.proxy?.type() != java.net.Proxy.Type.HTTP && c?.route()?.proxy?.type() != java.net.Proxy.Type.SOCKS
                if (!allowHome && direct && c?.socket()?.inetAddress?.let { isHome(it) } == true) throw IOException("Plugins can't open addresses of the home network")
                chain.proceed(chain.request())
            }
            .build()
    }

    internal fun isHome(a: java.net.InetAddress): Boolean = a.isLoopbackAddress || a.isAnyLocalAddress || a.isSiteLocalAddress || a.isLinkLocalAddress ||
        (a is java.net.Inet6Address && (a.address[0].toInt() and 0xfe) == 0xfc) ||
        (a is java.net.Inet4Address && a.address[0].toInt() == 100 && (a.address[1].toInt() and 0xc0) == 64)

    /**
     * Some plugins look titles up with the app's TMDB key. They get this stand-in: the real one (the user's own) is
     * only put into requests to TMDB itself, so a plugin can't pass it on.
     */
    private const val KEY_STANDIN = "5747265616d476f61745747265616d47"
    private fun tmdbKey(): String? = Metadata.tmdbKey.takeIf { Metadata.hasTmdb && it.matches(Regex("[0-9a-fA-F]{32}")) }
    private fun String.withKey() = if (KEY_STANDIN in this && toHttpUrlOrNull()?.host == "api.themoviedb.org") replace(KEY_STANDIN, tmdbKey() ?: KEY_STANDIN) else this
    private fun String.withoutKey() = tmdbKey()?.let { replace(it, KEY_STANDIN) } ?: this

    /** The plugin's answer as it gave it. Throws [Failed] with a readable reason. */
    suspend fun run(name: String, code: String, tmdbId: String, type: String, season: Int?, episode: Int?, settings: JSONObject = JSONObject(),
                    timeoutMs: Long = TIMEOUT_MS): JSONArray {
        val setup = JSONObject().put("id", name).put("settings", settings).put("tmdbKey", if (tmdbKey() != null) KEY_STANDIN else "")
            .put("tmdbId", tmdbId).put("type", type).put("season", season ?: JSONObject.NULL).put("episode", episode ?: JSONObject.NULL)
        val run = Run(name, code, setup.toString(), System.currentTimeMillis() + timeoutMs)
        Thread(null, run, "nuvio-$name", NuvioJs.STACK).apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 }.start()
        return try {
            kotlinx.coroutines.withTimeoutOrNull(timeoutMs) { run.answer.await() } ?: throw Failed("No answer after ${timeoutMs / 1000} seconds")
        } finally {
            run.stop()
        }
    }

    /** A page a plugin reads: its elements by number, as the script only holds the numbers. */
    private class Doc(val root: Element) {
        val nodes = ArrayList<Element>()
        private val ids = IdentityHashMap<Element, Int>()
        fun id(e: Element): Int = ids.getOrPut(e) { nodes.add(e); nodes.size - 1 }
    }

    private class Run(val name: String, val code: String, val setup: String, val deadline: Long) : Runnable {
        val answer = CompletableDeferred<JSONArray>()
        private val ready = LinkedBlockingQueue<Int>()
        private val payload = ConcurrentHashMap<Int, String>()
        private val calls = ConcurrentHashMap<Int, Call>()
        private val bodies = object : LinkedHashMap<Int, ByteArray>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ByteArray>) = size > 16
        }
        /** Requests and timers the script waits for; the script's thread only. */
        private val open = HashSet<Int>()
        private val timers = java.util.PriorityQueue<Pair<Long, Int>>(compareBy { it.first })
        private val docs = LinkedHashMap<Int, Doc>()
        private var nextDoc = 0
        @Volatile private var js: NuvioJs? = null
        @Volatile private var stopped = false

        /** From any thread: the answer is in, or nobody waits for it any more. */
        fun stop() {
            stopped = true
            calls.values.forEach { it.cancel() }
            ready.offer(-1)
            js?.let { runCatching { it.stop() } }
        }

        override fun run() {
            var engine: NuvioJs? = null
            try {
                engine = NuvioJs(::host)
                js = engine
                if (stopped) return
                engine.run(NuvioJs.file("runtime.js"))
                engine.run("__nuvio.load()")
                engine.run("__nuvio.start()")
                while (!stopped && !answer.isCompleted) {
                    val now = System.currentTimeMillis()
                    if (now > deadline) break
                    val due = timers.peek()?.takeIf { it.first <= now }?.let { timers.poll(); it.second }
                    val id = due ?: run {
                        if (open.isEmpty()) throw Failed("The plugin stopped without an answer")
                        ready.poll(minOf(timers.peek()?.first ?: Long.MAX_VALUE, deadline + 1) - now, TimeUnit.MILLISECONDS)
                    } ?: continue
                    if (id < 0 || !open.remove(id)) continue
                    calls.remove(id)
                    engine.run("__nuvio.fire($id)")
                }
            } catch (t: Throwable) {
                // Also a missing engine library (an Error, not an Exception): the plugin fails, the app goes on.
                if (!stopped) answer.completeExceptionally(if (t is Failed) t else Failed(readable(t)))
            } finally {
                js = null
                runCatching { engine?.close() }
                calls.values.forEach { it.cancel() }
            }
        }

        /** What the script asks for. An exception here would cross the engine, so the answer to a mistake is "". */
        private fun host(op: String, args: String): String = try { answer(op, JSONArray(args)) } catch (t: Throwable) { log("W", "$op: $t"); "" }

        private fun log(level: String, text: String) = NuvioPlugins.log(level, "$name: $text")

        private fun answer(op: String, a: JSONArray): String {
            when (op) {
                "log" -> log(a.getString(0), a.getString(1))
                "setup" -> return setup
                "code" -> return code
                "crypto-js" -> return NuvioJs.file("crypto-js.js")
                "result" -> answer.complete(JSONArray(a.getString(0)))
                "failed" -> answer.completeExceptionally(Failed(a.getString(0).take(200)))
                "take" -> return payload.remove(a.getInt(0)) ?: ""
                "timer" -> { open += a.getInt(0); timers += System.currentTimeMillis() + a.getDouble(1).toLong().coerceIn(0, 600_000) to a.getInt(0) }
                "forget" -> { open -= a.getInt(0); calls.remove(a.getInt(0))?.cancel(); timers.removeAll { it.second == a.getInt(0) } }
                "fetch" -> fetch(a.getInt(0), a.getString(1), a.getString(2), a.getJSONArray(3), a.getString(4), a.getString(5), a.getBoolean(6))
                "bytes" -> return synchronized(bodies) { bodies[a.getInt(0)] }?.let { Base64.getEncoder().encodeToString(it) } ?: ""
                "utf8" -> return Base64.getEncoder().encodeToString(a.getString(0).toByteArray())
                "text" -> return String(Base64.getDecoder().decode(a.getString(0)), runCatching { charset(a.getString(1)) }.getOrDefault(Charsets.UTF_8))
                "random" -> return Base64.getEncoder().encodeToString(ByteArray(a.getInt(0).coerceIn(0, 65_536)).also { java.security.SecureRandom().nextBytes(it) })
                "uuid" -> return java.util.UUID.randomUUID().toString()
                "url" -> return url(a.getString(0), a.getString(1))
                "load" -> {
                    docs[nextDoc] = Doc(Jsoup.parse(a.getString(0)))
                    if (docs.size > MAX_DOCS) docs.remove(docs.keys.first())
                    return (nextDoc++).toString()
                }
                "dom" -> return dom(docs[a.getInt(0)], a.getString(1), a.getJSONArray(2), a.getString(3))
            }
            return ""
        }

        private fun url(address: String, base: String): String {
            val u = (if (base.isBlank()) address.trim().toHttpUrlOrNull() else base.toHttpUrlOrNull()?.resolve(address.trim())) ?: return ""
            return JSONObject().put("protocol", u.scheme + ":").put("username", u.encodedUsername).put("password", u.encodedPassword)
                .put("hostname", if (':' in u.host) "[${u.host}]" else u.host).put("port", if (u.port == okhttp3.HttpUrl.defaultPort(u.scheme)) "" else u.port.toString())
                .put("pathname", u.encodedPath).put("search", u.encodedQuery?.let { if (it.isEmpty()) "" else "?$it" } ?: "")
                .put("hash", u.encodedFragment?.let { if (it.isEmpty()) "" else "#$it" } ?: "").toString()
        }

        // ---------- web pages ----------

        private fun fetch(id: Int, url: String, method: String, headers: JSONArray, kind: String, body: String, follow: Boolean) {
            open += id
            fun done(answer: JSONObject) { payload[id] = answer.toString(); ready.offer(id) }
            // Nuvio answers a failed request with status 0 instead of an error, and plugins are written for that.
            fun failed(why: String) = done(JSONObject().put("ok", false).put("status", 0).put("statusText", why).put("url", url).put("body", "").put("headers", JSONObject()))
            val request = try {
                val h = Headers.Builder()
                for (i in 0 until headers.length()) {
                    val (k, v) = headers.getJSONArray(i).let { it.getString(0) to it.getString(1) }
                    // Without it OkHttp unpacks the answer itself.
                    if (!k.equals("Accept-Encoding", true) && !k.equals("Content-Length", true)) h.addUnsafeNonAscii(k, v)
                }
                if (h["User-Agent"] == null) h["User-Agent"] = USER_AGENT
                val bytes = when (kind) { "none" -> null; "base64" -> Base64.getDecoder().decode(body); else -> body.toByteArray() }
                val type = (h["Content-Type"] ?: "application/x-www-form-urlencoded").toMediaTypeOrNull()
                val needsBody = method in setOf("POST", "PUT", "PATCH")
                val send: RequestBody? = if (method == "GET" || method == "HEAD") null else (bytes ?: if (needsBody) ByteArray(0) else null)?.toRequestBody(type)
                Request.Builder().url(url.withKey()).headers(h.build()).method(method, send).build()
            } catch (t: Throwable) { return failed(t.message ?: "Not an address: $url") }
            val call = (if (follow) client else client.newBuilder().followRedirects(false).followSslRedirects(false).build()).newCall(request)
            calls[id] = call
            if (stopped) call.cancel()
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = failed(e.message ?: e.toString())
                override fun onResponse(call: Call, response: Response) {
                    val answer = try { response.use { read(id, it) } } catch (t: Throwable) { return failed(t.message ?: t.toString()) }
                    done(answer)
                }
            })
        }

        private fun read(id: Int, r: Response): JSONObject {
            val source = r.body.source()
            source.request(MAX_BODY)
            val bytes = source.buffer.let { it.readByteArray(minOf(it.size, MAX_BODY)) }
            synchronized(bodies) { bodies[id] = bytes }
            val headers = JSONObject()
            r.headers.names().forEach { headers.put(it.lowercase(), r.headers(it).joinToString(", ")) }
            return JSONObject().put("ok", r.isSuccessful).put("status", r.code).put("statusText", r.message).put("url", r.request.url.toString().withoutKey())
                .put("redirected", r.priorResponse != null).put("body", String(bytes, r.body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8))
                .put("headers", headers).put("cookies", JSONArray(r.headers("Set-Cookie")))
        }

        // ---------- cheerio ----------

        /** cheerio's `:contains("x")` is jsoup's `:contains(x)`; `:first` and `:last` jsoup doesn't have. */
        private fun select(from: List<Element>, selector: String): List<Element> {
            val s = quoted.replace(selector, ":$1($3)").trim()
            if (s.isEmpty()) return emptyList()
            val end = Regex(":(first|last)$").find(s)
            val found = from.flatMap { e -> e.select(end?.let { s.removeSuffix(it.value) } ?: s).filter { it !== e } }
            return when (end?.groupValues?.get(1)) { "first" -> found.take(1); "last" -> found.takeLast(1); else -> found }
        }

        private fun dom(doc: Doc?, op: String, ids: JSONArray, selector: String): String {
            val nodes = if (doc == null) emptyList() else (0 until ids.length()).mapNotNull { doc.nodes.getOrNull(ids.getInt(it)) }
            when (op) {
                "text" -> return nodes.joinToString(" ") { it.text() }
                "html" -> return nodes.firstOrNull()?.html() ?: ""
                "outer" -> return nodes.joinToString("") { it.outerHtml() }
                "tag" -> return nodes.firstOrNull()?.normalName() ?: ""
                "attribs" -> return JSONObject().apply { nodes.firstOrNull()?.let { e -> for (a in e.attributes().asList()) { val key: String = a.key; put(key.lowercase(), e.attr(key)) } } }.toString()
                "remove" -> { nodes.forEach { if (it.parent() != null) it.remove() }; return "" }
            }
            if (doc == null) return "[]"
            fun List<Element>.matching() = if (selector.isBlank()) this else quoted.replace(selector, ":$1($3)").let { s -> filter { it.`is`(s) } }
            val out: List<Element> = when (op) {
                "root" -> listOf(doc.root)
                "find" -> select(nodes, selector)
                "filter" -> nodes.matching()
                "children", "contents" -> nodes.flatMap { it.children() }.matching()
                "next" -> nodes.mapNotNull { it.nextElementSibling() }.matching()
                "prev" -> nodes.mapNotNull { it.previousElementSibling() }.matching()
                "nextAll" -> nodes.flatMap { it.nextElementSiblings() }.matching()
                "prevAll" -> nodes.flatMap { it.previousElementSiblings() }.matching()
                "siblings" -> nodes.flatMap { it.siblingElements() }.matching()
                "parent" -> nodes.mapNotNull<Element, Element> { it.parent() }.filter { it !== doc.root }.matching()
                "parents" -> nodes.flatMap { it.parents() }.filter { it !== doc.root }.matching()
                "closest" -> nodes.mapNotNull { if (selector.isBlank()) null else it.closest(quoted.replace(selector, ":$1($3)")) }
                "clone" -> Elements(nodes.map { it.clone() })
                else -> emptyList()
            }
            return out.map { doc.id(it) }.distinct().joinToString(",", "[", "]")
        }
    }

    /** The engines' own words around a script's error ("nuvio.js:12: Error: …") left out. */
    private fun readable(t: Throwable): String = t.message?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
        ?.replace(Regex("^\\S+:\\d+: "), "")?.replace(Regex("^(Uncaught )?Error: "), "")?.take(200) ?: t.toString()

    private val quoted = Regex(":(contains|containsOwn|matches)\\((['\"])(.*?)\\2\\)")
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
}
