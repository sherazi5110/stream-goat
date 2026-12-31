package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.newSubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.getQualityFromName
import com.lagradost.cloudstream3.utils.newExtractorLink
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Nuvio plugins: small scripts that find streams for a film or an episode, from repositories (a manifest.json that
 * lists them) people add themselves; the app ships none and doesn't check them. Their streams join those of the
 * Stremio add-ons on titles of Stremio catalogs, and on titles opened from Discover. The scripts run in
 * [NuvioRuntime]; which repositories there are and what's switched on is kept in a settings store (so it's in backups),
 * the scripts themselves in files, downloaded again when they're missing.
 */
object NuvioPlugins {
    data class Plugin(
        val id: String, val name: String, val version: String, val description: String, val file: String,
        val types: List<String>, val languages: List<String>, val logo: String?,
        /** What the repository suggests; [enabled] is what counts. */
        val suggested: Boolean, val enabled: Boolean,
    ) {
        fun serves(series: Boolean) = types.isEmpty() || types.any { if (series) it in SERIES else it == "movie" || it == "movies" }
        /** "v1.2 · Films, series · EN" */
        fun summary(): String = listOfNotNull(
            version.takeIf { it.isNotBlank() }?.let { "v$it" },
            listOfNotNull("Films".takeIf { serves(false) }, "series".takeIf { serves(true) }).joinToString(", ").replaceFirstChar { it.uppercase() }.ifBlank { null },
            languages.take(4).joinToString(", ") { it.uppercase() }.ifBlank { null },
        ).joinToString(" · ")
    }

    data class Repo(val url: String, val name: String, val description: String, val enabled: Boolean, val plugins: List<Plugin>)

    /** How a plugin did the last time it was asked, for the list ("3 streams · 2.1 s", or why it failed). */
    data class LastRun(val streams: Int, val ms: Long, val error: String?) {
        override fun toString() = error ?: ((if (streams == 0) "Nothing found" else "$streams stream${if (streams == 1) "" else "s"}") + " · %.1f s".format(java.util.Locale.US, ms / 1000.0))
    }

    private val SERIES = setOf("tv", "series", "show", "anime", "other")
    private const val MAX_CODE = 5 * 1024 * 1024
    private const val DAY_MS = 24 * 3600_000L

    private val prefs get() = App.context.getSharedPreferences("nuvio_plugins", 0)
    private val folder get() = File(App.context.getFilesDir(), "nuvio").apply { mkdirs() }
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    val lastRuns = ConcurrentHashMap<String, LastRun>()

    /** Calls [listener] when repositories or switches change, until the function it gives back is called. */
    fun onChange(listener: () -> Unit): () -> Unit { listeners += listener; return { listeners -= listener } }

    internal fun log(level: String, text: String) { if (level == "W" || level == "E") android.util.Log.w("nuvio", text) else android.util.Log.i("nuvio", text) }

    // ---------- repositories ----------

    /** Pictures of the page: these instead of the stored ones. */
    @Volatile internal var forTests: List<Repo>? = null

    fun repos(): List<Repo> = forTests ?: stored().mapNotNull { o -> runCatching { read(o) }.getOrNull() }

    private fun stored(): List<JSONObject> {
        val a = runCatching { JSONArray(prefs.getString("repos", "[]")) }.getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }

    private fun save(list: List<JSONObject>) {
        prefs.edit().putString("repos", JSONArray(list).toString()).apply()
        // Sources found before the change would be shown for another 20 minutes.
        Engine.trimSessions()
        listeners.forEach { it() }
    }

    private fun read(o: JSONObject): Repo {
        val url = o.getString("url")
        val choice = o.optJSONObject("choice") ?: JSONObject()
        val plugins = o.getJSONArray("plugins")
        return Repo(url, o.optString("name").ifBlank { shortName(url) }, o.optString("description"), o.optBoolean("enabled", true),
            (0 until plugins.length()).mapNotNull { plugins.optJSONObject(it) }.mapNotNull { plugin(url, it, choice) }.distinctBy { it.id })
    }

