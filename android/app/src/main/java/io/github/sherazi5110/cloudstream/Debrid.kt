package io.github.sherazi5110.cloudstream

import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Debrid services (Settings → Metadata & integrations → Debrid service): torrent sources (Torrentio and other Stremio add-ons, magnet
 * links from extensions) play through the user's own Real-Debrid, TorBox, AllDebrid or Premiumize account as normal
 * HTTPS streams, instead of this device joining the torrent. Nothing is uploaded from here and no peer sees this
 * device. Sign-in is by a code shown on screen (opened on a phone) where the service offers that without an app
 * secret, else by the account's API key. The key stays on this device: not in backups, logs or crash reports.
 *
 * Each step is written to [PlaybackTrace] ("debrid": service, step, HTTP code, never the key), so a tester's log shows
 * where it stopped.
 */
object Debrid {

    enum class Kind(val label: String, val site: String, val keyPage: String, val codeSignIn: Boolean) {
        REAL_DEBRID("Real-Debrid", "real-debrid.com", "real-debrid.com/apitoken", true),
        TORBOX("TorBox", "torbox.app", "torbox.app/settings", true),
        ALLDEBRID("AllDebrid", "alldebrid.com", "alldebrid.com/apikeys", true),
        PREMIUMIZE("Premiumize", "premiumize.me", "premiumize.me/account", false),
    }

    /** The account as the service reports it. [expires]: milliseconds since 1970, null when unknown. */
    data class Account(val name: String?, val premium: Boolean, val expires: Long?)

    /** A sign-in code to enter at [url] ([directUrl]: the same with the code filled in, for a QR code). */
    data class Code(val code: String, val url: String, val directUrl: String?, val expiresInSeconds: Int, val intervalSeconds: Int,
                    internal val deviceCode: String)

    /** A file inside a torrent on the service. [id]: the service's own id; [link]: set where the listing gives one. */
    data class File(val id: String, val path: String, val size: Long, val link: String? = null)

    /**
     * Something on the account (Cloud library): a torrent, a Usenet or web download (TorBox), or a folder
     * (Premiumize). [type] is the service's own kind; [files] may be empty until [cloudFiles] reads them.
     */
    data class CloudItem(val id: String, val type: String, val name: String, val size: Long, val ready: Boolean,
                         val progress: Int? = null, val files: List<File> = emptyList(), val added: Long? = null)

    /** What to play from a torrent: the file name and index the source gave (season packs), or the episode. */
    data class Want(val fileName: String? = null, val fileIdx: Int? = null, val season: Int? = null, val episode: Int? = null)

    /** A failure to show as it is ("Your Real-Debrid subscription has expired"). [notCached]: it's downloading there. */
    class Problem(message: String, val notCached: Boolean = false, val signedOut: Boolean = false) : IOException(message)

    // ---- Settings (device-wide, not per profile) ----

    private val prefs get() = App.context.getSharedPreferences(PREFS, 0)
    const val PREFS = "debrid"

    val kind: Kind?
        get() = prefs.getString("kind", null)?.let { k -> Kind.entries.firstOrNull { it.name == k } }

    /** Signed in to a service: torrent sources then play through it. */
    val active: Boolean get() = kind != null && !prefs.getString("token", null).isNullOrBlank()

    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    fun onChange(l: () -> Unit): () -> Unit { listeners += l; return { listeners -= l } }
    private fun changed() { resolved.clear(); cachedHashes.clear(); listeners.forEach { runCatching { it() } } }

    /** Signs in with a key pasted or typed in (checked with the service first). */
    suspend fun signInWithKey(k: Kind, key: String): Account = io {
        val creds = Creds(k, key.trim())
        val account = service(creds).account()
        prefs.edit().clear().putString("kind", k.name).putString("token", creds.token).apply()
        changed()
        account
    }

    /** Starts the sign-in by code ([Kind.codeSignIn]); then call [finishCode] until it returns an account. */
    suspend fun startCode(k: Kind): Code = io { service(Creds(k, "")).startCode() }

    /** One check of a [startCode] sign-in: the account once the code was entered, null while still waiting. */
    suspend fun finishCode(k: Kind, code: Code): Account? = io {
        val creds = service(Creds(k, "")).pollCode(code) ?: return@io null
        val account = service(creds).account()
        prefs.edit().clear().putString("kind", k.name).putString("token", creds.token)
            .putString("client_id", creds.clientId).putString("client_secret", creds.clientSecret)
            .putString("refresh", creds.refresh).apply()
        changed()
        account
    }

    fun signOut() { prefs.edit().clear().apply(); changed() }

    suspend fun account(): Account? { val c = creds() ?: return null; return io { service(c).account() } }

    private fun creds(): Creds? {
        val k = kind ?: return null
        val token = prefs.getString("token", null)?.ifBlank { null } ?: return null
        return Creds(k, token, prefs.getString("client_id", null), prefs.getString("client_secret", null), prefs.getString("refresh", null)) { fresh ->
            prefs.edit().putString("token", fresh).apply()
        }
    }

    // ---- Playing ----

    private val cachedHashes = ConcurrentHashMap<String, Boolean>()
    /** Bumped when [checkCached] learned something, so the sources list redraws its ⚡ Cached tags. */
    var cacheVersion by mutableIntStateOf(0)
        private set

    /** Whether [hash] is ready on the service, as far as known (null: unknown; Real-Debrid and AllDebrid can't say). */
    fun isCached(hash: String): Boolean? = cachedHashes[hash.lowercase()]

    /** Asks the service which of [hashes] are ready to stream (one call for all); remembered for [isCached]. */
    suspend fun checkCached(hashes: Collection<String>) {
        val c = creds() ?: return
        val todo = hashes.map { it.lowercase() }.distinct().filter { !cachedHashes.containsKey(it) }
        if (todo.isEmpty()) return
        val result = io { runCatching { service(c).cached(todo) }.getOrNull() } ?: return
        result.forEach { (h, v) -> cachedHashes[h.lowercase()] = v }
        if (result.isNotEmpty()) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { cacheVersion++ }
    }

    private class Resolved(val url: String, val at: Long)
    private val resolved = ConcurrentHashMap<String, Resolved>()

    /**
     * The direct HTTPS address of the video in [magnet] (a magnet link; its "so" and "dn" say which file when the
     * source knew it). [onStep] gets short texts to show while it works ("Adding it to TorBox…").
     */
    suspend fun resolve(magnet: String, want: Want = Want(), onStep: (String) -> Unit = {}): String {
        val c = creds() ?: throw Problem("Sign in to a debrid service in Settings → Metadata & integrations → Debrid service first", signedOut = true)
        val hash = hashOf(magnet) ?: throw Problem("This torrent has no info hash")
        val w = want.copy(fileName = want.fileName ?: param(magnet, "dn"), fileIdx = want.fileIdx ?: param(magnet, "so")?.toIntOrNull())
        val key = "${c.kind}|$hash|${w.fileName}|${w.fileIdx}|${w.season}|${w.episode}"
        // A link is kept a little while (seeking, switching engines); TorBox's start within an hour, so less than that.
        resolved[key]?.takeIf { System.currentTimeMillis() - it.at < 40 * 60_000L }?.let { return it.url }
        val url = io { service(c).resolve(magnet, hash, w, onStep) }
        resolved[key] = Resolved(url, System.currentTimeMillis())
        return url
    }

    // ---- Cloud library: what's already on the account ----

    /** Everything on the account, newest first. */
    suspend fun cloud(): List<CloudItem> {
        val c = creds() ?: throw Problem("Sign in to a debrid service first", signedOut = true)
        return io { service(c).cloud() }.sortedByDescending { it.added ?: 0L }
    }

    /** The video files of [item] (read from the service when the list didn't include them). */
    suspend fun cloudFiles(item: CloudItem): List<File> {
        val c = creds() ?: throw Problem("Sign in to a debrid service first", signedOut = true)
        return io { item.files.ifEmpty { service(c).cloudFiles(item) } }.filter { isVideo(it.path) }
    }

    /** A stream address for [file] of [item]. */
    suspend fun cloudLink(item: CloudItem, file: File): String {
        val c = creds() ?: throw Problem("Sign in to a debrid service first", signedOut = true)
        return io { service(c).cloudLink(item, file) }
    }

    /** Forgets the link [resolve] gave for [url] (the service or its server refused it): the next call asks again. */
    fun forget(url: String) { resolved.entries.removeIf { it.value.url == url } }

    fun hashOf(magnet: String): String? =
        Regex("btih:([0-9a-fA-F]{40})").find(magnet)?.groupValues?.get(1)?.lowercase()
            ?: Regex("^[0-9a-fA-F]{40}$").find(magnet.trim())?.value?.lowercase()

    private fun param(uri: String, name: String): String? = uri.substringAfter('?', "").split('&')
        .firstOrNull { it.substringBefore('=') == name }?.substringAfter('=', "")?.let { java.net.URLDecoder.decode(it, "UTF-8") }?.ifBlank { null }

    // ---- Picking the file ----

    private val videoExt = setOf("mkv", "mp4", "avi", "mov", "m4v", "webm", "ts", "m2ts", "wmv", "flv", "mpg", "mpeg")
    private fun isVideo(path: String) = path.substringAfterLast('.', "").lowercase() in videoExt
    private fun base(path: String) = path.substringAfterLast('/').substringAfterLast('\\')

    /**
     * The file to play: the one the source named, else the episode (S01E05, 1x05), else the source's file index (when
     * [indexToId] maps it), else the biggest video that isn't a sample. Null when there's no video at all.
     */
    fun pick(files: List<File>, want: Want, indexToId: ((Int) -> String)? = null): File? {
        val videos = files.filter { isVideo(it.path) }
        if (videos.isEmpty()) return null
        want.fileName?.let { n -> videos.firstOrNull { base(it.path).equals(base(n), ignoreCase = true) }?.let { return it } }
        if (want.season != null && want.episode != null) {
            val s = want.season; val e = want.episode
            val ep = Regex("(?i)(?:s0*$s[ ._-]*e0*$e|\\b0*${s}x0*$e)(?![0-9])")
            videos.filter { ep.containsMatchIn(base(it.path)) }.maxByOrNull { it.size }?.let { return it }
        }
        if (want.fileIdx != null && indexToId != null) {
            val id = indexToId(want.fileIdx)
            videos.firstOrNull { it.id == id }?.let { return it }
        }
        val noSamples = videos.filterNot { Regex("(?i)\\bsample\\b").containsMatchIn(base(it.path)) }.ifEmpty { videos }
        return noSamples.maxByOrNull { it.size }
    }

    // ---- HTTP ----

    class Response(val code: Int, val body: String)

    /** The few kinds of request the services need; tests replace it with recorded answers. */
    interface Http {
        fun get(url: String, headers: Map<String, String> = emptyMap()): Response
        fun form(url: String, fields: List<Pair<String, String>>, headers: Map<String, String> = emptyMap()): Response
        fun multipart(url: String, fields: List<Pair<String, String>>, headers: Map<String, String> = emptyMap()): Response
        fun json(url: String, body: String, headers: Map<String, String> = emptyMap()): Response
    }

    @Volatile internal var httpOverride: Http? = null