    private fun strings(v: Any?): List<String> = when (v) {
        is JSONArray -> (0 until v.length()).map { v.optString(it) }.filter { it.isNotBlank() }
        is String -> listOf(v).filter { it.isNotBlank() }
        else -> emptyList()
    }

    private fun plugin(repo: String, o: JSONObject, choice: JSONObject): Plugin? {
        val file = o.optString("filename").ifBlank { o.optString("file") }.ifBlank { o.optString("url") }.ifBlank { return null }
        val key = o.optString("id").ifBlank { file }
        // "android" stands for every device here: plugins name the phone systems Nuvio runs on.
        val only = strings(o.opt("supportedPlatforms")).map { it.lowercase() }
        if (only.isNotEmpty() && "android" !in only) return null
        if (strings(o.opt("disabledPlatforms")).any { it.equals("android", true) }) return null
        val suggested = o.optBoolean("enabled", true)
        return Plugin("$repo#$key", o.optString("name").ifBlank { key }, o.optString("version"), o.optString("description"), file,
            strings(o.opt("supportedTypes")).map { it.lowercase() }, strings(o.opt("contentLanguage")), o.optString("logo").takeIf { it.startsWith("http") },
            suggested, choice.optBoolean(key, suggested))
    }

    private fun shortName(url: String): String = Regex("raw\\.githubusercontent\\.com/([^/]+/[^/]+)").find(url)?.groupValues?.get(1)
        ?: url.substringAfter("://").removeSuffix("/manifest.json")