    private object OkHttp : Http {
        private val client: OkHttpClient by lazy {
            com.lagradost.cloudstream3.app.baseClient.newBuilder().callTimeout(40, TimeUnit.SECONDS).build()
        }
        private fun run(b: Request.Builder, headers: Map<String, String>): Response {
            headers.forEach { (k, v) -> b.header(k, v) }
            b.header("User-Agent", "StreamGoat/${BuildConfig.VERSION_NAME}")
            client.newCall(b.build()).execute().use { r -> return Response(r.code, r.body.string()) }
        }
        override fun get(url: String, headers: Map<String, String>) = run(Request.Builder().url(url), headers)
        override fun form(url: String, fields: List<Pair<String, String>>, headers: Map<String, String>) =
            run(Request.Builder().url(url).post(FormBody.Builder().apply { fields.forEach { add(it.first, it.second) } }.build()), headers)
        override fun multipart(url: String, fields: List<Pair<String, String>>, headers: Map<String, String>) =
            run(Request.Builder().url(url).post(MultipartBody.Builder().setType(MultipartBody.FORM)
                .apply { fields.forEach { addFormDataPart(it.first, it.second) } }.build()), headers)
        override fun json(url: String, body: String, headers: Map<String, String>) =
            run(Request.Builder().url(url).post(body.toRequestBody("application/json".toMediaType())), headers)
    }

    private val http: Http get() = httpOverride ?: OkHttp

    /** Network work off the main thread; cancelling (Back, another source) interrupts its waits, so it stops changing the account. */
    private suspend fun <T> io(block: () -> T): T = kotlinx.coroutines.runInterruptible(kotlinx.coroutines.Dispatchers.IO) { block() }

    internal fun note(text: String) = runCatching { PlaybackTrace.note("debrid", text) }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Credentials: [token] is the API key or access token; the rest only for Real-Debrid's code sign-in. */
    internal class Creds(val kind: Kind, var token: String, val clientId: String? = null, val clientSecret: String? = null,
                         val refresh: String? = null, val onRefreshed: (String) -> Unit = {})

    internal fun service(c: Creds): Service = when (c.kind) {
        Kind.REAL_DEBRID -> RealDebrid(c, http)
        Kind.TORBOX -> TorBox(c, http)
        Kind.ALLDEBRID -> AllDebrid(c, http)
        Kind.PREMIUMIZE -> Premiumize(c, http)
    }

    internal interface Service {
        fun account(): Account
        fun startCode(): Code = throw Problem("Sign in with the API key")
        fun pollCode(code: Code): Creds? = null
        fun cached(hashes: List<String>): Map<String, Boolean> = emptyMap()
        fun resolve(magnet: String, hash: String, want: Want, onStep: (String) -> Unit): String
        fun cloud(): List<CloudItem>
        fun cloudFiles(item: CloudItem): List<File> = item.files
        fun cloudLink(item: CloudItem, file: File): String
    }

    private fun json(r: Response, who: String): JSONObject = runCatching { JSONObject(r.body) }.getOrElse {
        throw Problem("$who sent an answer that couldn't be read (HTTP ${r.code})")
    }

    private fun notCached(who: String, progress: Int?) = Problem(
        "This torrent isn't ready on $who yet" + (progress?.let { " (downloading there: $it%)" } ?: " (it's downloading there)") +
            ". Try it again later, or pick a source marked ⚡ Cached.", notCached = true)

    /** Waiting between checks (tests make it instant). */
    @Volatile internal var pause: (Long) -> Unit = { ms -> Thread.sleep(ms) }
    private fun sleep(ms: Long) = try { pause(ms) } catch (e: InterruptedException) { Thread.currentThread().interrupt(); throw IOException("cancelled") }

    // ---- Real-Debrid (api.real-debrid.com/rest/1.0; sign-in by code for open-source apps) ----

    internal class RealDebrid(private val c: Creds, private val http: Http) : Service {
        private val api = "https://api.real-debrid.com/rest/1.0"
        private val oauth = "https://api.real-debrid.com/oauth/v2"
        /** Real-Debrid's client id for open-source apps (from its API page): each user then gets their own credentials. */
        private val openSourceClient = "X245A4XAIBGVM"

        private fun auth() = mapOf("Authorization" to "Bearer ${c.token}")

        /** Runs [call]; on an expired token (code 8) refreshes it once when signed in by code. */
        private fun <T> authed(call: () -> Response, read: (Response) -> T): T {
            var r = call()
            if (r.code == 401 && c.refresh != null && c.clientId != null && c.clientSecret != null) {
                val t = http.form("$oauth/token", listOf("client_id" to c.clientId, "client_secret" to c.clientSecret,
                    "code" to c.refresh, "grant_type" to "http://oauth.net/grant_type/device/1.0"))
                note("Real-Debrid: token refresh → HTTP ${t.code}")
                val fresh = runCatching { JSONObject(t.body).optString("access_token") }.getOrNull()?.ifBlank { null }
                if (t.code == 200 && fresh != null) { c.token = fresh; c.onRefreshed(fresh); r = call() }
            }
            check(r)
            return read(r)
        }

        private fun check(r: Response) {
            if (r.code in 200..299) return
            val o = runCatching { JSONObject(r.body) }.getOrNull()
            val code = o?.optInt("error_code", -99) ?: -99
            val msg = o?.optString("error").orEmpty()
            note("Real-Debrid: HTTP ${r.code} error_code $code $msg")
            throw when (code) {
                8 -> Problem("Real-Debrid signed this device out. Sign in again in Settings → Metadata & integrations → Debrid service.", signedOut = true)
                9, 14 -> Problem("Real-Debrid refused it: the account is locked or not premium")
                20 -> Problem("This needs a premium Real-Debrid account")
                21 -> Problem("Real-Debrid has too many active downloads on your account. Remove some on real-debrid.com/torrents.")
                23 -> Problem("Your Real-Debrid traffic is used up for now")
                24 -> Problem("Real-Debrid says this file isn't available")
                29 -> Problem("This torrent is too big for Real-Debrid")
                30 -> Problem("Real-Debrid says this torrent is invalid")
                34, 5 -> Problem("Real-Debrid is getting too many requests. Wait a moment and try again.")
                35 -> Problem("Real-Debrid won't download this file (infringing file)")
                36 -> Problem("Real-Debrid's fair-usage limit is reached for now")
                else -> Problem("Real-Debrid: ${msg.ifBlank { "error" }} (HTTP ${r.code})")
            }
        }

        override fun account(): Account = authed({ http.get("$api/user", auth()) }) { r ->
            val o = json(r, "Real-Debrid")
            val expires = o.optString("expiration").ifBlank { null }?.let { parseIso(it) }
            Account(o.optString("username").ifBlank { null }, o.optString("type") == "premium", expires)
        }

        override fun startCode(): Code {
            val r = http.get("$oauth/device/code?client_id=$openSourceClient&new_credentials=yes")
            note("Real-Debrid: device code → HTTP ${r.code}")
            if (r.code != 200) throw Problem("Real-Debrid didn't give a sign-in code (HTTP ${r.code}). Try again, or use the API token.")
            val o = json(r, "Real-Debrid")
            return Code(o.getString("user_code"), o.optString("verification_url", "https://real-debrid.com/device"),
                o.optString("direct_verification_url").ifBlank { null }, o.optInt("expires_in", 600), o.optInt("interval", 5).coerceAtLeast(2),
                o.getString("device_code"))
        }

        override fun pollCode(code: Code): Creds? {
            val r = http.get("$oauth/device/credentials?client_id=$openSourceClient&code=${enc(code.deviceCode)}")
            if (r.code != 200) return null // not entered yet (Real-Debrid answers 403 until then)
            val o = runCatching { JSONObject(r.body) }.getOrNull() ?: return null
            val id = o.optString("client_id").ifBlank { null } ?: return null
            val secret = o.optString("client_secret").ifBlank { null } ?: return null
            val t = http.form("$oauth/token", listOf("client_id" to id, "client_secret" to secret, "code" to code.deviceCode,
                "grant_type" to "http://oauth.net/grant_type/device/1.0"))
            note("Real-Debrid: token → HTTP ${t.code}")
            if (t.code != 200) throw Problem("Real-Debrid didn't finish the sign-in (HTTP ${t.code}). Try again.")
            val tok = json(t, "Real-Debrid")
            return Creds(Kind.REAL_DEBRID, tok.getString("access_token"), id, secret, tok.optString("refresh_token").ifBlank { null })
        }

        override fun resolve(magnet: String, hash: String, want: Want, onStep: (String) -> Unit): String {
            onStep("Adding it to Real-Debrid…")
            // The same torrent already on the account (played before) is used again, when it has the wanted file.
            val existing = authed({ http.get("$api/torrents?limit=100", auth()) }) { r ->
                runCatching { JSONArray(r.body) }.getOrNull()?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
            }.filter { it.optString("hash").equals(hash, true) }.map { it.optString("id") }
            var reuse: String? = null
            for (old in existing) {
                val info = info(old)
                val status = info.optString("status")
                if (status in setOf("magnet_error", "error", "virus", "dead")) continue
                val file = pick(files(info), want, { i -> (i + 1).toString() })
                if (status == "downloaded") {
                    if (file != null && file.id in selected(info)) linkFor(info, file)?.let { note("Real-Debrid: reusing torrent"); return unrestrict(it) }
                    continue // there with other files chosen: added again below
                }
                if (status == "waiting_files_selection" || status == "magnet_conversion") { reuse = old; break }
                // Still downloading there (asked before): not added a second time.
                if (file == null || file.id in selected(info)) {
                    note("Real-Debrid: already downloading ($status ${info.optInt("progress")}%)")
                    throw notCached("Real-Debrid", info.optInt("progress"))
                }
            }
            val id = reuse ?: authed({ http.form("$api/torrents/addMagnet", listOf("magnet" to magnet), auth()) }) { r -> json(r, "Real-Debrid").getString("id") }
            note(if (reuse != null) "Real-Debrid: reusing torrent waiting for a file choice" else "Real-Debrid: added")
            var info = info(id)
            // Real-Debrid first reads the torrent's file list (magnet_conversion), then waits for a choice.
            for (i in 0 until 15) {
                if (info.optString("status") != "magnet_conversion") break
                sleep(1000); info = info(id)
            }
            when (info.optString("status")) {
                "magnet_error", "error", "virus", "dead" -> throw Problem("Real-Debrid couldn't use this torrent (${info.optString("status")})")
                "magnet_conversion" -> throw notCached("Real-Debrid", null)
            }
            val file = pick(files(info), want, { i -> (i + 1).toString() }) ?: throw Problem("There's no video file in this torrent")
            if (info.optString("status") == "waiting_files_selection") {
                onStep("Choosing ${base(file.path)}…")
                authed({ http.form("$api/torrents/selectFiles/$id", listOf("files" to file.id), auth()) }) { }
            }
            // A cached torrent is "downloaded" within a second or two of choosing the file.
            for (i in 0 until 6) {
                info = info(id)
                if (info.optString("status") == "downloaded") break
                sleep(1000)
            }
            if (info.optString("status") != "downloaded") {
                note("Real-Debrid: not cached (${info.optString("status")} ${info.optInt("progress")}%)")
                throw notCached("Real-Debrid", info.optInt("progress"))
            }
            val link = linkFor(info, file) ?: throw Problem("Real-Debrid gave no link for ${base(file.path)}")
            onStep("Getting the stream from Real-Debrid…")
            return unrestrict(link)
        }