    /** What people paste (a manifest, its folder, a GitHub page, nuvio://…) → the manifest's address. */
    fun normalize(input: String): String {
        var url = input.trim().substringBefore('#')
        if (url.startsWith("nuvio://", true)) url = "https://" + url.drop("nuvio://".length)
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) url = "https://$url"
        val query = url.substringAfter('?', "").let { if (it.isEmpty()) "" else "?$it" }
        url = url.substringBefore('?').trimEnd('/')
        Regex("^https?://(?:www\\.)?github\\.com/([^/]+)/([^/]+?)(?:\\.git)?(?:/(?:tree|blob|raw)/(.+))?$", RegexOption.IGNORE_CASE).find(url)?.let {
            url = "https://raw.githubusercontent.com/${it.groupValues[1]}/${it.groupValues[2]}/${it.groupValues[3].ifBlank { "HEAD" }}"
        }
        if (!url.endsWith(".json", true)) url += "/manifest.json"
        return url + query
    }

    /** The plugins a manifest lists: a plain list, or an object with them under "scrapers". Null when it isn't one. */
    internal fun parse(url: String, text: String): JSONObject? {
        val t = text.trim().removePrefix("\uFEFF")
        val root = if (t.startsWith("[")) null else runCatching { JSONObject(t) }.getOrNull() ?: return null
        val list = if (root == null) runCatching { JSONArray(t) }.getOrNull()
            else root.optJSONArray("scrapers") ?: root.optJSONArray("providers") ?: root.optJSONArray("plugins")
        val plugins = list?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty().filter { plugin(url, it, JSONObject()) != null }
        if (plugins.isEmpty()) return null
        return JSONObject().put("url", url).put("name", root?.optString("name").orEmpty()).put("description", root?.optString("description").orEmpty())
            .put("plugins", JSONArray(plugins))
    }

    /** Adds a repository (or reads one again) and downloads its plugins. Throws with a readable reason. */
    suspend fun add(input: String): Repo {
        require(input.isNotBlank()) { "Enter the repository's address" }
        val url = normalize(input)
        val r = app.get(url, timeout = 20, headers = mapOf("Cache-Control" to "no-cache"))
        if (!r.isSuccessful) throw IllegalArgumentException(if (r.code == 404) "There's no plugin repository at this address" else "The address answered HTTP ${r.code}")
        val text = r.text
        val new = parse(url, text) ?: throw IllegalArgumentException(
            if ("\"resources\"" in text) "This is a Stremio add-on: add it under Stremio add-ons" else "That address doesn't list any Nuvio plugins")
        val old = stored().firstOrNull { it.optString("url") == url }
        val was = old?.let { runCatching { read(it) }.getOrNull() }?.plugins.orEmpty().associateBy { it.id }
        new.put("enabled", old?.optBoolean("enabled", true) ?: true).put("choice", old?.optJSONObject("choice") ?: JSONObject()).put("checked", System.currentTimeMillis())
        val repo = read(new)
        val got = AtomicInteger()
        coroutineScope {
            val slots = Semaphore(6)
            repo.plugins.map { p -> async { slots.withPermit {
                runCatching { download(repo.url, p) }.onSuccess { got.incrementAndGet() }.onFailure { log("W", "${p.name}: $it") }
            } } }.awaitAll()
        }
        if (got.get() == 0 && was.isEmpty()) throw IllegalArgumentException("Its plugins couldn't be downloaded")
        // The list may have changed while this was loading: only this repository's entry is replaced.
        synchronized(this) {
            val now = stored()
            val at = now.indexOfFirst { it.optString("url") == url }
            if (at < 0) save(now + new)
            else save(now.toMutableList().also { list ->
                new.put("enabled", list[at].optBoolean("enabled", true)).put("choice", list[at].optJSONObject("choice") ?: JSONObject())
                list[at] = new
            })
        }
        (was.keys - repo.plugins.map { it.id }.toSet()).forEach { codeFile(it).delete() }
        return read(new)
    }

    fun remove(url: String) = synchronized(this) {
        repos().firstOrNull { it.url == url }?.plugins?.forEach { codeFile(it.id).delete(); lastRuns.remove(it.id) }
        save(stored().filterNot { it.optString("url") == url })
    }

    private fun change(url: String, edit: (JSONObject) -> Unit) = synchronized(this) { save(stored().onEach { if (it.optString("url") == url) edit(it) }) }

    fun setEnabled(repo: Repo, on: Boolean) = change(repo.url) { it.put("enabled", on) }

    fun setEnabled(plugins: List<Plugin>, on: Boolean) {
        val repo = plugins.firstOrNull()?.id?.substringBeforeLast('#') ?: return
        change(repo) { o -> o.put("choice", (o.optJSONObject("choice") ?: JSONObject()).also { c -> plugins.forEach { p -> c.put(p.id.removePrefix("$repo#"), on) } }) }
    }

    /** Reads every repository again; the names of those that couldn't be reached. */
    suspend fun updateAll(olderThanMs: Long = 0): List<String> = stored().filter { System.currentTimeMillis() - it.optLong("checked") >= olderThanMs }.mapNotNull { o ->
        val url = o.optString("url")
        runCatching { add(url) }.exceptionOrNull()?.let { log("W", "$url: $it"); o.optString("name").ifBlank { shortName(url) } }
    }

    /** At start: once a day, new versions of the plugins in use. */
    suspend fun autoUpdate() { updateAll(DAY_MS) }

    // ---------- the scripts ----------

    private fun codeFile(id: String): File = File(folder, java.security.MessageDigest.getInstance("SHA-256").digest(id.toByteArray())
        .take(16).joinToString("") { "%02x".format(it) } + ".js")

    private suspend fun download(repo: String, p: Plugin): String {
        val url = java.net.URI(repo).resolve(p.file.trim().replace(" ", "%20")).toString()
        require(url.startsWith("http://") || url.startsWith("https://")) { "Not an address: $url" }
        val r = app.get(url, timeout = 30, headers = mapOf("Cache-Control" to "no-cache"))
        if (!r.isSuccessful) throw IllegalArgumentException("HTTP ${r.code}")
        val code = r.text
        require(code.length in 1..MAX_CODE) { "Too large" }
        val file = codeFile(p.id)
        val part = File(file.path + ".part")
        part.writeText(code)
        if (!part.renameTo(file)) { file.delete(); part.renameTo(file) }
        return code
    }

    /** From its file; after restoring a backup there's none yet. */
    private suspend fun code(p: Plugin): String = codeFile(p.id).takeIf { it.isFile }?.readText() ?: download(p.id.substringBeforeLast('#'), p)

    // ---------- streams ----------

    /** The plugins that are asked for a film (or an episode). */
    fun active(series: Boolean): List<Plugin> = repos().filter { it.enabled }.flatMap { it.plugins }.filter { it.enabled && it.serves(series) }

    /** A film or episode of a Stremio catalog: "tt123", "tt123:1:2", "tmdb:55" or "tmdb:55:1:2". */
    data class Title(val imdb: String?, val tmdb: Int?, val series: Boolean, val season: Int?, val episode: Int?) {
        companion object {
            fun of(type: String, id: String): Title? {
                val parts = id.split(':')
                val (imdb, tmdb, rest) = when {
                    parts[0].matches(Regex("tt\\d+")) -> Triple(parts[0], null, parts.drop(1))
                    parts[0] == "tmdb" && parts.getOrNull(1)?.toIntOrNull() != null -> Triple(null, parts[1].toInt(), parts.drop(2))
                    else -> return null
                }
                val series = type != "movie"
                val season = rest.getOrNull(0)?.toIntOrNull(); val episode = rest.getOrNull(1)?.toIntOrNull()
                if (series && (season == null || episode == null)) return null
                return Title(imdb, tmdb, series, season.takeIf { series }, episode.takeIf { series })
            }
        }
    }

    private val tmdbIds = ConcurrentHashMap<String, Int>()

    /** Plugins know titles by their TMDB id: from TMDB with the user's key, else from Cinemeta, which has it too. */
    private suspend fun tmdbId(t: Title): Int? {
        t.tmdb?.let { return it }
        val imdb = t.imdb ?: return null
        tmdbIds[imdb]?.let { return it }
        val id = runCatching { Metadata.tmdbForImdb(imdb) }.getOrNull() ?: runCatching {
            JSONObject(app.get("${Metadata.cinemetaBase}/meta/${if (t.series) "series" else "movie"}/$imdb.json", timeout = 15).text)
                .optJSONObject("meta")?.let { m -> m.optInt("moviedb_id").takeIf { it > 0 } ?: m.optString("tmdb_id").toIntOrNull() }
        }.getOrNull()
        return id?.takeIf { it > 0 }?.also { tmdbIds[imdb] = it }
    }

    private val slots by lazy { Semaphore(PARALLEL) }

    /** Asks every active plugin for [title]; streams are passed on as each one answers. True when there were any. */
    suspend fun links(title: Title, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val plugins = active(title.series)
        if (plugins.isEmpty()) return false
        val tmdb = tmdbId(title) ?: run { log("W", "No TMDB id for ${title.imdb}"); return false }
        val found = AtomicInteger()
        coroutineScope {
            plugins.forEach { p -> launch { slots.withPermit {
                val started = System.currentTimeMillis()
                fun ended(n: Int, error: String?) { lastRuns[p.id] = LastRun(n, System.currentTimeMillis() - started, error) }
                try {
                    val type = if (!title.series) "movie" else if ("series" in p.types && "tv" !in p.types) "series" else "tv"
                    val streams = NuvioRuntime.run(p.name, code(p), tmdb.toString(), type, title.season, title.episode)
                    var n = 0
                    for (i in 0 until streams.length()) {
                        val s = streams.optJSONObject(i) ?: continue
                        if (runCatching { stream(p, s, subtitleCallback) }.getOrNull()?.let(callback) != null) n++
                    }
                    found.addAndGet(n)
                    ended(n, null)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (t: Throwable) {
                    ended(0, t.message ?: t.toString())
                    log("W", "${p.name}: ${t.message ?: t}")
                }
            } } }
        }
        return found.get() > 0
    }

    private fun JSONObject.text(key: String): String = when (val v = opt(key)) { null, JSONObject.NULL -> ""; is JSONObject, is JSONArray -> ""; else -> v.toString() }.trim()
        .takeIf { it != "undefined" && it != "null" && !it.startsWith("[object") } ?: ""

    private fun JSONObject.map(key: String): Map<String, String> = optJSONObject(key)?.let { h -> h.keys().asSequence().toList().associateWith { h.text(it) }.filterValues { it.isNotEmpty() } }.orEmpty()

    /** One stream as a plugin describes it → a source for the player; null when there's nothing to play. */
    internal suspend fun stream(p: Plugin, s: JSONObject, subtitleCallback: (SubtitleFile) -> Unit): ExtractorLink? {
        val address = s.optJSONObject("url")
        val hash = s.text("infoHash").takeIf { it.matches(Regex("[0-9a-fA-F]{40}")) }
        val url = (address?.text("url") ?: s.text("url")).ifBlank { hash?.let { Torrents.magnet(it, s.text("title").ifBlank { null }, emptyList(), null) } ?: return null }
        val magnet = url.startsWith("magnet:")
        if (!magnet && !url.startsWith("http://") && !url.startsWith("https://")) return null
        val hints = s.optJSONObject("behaviorHints")
        val headers = s.map("headers").ifEmpty { address?.map("headers").orEmpty() }.ifEmpty { hints?.optJSONObject("proxyHeaders")?.map("request").orEmpty() }
        val title = listOf(s.text("name"), s.text("title"), s.text("quality"), s.text("size"), s.text("language")).map { it.replace(Regex("\\s+"), " ") }.filter { it.isNotBlank() }
            // Plugins repeat themselves: "X 1080p", then "1080p".
            .fold(emptyList<String>()) { all, part -> if (all.any { it.contains(part, true) }) all else all.filterNot { part.contains(it, true) } + part }.joinToString(" · ")
        val kind = s.text("type").lowercase(); val path = url.substringBefore('?').lowercase()
        val type = when {
            magnet -> ExtractorLinkType.MAGNET
            path.endsWith(".m3u8") || kind in setOf("hls", "m3u8") -> ExtractorLinkType.M3U8
            path.endsWith(".mpd") || kind in setOf("dash", "mpd") -> ExtractorLinkType.DASH
            path.endsWith(".mp4") || path.endsWith(".mkv") -> ExtractorLinkType.VIDEO
            else -> null
        }
        val subtitles = s.optJSONArray("subtitles")
        for (i in 0 until (subtitles?.length() ?: 0)) {
            val sub = subtitles?.optJSONObject(i) ?: continue
            val link = sub.text("url").takeIf { it.startsWith("http") } ?: continue
            val language = sub.text("language").ifBlank { sub.text("lang") }.ifBlank { sub.text("label") }.ifBlank { sub.text("name") }.ifBlank { "und" }
            subtitleCallback(newSubtitleFile(OnlineSubtitles.languageName(language), link) { sub.map("headers").takeIf { it.isNotEmpty() }?.let { this.headers = it } })
        }
        return newExtractorLink(p.name, (if (magnet) "🧲 " else "") + title.ifBlank { p.name }, url, type) {
            this.headers = headers
            headers.entries.firstOrNull { it.key.equals("Referer", true) }?.let { referer = it.value }
            quality = getQualityFromName(size.find("${s.text("quality")} $title")?.value?.let { if (it.equals("4k", true) || it.equals("uhd", true)) "2160p" else it.lowercase() })
        }
    }

    private val size = Regex("(2160|1440|1080|720|576|480|360|240)p|\\b(4k|uhd)\\b", RegexOption.IGNORE_CASE)

    /** How many plugins run at once: each has a thread and a script engine of its own. */
    private val PARALLEL get() = when (Memory.level) { Memory.Level.SAVER -> 2; Memory.Level.BALANCED -> 4; else -> 6 }
}