        private fun info(id: String) = authed({ http.get("$api/torrents/info/$id", auth()) }) { r -> json(r, "Real-Debrid") }

        private fun files(info: JSONObject): List<File> = info.optJSONArray("files")?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map { File(it.optInt("id").toString(), it.optString("path"), it.optLong("bytes")) }
        }.orEmpty()

        private fun selected(info: JSONObject): List<String> = info.optJSONArray("files")?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optInt("selected") == 1 }.map { it.optInt("id").toString() }
        }.orEmpty()

        /** links[] holds one link per selected file, in file order. */
        private fun linkFor(info: JSONObject, file: File): String? {
            val sel = selected(info)
            val links = info.optJSONArray("links") ?: return null
            val i = sel.indexOf(file.id).takeIf { it >= 0 } ?: return null
            return links.optString(i).ifBlank { null }
        }

        private fun unrestrict(link: String): String =
            authed({ http.form("$api/unrestrict/link", listOf("link" to link), auth()) }) { r -> json(r, "Real-Debrid").getString("download") }

        override fun cloud(): List<CloudItem> {
            val out = ArrayList<CloudItem>()
            for (page in 1..5) {
                val a = authed({ http.get("$api/torrents?limit=100&page=$page", auth()) }) { r ->
                    if (r.code == 204 || r.body.isBlank()) JSONArray() else runCatching { JSONArray(r.body) }.getOrDefault(JSONArray())
                }
                for (i in 0 until a.length()) {
                    val o = a.optJSONObject(i) ?: continue
                    val status = o.optString("status")
                    out += CloudItem(o.optString("id"), "torrent", o.optString("filename"), o.optLong("bytes"), status == "downloaded",
                        o.optInt("progress", -1).takeIf { it >= 0 && status != "downloaded" }, added = o.optString("added").ifBlank { null }?.let { parseIso(it) })
                }
                if (a.length() < 100) break
            }
            return out
        }

        /** Only the chosen files have links on Real-Debrid. */
        override fun cloudFiles(item: CloudItem): List<File> {
            val info = info(item.id)
            val sel = selected(info)
            return files(info).filter { it.id in sel }
        }

        override fun cloudLink(item: CloudItem, file: File): String {
            val link = linkFor(info(item.id), file) ?: throw Problem("Real-Debrid has no link for ${base(file.path)} yet")
            return unrestrict(link)
        }
    }

    // ---- TorBox (api.torbox.app/v1/api; key or sign-in by code) ----

    internal class TorBox(private val c: Creds, private val http: Http) : Service {
        private val api = "https://api.torbox.app/v1/api"
        private fun auth() = mapOf("Authorization" to "Bearer ${c.token}")

        /** TorBox answers {success, error, detail, data}. */
        private fun data(r: Response, what: String): Any? {
            val o = runCatching { JSONObject(r.body) }.getOrNull()
            if (o != null && o.optBoolean("success") && r.code in 200..299) return o.opt("data")
            val err = o?.optString("error").orEmpty()
            note("TorBox: $what → HTTP ${r.code} $err")
            throw when (err) {
                "BAD_TOKEN", "NO_AUTH", "AUTH_ERROR" -> Problem("TorBox doesn't accept this API key. Check it at torbox.app/settings and sign in again.", signedOut = true)
                "DOWNLOAD_NOT_CACHED" -> notCached("TorBox", null)
                "DOWNLOAD_TOO_LARGE" -> Problem("This torrent is too big for your TorBox plan")
                "ACTIVE_LIMIT", "MONTHLY_LIMIT", "COOLDOWN_LIMIT" -> Problem("TorBox: ${o?.optString("detail").orEmpty().ifBlank { "your plan's limit is reached for now" }}")
                "PLAN_RESTRICTED_FEATURE", "UPGRADE_REQUIRED" -> Problem("This needs a paid TorBox plan")
                "BOZO_TORRENT", "INVALID_HASH" -> Problem("TorBox says this torrent is invalid")
                else -> if (r.code == 429) Problem("TorBox is getting too many requests. Wait a moment and try again.")
                else Problem("TorBox: ${o?.optString("detail").orEmpty().ifBlank { err.ifBlank { "error" } }} (HTTP ${r.code})")
            }
        }

        override fun account(): Account {
            val d = data(http.get("$api/user/me", auth()), "user") as? JSONObject ?: throw Problem("TorBox sent no account details")
            val expires = d.optString("premium_expires_at").ifBlank { null }?.let { parseIso(it) }
            return Account(d.optString("email").ifBlank { null }?.let { maskEmail(it) }, d.optInt("plan", 0) > 0, expires)
        }

        override fun startCode(): Code {
            val d = data(http.get("$api/user/auth/device/start?app=StreamGoat"), "device start") as? JSONObject ?: throw Problem("TorBox gave no sign-in code")
            return Code(d.getString("code"), d.optString("friendly_verification_url").ifBlank { d.optString("verification_url") },
                d.optString("verification_url_complete").ifBlank { null }, d.optInt("expires_in", 600), d.optInt("interval", 5).coerceAtLeast(2),
                d.getString("device_code"))
        }

        override fun pollCode(code: Code): Creds? {
            val r = http.json("$api/user/auth/device/token", JSONObject().put("device_code", code.deviceCode).toString())
            val o = runCatching { JSONObject(r.body) }.getOrNull()
            if (o == null || !o.optBoolean("success")) {
                when (o?.optString("error")) {
                    "DEVICE_CODE_NOT_USED", null, "" -> return null
                    "ITEM_NOT_FOUND", "DEVICE_CODE_USED" -> throw Problem("The TorBox code expired. Start again.")
                    else -> { note("TorBox: device token → HTTP ${r.code} ${o?.optString("error")}"); return null }
                }
            }
            // The token TorBox gives here is the account's API key.
            val d = o.opt("data")
            val key = when (d) {
                is JSONObject -> d.optString("access_token").ifBlank { d.optString("token") }.ifBlank { d.optString("api_key") }
                is String -> d
                else -> ""
            }.ifBlank { null } ?: run { note("TorBox: device token answer without a key"); throw Problem("TorBox signed in but sent no key. Use the API key instead.") }
            return Creds(Kind.TORBOX, key)
        }

        override fun cached(hashes: List<String>): Map<String, Boolean> {
            val out = HashMap<String, Boolean>()
            hashes.chunked(80).forEach { part ->
                val d = data(http.get("$api/torrents/checkcached?hash=${part.joinToString(",")}&format=object", auth()), "checkcached")
                val found = (d as? JSONObject)?.keys()?.asSequence()?.map { it.lowercase() }?.toSet().orEmpty()
                part.forEach { out[it] = it in found }
            }
            return out
        }

        override fun resolve(magnet: String, hash: String, want: Want, onStep: (String) -> Unit): String {
            onStep("Adding it to TorBox…")
            val r = http.multipart("$api/torrents/createtorrent", listOf("magnet" to magnet, "seed" to "3"), auth())
            // Added before: TorBox may answer "already there" instead of the torrent; it's then found in the list by its hash.
            val id = if (runCatching { JSONObject(r.body).optString("error") }.getOrNull() == "DUPLICATE_ITEM") {
                note("TorBox: already added")
                (data(http.get("$api/torrents/mylist?bypass_cache=true", auth()), "mylist") as? JSONArray)?.let { a ->
                    (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optString("hash").equals(hash, true) }?.optString("id")
                }?.ifBlank { null } ?: throw Problem("TorBox says the torrent is already there but didn't list it")
            } else {
                val made = data(r, "createtorrent") as? JSONObject ?: throw Problem("TorBox didn't add the torrent")
                made.optString("torrent_id").ifBlank { made.optString("id") }.ifBlank { null } ?: throw Problem("TorBox didn't say which torrent it added")
            }
            note("TorBox: added")
            var t: JSONObject? = null
            for (i in 0 until 6) {
                t = data(http.get("$api/torrents/mylist?id=$id&bypass_cache=true", auth()), "mylist") as? JSONObject
                if (t?.optBoolean("download_present") == true || t?.optBoolean("download_finished") == true) break
                sleep(1000)
            }
            val info = t ?: throw Problem("TorBox didn't show the torrent")
            val files = info.optJSONArray("files")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
                .map { File(it.optInt("id").toString(), it.optString("name").ifBlank { it.optString("short_name") }, it.optLong("size")) }
            if (files.isEmpty() || !(info.optBoolean("download_present") || info.optBoolean("download_finished"))) {
                note("TorBox: not cached (${info.optString("download_state")})")
                throw notCached("TorBox", (info.optDouble("progress", -1.0) * 100).toInt().takeIf { it >= 0 })
            }
            val file = pick(files, want) ?: throw Problem("There's no video file in this torrent")
            onStep("Getting the stream from TorBox…")
            val link = data(http.get("$api/torrents/requestdl?token=${enc(c.token)}&torrent_id=$id&file_id=${file.id}"), "requestdl")
            return (link as? String)?.takeIf { it.startsWith("http") } ?: throw Problem("TorBox gave no link for ${base(file.path)}")
        }

        /** Torrents, Usenet and web downloads (the last two need a plan with them: left out otherwise). */
        override fun cloud(): List<CloudItem> = listOf("torrents", "usenet", "webdl").flatMap { kind ->
            val all = ArrayList<JSONObject>()
            var offset = 0
            while (true) {
                val a = runCatching { data(http.get("$api/$kind/mylist?bypass_cache=true&offset=$offset&limit=1000", auth()), "$kind list") as? JSONArray }
                    .getOrElse { if (kind == "torrents") throw it else null } ?: break
                for (i in 0 until a.length()) a.optJSONObject(i)?.let(all::add)
                if (a.length() < 1000 || offset >= 4000) break
                offset += 1000
            }
            all.map { o ->
                val ready = o.optBoolean("download_finished") || o.optBoolean("download_present")
                CloudItem(o.optString("id"), kind, o.optString("name"), o.optLong("size"), ready,
                    (o.optDouble("progress", -1.0) * 100).toInt().takeIf { it >= 0 && !ready },
                    o.optJSONArray("files")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
                        .map { File(it.optInt("id").toString(), it.optString("name").ifBlank { it.optString("short_name") }, it.optLong("size")) },
                    o.optString("created_at").ifBlank { null }?.let { parseIso(it) })
            }
        }

        override fun cloudLink(item: CloudItem, file: File): String {
            val idParam = when (item.type) { "usenet" -> "usenet_id"; "webdl" -> "web_id"; else -> "torrent_id" }
            val link = data(http.get("$api/${item.type}/requestdl?token=${enc(c.token)}&$idParam=${enc(item.id)}&file_id=${enc(file.id)}&redirect=false"), "requestdl")
            return (link as? String)?.takeIf { it.startsWith("http") } ?: throw Problem("TorBox gave no link for ${base(file.path)}")
        }
    }

    // ---- AllDebrid (api.alldebrid.com; key or PIN) ----

    internal class AllDebrid(private val c: Creds, private val http: Http) : Service {
        private val api = "https://api.alldebrid.com"
        private fun auth() = mapOf("Authorization" to "Bearer ${c.token}")

        private fun data(r: Response, what: String): JSONObject {
            val o = runCatching { JSONObject(r.body) }.getOrNull()
            if (o != null && o.optString("status") == "success") return o.optJSONObject("data") ?: JSONObject()
            val err = o?.optJSONObject("error")
            val code = err?.optString("code").orEmpty()
            note("AllDebrid: $what → HTTP ${r.code} $code")
            throw when {
                code.startsWith("AUTH_BAD") || code == "AUTH_MISSING_APIKEY" -> Problem("AllDebrid doesn't accept this API key. Sign in again.", signedOut = true)
                code == "AUTH_BLOCKED" -> Problem("AllDebrid blocked this sign-in from a new device: confirm it from the email AllDebrid sent, then try again.")
                code == "AUTH_USER_BANNED" -> Problem("This AllDebrid account is banned")
                code.endsWith("MUST_BE_PREMIUM") -> Problem("This needs a premium AllDebrid account")
                code == "MAGNET_NO_SERVER" -> Problem("AllDebrid doesn't allow servers or VPNs here (see alldebrid.com/vpn)")
                code == "MAGNET_TOO_MANY_ACTIVE" -> Problem("AllDebrid has too many active torrents on your account. Remove some on alldebrid.com.")
                code.startsWith("MAGNET_INVALID") -> Problem("AllDebrid says this torrent is invalid")
                else -> Problem("AllDebrid: ${err?.optString("message").orEmpty().ifBlank { code.ifBlank { "error" } }}")
            }
        }

        override fun account(): Account {
            val u = data(http.get("$api/v4/user", auth()), "user").optJSONObject("user") ?: throw Problem("AllDebrid sent no account details")
            val until = u.optString("premiumUntil").toLongOrNull()?.takeIf { it > 0 }?.times(1000)
            return Account(u.optString("username").ifBlank { null }, u.optBoolean("isPremium"), until)
        }

        override fun startCode(): Code {
            val d = data(http.get("$api/v4.1/pin/get"), "pin")
            return Code(d.getString("pin"), d.optString("base_url", "https://alldebrid.com/pin/"), d.optString("user_url").ifBlank { null },
                d.optInt("expires_in", 600), 5, d.getString("check") + "|" + d.getString("pin"))
        }

        override fun pollCode(code: Code): Creds? {
            val (check, pin) = code.deviceCode.split('|', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            val r = http.form("$api/v4/pin/check", listOf("check" to check, "pin" to pin))
            val o = runCatching { JSONObject(r.body) }.getOrNull()
            if (o == null || r.code >= 500) return null // a passing hiccup: asked again
            if (o.optString("status") != "success") throw Problem("The AllDebrid PIN expired. Start again.")
            val d = o.optJSONObject("data") ?: return null
            if (!d.optBoolean("activated")) return null
            return Creds(Kind.ALLDEBRID, d.optString("apikey").ifBlank { null } ?: return null)
        }

        override fun resolve(magnet: String, hash: String, want: Want, onStep: (String) -> Unit): String {
            onStep("Adding it to AllDebrid…")
            val m = data(http.form("$api/v4/magnet/upload", listOf("magnets[]" to magnet), auth()), "upload")
                .optJSONArray("magnets")?.optJSONObject(0) ?: throw Problem("AllDebrid didn't add the torrent")
            m.optJSONObject("error")?.let { e -> note("AllDebrid: upload error ${e.optString("code")}"); throw Problem("AllDebrid: ${e.optString("message")}") }
            val id = m.optLong("id").takeIf { it > 0 } ?: throw Problem("AllDebrid didn't say which torrent it added")
            note("AllDebrid: added, ready=${m.optBoolean("ready")}")
            if (!m.optBoolean("ready")) {
                var ready = false
                var st: JSONObject? = null
                for (i in 0 until 4) {
                    sleep(1000)
                    val s = data(http.form("$api/v4.1/magnet/status", listOf("id" to id.toString()), auth()), "status")
                    st = s.optJSONArray("magnets")?.optJSONObject(0) ?: s.optJSONObject("magnets")
                    val code = st?.optInt("statusCode") ?: 0
                    if (code == 4) { ready = true; break }
                    if (code >= 5) throw Problem("AllDebrid couldn't use this torrent (${st?.optString("status")})")
                }
                if (!ready) {
                    val size = st?.optLong("size") ?: 0L
                    throw notCached("AllDebrid", if (size > 0) (100 * (st?.optLong("downloaded") ?: 0L) / size).toInt() else null)
                }
            }
            val tree = data(http.form("$api/v4/magnet/files", listOf("id[]" to id.toString()), auth()), "files")
                .optJSONArray("magnets")?.optJSONObject(0)?.optJSONArray("files") ?: throw Problem("AllDebrid listed no files")
            val files = ArrayList<File>()
            fun walk(a: JSONArray, dir: String) {
                for (i in 0 until a.length()) {
                    val f = a.optJSONObject(i) ?: continue
                    val path = if (dir.isEmpty()) f.optString("n") else "$dir/${f.optString("n")}"
                    f.optJSONArray("e")?.let { walk(it, path) } ?: run {
                        val l = f.optString("l").ifBlank { null } ?: return@run
                        files += File(l, path, f.optLong("s"), l)
                    }
                }
            }
            walk(tree, "")
            val file = pick(files, want) ?: throw Problem("There's no video file in this torrent")
            onStep("Getting the stream from AllDebrid…")
            return unlock(file)
        }

        private fun unlock(file: File): String {
            val u = data(http.form("$api/v4/link/unlock", listOf("link" to file.link!!), auth()), "unlock")
            u.optString("link").takeIf { it.startsWith("http") }?.let { return it }
            // Some links take a moment ("delayed"): asked again for up to 30 seconds.
            val delayed = u.optString("delayed").ifBlank { null } ?: throw Problem("AllDebrid gave no link for ${base(file.path)}")
            for (i in 0 until 15) {
                sleep(2000)
                val d = data(http.form("$api/v4/link/delayed", listOf("id" to delayed), auth()), "delayed")
                when (d.optInt("status")) {
                    2 -> return d.optString("link")
                    3 -> throw Problem("AllDebrid couldn't make the link")
                }
            }
            throw Problem("AllDebrid is still preparing the link. Try again in a minute.")
        }

        override fun cloud(): List<CloudItem> {
            val d = data(http.get("$api/v4.1/magnet/status", auth()), "status")
            val a = d.optJSONArray("magnets") ?: JSONArray()
            return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { m ->
                val ready = m.optInt("statusCode") == 4
                val size = m.optLong("size")
                CloudItem(m.optLong("id").toString(), "magnet", m.optString("filename"), size, ready,
                    if (!ready && size > 0) (100 * m.optLong("downloaded") / size).toInt() else null,
                    added = m.optLong("uploadDate").takeIf { it > 0 }?.times(1000))
            }
        }

        override fun cloudFiles(item: CloudItem): List<File> {
            val tree = data(http.form("$api/v4/magnet/files", listOf("id[]" to item.id), auth()), "files")
                .optJSONArray("magnets")?.optJSONObject(0)?.optJSONArray("files") ?: return emptyList()
            val files = ArrayList<File>()
            fun walk(a: JSONArray, dir: String) {
                for (i in 0 until a.length()) {
                    val f = a.optJSONObject(i) ?: continue
                    val path = if (dir.isEmpty()) f.optString("n") else "$dir/${f.optString("n")}"
                    f.optJSONArray("e")?.let { walk(it, path) } ?: run {
                        val l = f.optString("l").ifBlank { null } ?: return@run
                        files += File(l, path, f.optLong("s"), l)
                    }
                }
            }
            walk(tree, "")
            return files
        }

        override fun cloudLink(item: CloudItem, file: File): String = unlock(file)
    }

    // ---- Premiumize (www.premiumize.me/api; API key) ----

    internal class Premiumize(private val c: Creds, private val http: Http) : Service {
        private val api = "https://www.premiumize.me/api"
        private fun auth() = mapOf("Authorization" to "Bearer ${c.token}")

        private fun ok(r: Response, what: String): JSONObject {
            val o = json(r, "Premiumize")
            if (o.optString("status") == "success") return o
            val msg = o.optString("message")
            note("Premiumize: $what → HTTP ${r.code} ${o.optString("code")}")
            throw if (o.optString("code") == "authentication_failed" || msg.contains("not logged in", true))
                Problem("Premiumize doesn't accept this API key. Check it at premiumize.me/account and sign in again.", signedOut = true)
            else Problem("Premiumize: ${msg.ifBlank { "error" }}")
        }

        override fun account(): Account {
            val o = ok(http.get("$api/account/info", auth()), "account")
            val until = o.optLong("premium_until", 0).takeIf { it > 0 }?.times(1000)
            return Account(o.optString("customer_id").ifBlank { null }, until != null && until > System.currentTimeMillis(), until)
        }

        override fun cached(hashes: List<String>): Map<String, Boolean> {
            val out = HashMap<String, Boolean>()
            hashes.chunked(80).forEach { part ->
                val o = ok(http.form("$api/cache/check", part.map { "items[]" to it }, auth()), "cache/check")
                val a = o.optJSONArray("response")
                part.forEachIndexed { i, h -> out[h] = a?.optBoolean(i) == true }
            }
            return out
        }

        override fun resolve(magnet: String, hash: String, want: Want, onStep: (String) -> Unit): String {
            onStep("Asking Premiumize…")
            val cached = runCatching { cached(listOf(hash))[hash] }.getOrNull()
            if (cached == false) { note("Premiumize: not cached"); throw notCached("Premiumize", null) }
            val o = ok(http.form("$api/transfer/directdl", listOf("src" to magnet), auth()), "directdl")
            val files = o.optJSONArray("content")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
                .mapNotNull { f -> f.optString("link").ifBlank { null }?.let { File(it, f.optString("path"), f.optLong("size"), it) } }
            val file = pick(files, want) ?: throw Problem("There's no video file in this torrent")
            return file.link!!
        }

        /** Every file in the cloud, grouped by its top folder (a loose file is an item of its own). */
        override fun cloud(): List<CloudItem> {
            val o = ok(http.get("$api/item/listall", auth()), "listall")
            val a = o.optJSONArray("files") ?: JSONArray()
            val files = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { f ->
                Triple(f.optString("path").ifBlank { f.optString("name") }, File(f.optString("id"), f.optString("path").ifBlank { f.optString("name") },
                    f.optLong("size"), f.optString("link").ifBlank { null }), f.optLong("created_at").takeIf { it > 0 }?.times(1000))
            }
            return files.groupBy { (path, _, _) -> if ('/' in path) path.substringBefore('/') else path }.map { (top, list) ->
                CloudItem(top, "folder", top, list.sumOf { it.second.size }, true, null, list.map { it.second }, list.mapNotNull { it.third }.maxOrNull())
            }
        }

        override fun cloudLink(item: CloudItem, file: File): String {
            file.link?.let { return it }
            val d = ok(http.get("$api/item/details?id=${enc(file.id)}", auth()), "details")
            return d.optString("link").ifBlank { null } ?: throw Problem("Premiumize gave no link for ${base(file.path)}")
        }
    }

    // ---- Small helpers ----

    private fun parseIso(s: String): Long? = runCatching { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.Instant.parse(s).toEpochMilli() }.getOrNull()

    private fun maskEmail(e: String): String = e.substringBefore('@').take(2) + "…@" + e.substringAfter('@', "")
}
