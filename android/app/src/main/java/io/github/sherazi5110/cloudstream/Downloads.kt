package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newSubtitleFile
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.coroutineContext

/**
 * Downloads for watching offline. A download is one movie or episode: the extension is asked for
 * its sources, the best one that can be saved (a direct file or HLS; not DASH or torrents) is
 * written to the downloads folder, with subtitles beside it. HLS segments are joined into one
 * file (AES-128 decrypted). Downloads resume after a pause, a restart or a dropped connection.
 *
 * Downloaded episodes play through [OfflineApi], which keeps the extension's name and episode
 * data, so progress, Continue Watching and "watched" are shared with streaming.
 */
object Downloads {
    enum class State { QUEUED, RUNNING, PAUSED, DONE, FAILED }

    data class Item(
        val id: String, val profile: String,
        val apiName: String, val url: String, val title: String, val poster: String?, val type: String,
        val data: String, val label: String?, val season: Int?, val episode: Int?, val episodeName: String?,
        val file: String? = null, val state: State = State.QUEUED, val bytes: Long = 0, val total: Long = 0,
        val segmentsDone: Int = 0, val segments: Int = 0, val error: String? = null,
        val created: Long = System.currentTimeMillis(),
        val source: String? = null, val headers: Map<String, String> = emptyMap(), val hls: Boolean = false,
        val subtitles: List<String> = emptyList(), val retried: Boolean = false,
        /** What the viewer picked in the download chooser (null: the best source automatically). */
        val prefName: String? = null, val prefSource: String? = null,
        /** The highest quality to download (0: Settings → Player → Preferred quality). */
        val maxHeight: Int = 0,
        /** Multi-connection downloads: how many 4 MB pieces, and which are saved ("0110…"). */
        val chunks: Int = 0, val chunksDone: String = "",
        /** Bytes per second right now (not saved). */
        val speed: Long = 0,
        /** Retries of the same link that keep what's saved (not saved). */
        val tries: Int = 0,
        /** A separate audio track the source plays beside the picture (its address), saved into the same file. */
        val audio: String? = null,
        /** The audio kept as its own file when it couldn't go into the video's (played alongside it). */
        val audioFile: String? = null,
        /** The audio picked in the chooser (an [AudioOption.key]; null: Settings' audio language, then the default). */
        val prefAudio: String? = null,
        /** The last conversion: "Converted to MP4" or why it couldn't (shown under the download). */
        val convertNote: String? = null,
    ) {
        /** 0..1, or -1 when the size isn't known yet. */
        val progress: Double get() = when {
            state == State.DONE -> 1.0
            segments > 0 -> segmentsDone.toDouble() / segments
            total > 0 -> bytes.toDouble() / total
            else -> -1.0
        }
        val isEpisode get() = label != null

        /** Seconds left at the current speed, or -1 when it can't be told. */
        val secondsLeft: Long get() {
            if (state != State.RUNNING || speed <= 0) return -1
            val remaining = when {
                total > 0 -> total - bytes
                segments > 0 && segmentsDone > 0 -> (bytes.toDouble() / segmentsDone * (segments - segmentsDone)).toLong()
                else -> return -1
            }
            return (remaining / speed).coerceAtLeast(0)
        }
    }

    /** The viewer's choice in the download chooser: a source (by name and server) and the highest quality. */
    data class Choice(val name: String? = null, val source: String? = null, val maxHeight: Int = 0, val audio: String? = null)

    /** One audio a source offers (a language of a stream, or a separate audio file): [key] is what's saved. */
    data class AudioOption(val key: String, val label: String)

    /** Multi-connection downloads: piece size, and the smallest file worth splitting. */
    private val CHUNK get() = System.getProperty("cs.download.chunk")?.toLongOrNull() ?: (4L * 1024 * 1024)
    private val MIN_SPLIT get() = CHUNK * 2

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val items = ConcurrentHashMap<String, Item>()
    private val jobs = ConcurrentHashMap<String, Job>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val stateFile get() = File(App.context.filesDir, "downloads.json")
    @Volatile private var loaded = false
    @Volatile private var lastSave = 0L

    // ---------- where files go ----------

    /**
     * The app's own folder on shared storage (Android/data/<app>/files/Movies/Stream Goat): no storage
     * permission needed. Uninstalling the app removes it.
     */
    fun folder(): File =
        App.context.getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES)?.let { File(it, "Stream Goat") }
            ?: File(App.context.filesDir, "downloads")

    // ---------- the list ----------

    fun onChange(listener: () -> Unit): () -> Unit { listeners += listener; return { listeners -= listener } }
    private fun changed() = listeners.forEach { runCatching { it() } }
    /** Tells the Downloads tab to redraw (e.g. a title's saved details arrived). */
    fun refresh() = changed()

    /** This profile's downloads, newest first. */
    fun all(): List<Item> { ensureLoaded(); return items.values.filter { it.profile == Profiles.current.id }.sortedByDescending { it.created } }

    /** Running or waiting downloads of every profile (they all keep going after a profile switch). */
    fun active(): List<Item> { ensureLoaded(); return items.values.filter { it.state == State.RUNNING || it.state == State.QUEUED } }

    fun get(apiName: String, data: String): Item? { ensureLoaded(); return items[id(apiName, data)]?.takeIf { it.profile == Profiles.current.id } }

    /** The finished file for an episode, if it is downloaded and still on disk. */
    fun localFile(apiName: String, data: String): File? = get(apiName, data)?.takeIf { it.state == State.DONE }?.file?.let(::File)?.takeIf { it.isFile }

    /**
     * A download that can be watched before it's finished: one video file (not HLS) whose size and link are known.
     * It plays through [StreamProxy.wrapDownload]: the saved part from the phone, the rest from the source.
     */
    fun canPlayEarly(i: Item): Boolean = i.state != State.DONE && i.source != null && i.file != null &&
        (if (i.hls) i.segmentsDone > 0 else i.total > 0 && i.bytes > 0)

    fun playableEarly(apiName: String, data: String): Item? = get(apiName, data)?.takeIf(::canPlayEarly)

    /** By id, any profile: for the proxy that serves an unfinished download. */
    internal fun byId(id: String): Item? { ensureLoaded(); return items[id] }

    /**
     * Where byte [pos] of a download is saved right now, and how many bytes in a row from there are saved
     * (0: not yet). Null when the download is gone.
     */
    internal fun saved(id: String, pos: Long): Pair<File, Long>? {
        val i = byId(id) ?: return null
        val file = File(i.file ?: return null)
        val part = File(file.path + ".part")
        if (i.state == State.DONE || (file.isFile && !part.exists())) return file to (file.length() - pos).coerceAtLeast(0)
        if (!part.isFile) return part to 0
        if (i.chunks > 0 && i.chunksDone.length == i.chunks) {
            var k = (pos / CHUNK).toInt()
            var end = pos
            while (k < i.chunks && i.chunksDone[k] == '1') { end = minOf(i.total, (k + 1L) * CHUNK); k++ }
            return part to (end - pos).coerceAtLeast(0)
        }
        return part to (minOf(i.bytes, part.length()) - pos).coerceAtLeast(0)
    }

    /** Whether one connection is saving the file from the start and is close to [pos] (worth waiting for). */
    internal fun nearlyThere(id: String, pos: Long): Boolean {
        val i = byId(id) ?: return false
        return i.state == State.RUNNING && i.chunks == 0 && pos >= i.bytes && pos - i.bytes < 32L * 1024 * 1024
    }

    fun id(apiName: String, data: String): String =
        MessageDigest.getInstance("SHA-1").digest("$apiName\n$data".toByteArray()).take(10).joinToString("") { "%02x".format(it) }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            runCatching {
                val arr = JSONArray(stateFile.readText())
                for (i in 0 until arr.length()) fromJson(arr.getJSONObject(i)).let { items[it.id] = it }
            }
            loaded = true
        }
    }

    @Synchronized
    private fun save(force: Boolean = true) {
        val now = System.currentTimeMillis()
        if (!force && now - lastSave < 2000) return
        lastSave = now
        val arr = JSONArray(); items.values.sortedBy { it.created }.forEach { arr.put(toJson(it)) }
        stateFile.parentFile?.mkdirs()
        val tmp = File(stateFile.path + ".tmp")
        // A full device (ENOSPC) closed the app here (#152): the list is kept in memory and saved next time.
        try { tmp.writeText(arr.toString()); tmp.renameTo(stateFile) }
        catch (e: java.io.IOException) { tmp.delete(); android.util.Log.w("downloads", "Couldn't save the download list: ${e.message}") }
    }

    private fun update(id: String, persist: Boolean = true, f: (Item) -> Item): Item? {
        val next = items.computeIfPresent(id) { _, old -> f(old) } ?: return null
        save(force = persist)
        changed()
        return next
    }

    // ---------- actions ----------

    /** Restarts what was running or waiting when the app closed. */
    fun init() {
        ensureLoaded()
        // Leftovers of a conversion stopped when the app closed (the originals are untouched).
        runCatching { folder().walkTopDown().filter { it.name.endsWith(".converting.mp4") }.forEach { it.delete() } }
        items.values.filter { it.state == State.RUNNING }.forEach { items[it.id] = it.copy(state = State.QUEUED) }
        schedule()
    }

    fun start(api: MainAPI, response: LoadResponse, playable: Playable, choice: Choice? = null): Item {
        ensureLoaded()
        val id = id(api.name, playable.data)
        items[id]?.let { existing ->
            if (existing.state == State.FAILED || existing.state == State.PAUSED) resume(id)
            return items[id]!!
        }
        val item = Item(
            id, Profiles.current.id, api.name, response.url, response.name, response.posterUrl, response.type.name,
            playable.data, playable.label.takeIf { Engine.playables(response).size > 1 }, playable.season, playable.episode,
            playable.name, prefName = choice?.name, prefSource = choice?.source, maxHeight = choice?.maxHeight ?: 0, prefAudio = choice?.audio,
        )
        items[id] = item
        save(); changed()
        schedule()
        return item
    }

    fun pause(id: String) {
        // Stays in [jobs] until it has really stopped (it removes itself), so a quick Resume waits for it.
        jobs[id]?.cancel()
        update(id) { if (it.state == State.DONE) it else it.copy(state = State.PAUSED, speed = 0) }
        schedule()
    }

    fun resume(id: String) {
        update(id) { if (it.state == State.DONE) it else it.copy(state = State.QUEUED, error = null, retried = false, tries = 0) }
        schedule()
    }

    /** Deletes the saved copy (e.g. a broken file) and downloads it again from the extension. */
    fun redownload(id: String) {
        jobs[id]?.cancel()
        val item = items[id] ?: return
        if (converting(id) != null) return
        item.file?.let { File(it).delete(); File("$it.part").delete(); File("$it.parts").deleteRecursively(); File("$it.audio.part").delete(); File("$it.mux").delete() }
        item.audioFile?.let { File(it).delete() }
        item.subtitles.forEach { File(it).delete() }
        update(id) {
            it.copy(state = State.QUEUED, file = null, bytes = 0, total = 0, segmentsDone = 0, segments = 0, error = null, source = null,
                headers = emptyMap(), hls = false, subtitles = emptyList(), retried = false, chunks = 0, chunksDone = "", speed = 0, tries = 0,
                audio = null, audioFile = null)
        }
        schedule()
    }

    /** Stops it and deletes the file and its subtitles. */
    fun delete(id: String) {
        jobs[id]?.cancel()
        val item = items.remove(id) ?: return
        item.file?.let { File(it).delete(); File("$it.part").delete(); File("$it.parts").deleteRecursively(); File("$it.audio.part").delete(); File("$it.mux").delete() }
        item.audioFile?.let { File(it).delete() }
        item.subtitles.forEach { File(it).delete() }
        if (items.values.none { it.apiName == item.apiName && it.url == item.url }) DownloadMeta.forget(item.apiName, item.url)
        save(); changed()
        schedule()
    }

    @Synchronized
    private fun schedule() {
        val running = items.values.count { it.state == State.RUNNING && jobs[it.id]?.isActive == true }
        val waiting = items.values.filter { it.state == State.QUEUED }.sortedBy { it.created }.take((Settings.parallelDownloads - running).coerceAtLeast(0))
        for (item in waiting) {
            items[item.id] = item.copy(state = State.RUNNING)
            // A run that was paused, deleted or started again a moment ago may still be stopping: this one waits for
            // it, so two never write the same file.
            val previous = jobs[item.id]
            lateinit var job: Job
            job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                try {
                    previous?.let { withContext(kotlinx.coroutines.NonCancellable) { it.join() } }
                    ensureActive()
                    run(item.id)
                    update(item.id) { it.copy(state = State.DONE, error = null, speed = 0) }
                    // Keep the title's plot, year and pictures on the phone too, for watching offline.
                    items[item.id]?.let { done -> scope.launch { runCatching { DownloadMeta.fetch(done) } } }
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    // Paused or deleted meanwhile (the error is from its connection closing): the item isn't this
                    // run's any more, so nothing is marked or deleted.
                    if (!job.isActive) return@launch
                    android.util.Log.w("downloads", "${item.title} ${item.label.orEmpty()}: $t")
                    val current = items[item.id]
                    // A dropped connection or a busy server: try the same link again a few times and carry on from
                    // what's saved, instead of throwing it away. Only a link that's gone (401/403/404/410) is fetched anew.
                    val code = Regex("^HTTP (\\d{3})").find(t.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
                    val gone = code in setOf(401, 403, 404, 410)
                    if (current != null && current.source != null && !gone && current.tries < 4) {
                        update(item.id) { it.copy(speed = 0, error = "Retrying…") }
                        kotlinx.coroutines.delay(3000L * (current.tries + 1))
                        update(item.id) { it.copy(state = State.QUEUED, error = null, tries = it.tries + 1) }
                    } else if (current != null && !current.retried && current.source != null) {
                        // Links often expire: ask the extension again, once, and start over.
                        current.file?.let { File(it).delete(); File("$it.part").delete(); File("$it.parts").deleteRecursively() }
                        update(item.id) { it.copy(state = State.QUEUED, source = null, bytes = 0, total = 0, segmentsDone = 0, segments = 0, chunks = 0, chunksDone = "", speed = 0, retried = true, tries = 0) }
                    } else update(item.id) { it.copy(state = State.FAILED, error = t.message ?: t.toString(), speed = 0) }
                } finally {
                    // Only its own entry: after a quick Pause → Resume the new run is registered under the same id
                    // (removing that left it running where Pause and Delete couldn't reach it).
                    jobs.remove(item.id, job)
                    schedule()
                }
            }
            jobs[item.id] = job
            job.start()
        }
        if (waiting.isNotEmpty()) { save(); changed() }
    }

    // ---------- the work ----------

    private suspend fun run(id: String) {
        var item = items[id] ?: return
        if (item.source == null) item = resolve(item)
        val dir = folder().apply { mkdirs() }
        if (!dir.isDirectory) throw IOException("Can't write to ${dir.path}")
        if (item.hls) hls(item) else {
            direct(item)
            items[id]?.takeIf { it.audio != null }?.let { withAudio(it) }
        }
    }

    /**
     * A single-file source whose sound comes separately: fetch the audio too and put both in one MP4. If Android
     * can't, the audio stays beside the video as its own file and plays along with it.
     */
    private suspend fun withAudio(item: Item) {
        val video = File(item.file ?: return)
        val audioUrl = item.audio ?: return
        val ext = audioUrl.substringBefore('?').substringAfterLast('.', "m4a").lowercase().takeIf { it.length in 2..4 } ?: "m4a"
        val audio = File(video.path + ".audio.$ext")
        if (!audio.isFile || audio.length() == 0L) {
            val tmp = File(audio.path + ".part")
            get(audioUrl, item.headers).use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code} for the audio")
                tmp.outputStream().use { out -> r.body.byteStream().copyTo(out, 256 * 1024) }
            }
            if (!tmp.renameTo(audio)) throw IOException("Can't save the audio")
        }
        finish(item, video, audio)
    }

    /**
     * The converter: rebuilds a finished download as one ordinary MP4 (picture and sound together, with an index so it
     * seeks) that plays in any player: old downloads saved as joined HLS pieces (.ts), or with the sound as its own
     * file. Nothing is re-encoded, so it takes seconds and keeps the quality. False if Android couldn't read it.
     */
    /** Downloads being converted right now and how far along (0..1). */
    private val converting = ConcurrentHashMap<String, Float>()
    fun converting(id: String): Float? = converting[id]

    /**
     * Rebuilds a finished download as one plain MP4. The original stays until the new file has passed a check,
     * so a failed or stopped conversion (app closed) never loses the video. The same video converts once at a time.
     */
    suspend fun convert(id: String): Boolean = withContext(Dispatchers.IO) {
        val item = items[id]?.takeIf { it.state == State.DONE } ?: return@withContext false
        val video = File(item.file ?: return@withContext false).takeIf { it.isFile } ?: return@withContext false
        if (converting.putIfAbsent(id, 0f) != null) return@withContext false
        try {
            val audio = item.audioFile?.let(::File)?.takeIf { it.isFile }
            val out = File(video.parentFile, video.nameWithoutExtension + ".converting.mp4")
            out.delete()
            changed()
            var lastShown = 0f
            val ok = Remux.mux(video, audio, out) { p ->
                converting[id] = p
                if (p - lastShown >= 0.01f) { lastShown = p; changed() }
            }
            if (!ok) {
                out.delete()
                update(id) { it.copy(convertNote = "Couldn't convert: ${Remux.lastError ?: "Android can't read this video"} (the original is kept)") }
                return@withContext false
            }
            val target = File(video.parentFile, video.nameWithoutExtension + ".mp4")
            // Swap safely: keep the original aside until the new file is in place.
            val old = File(video.parentFile, video.name + ".old")
            old.delete()
            if (!video.renameTo(old)) { out.delete(); throw IOException("Can't save the converted file in ${video.parent}") }
            if (target.exists() && target.path != video.path) target.delete()
            if (!out.renameTo(target)) {
                old.renameTo(video); out.delete(); throw IOException("Can't save the converted file in ${video.parent}")
            }
            old.delete()
            audio?.delete()
            update(id) { it.copy(file = target.path, audioFile = null, total = target.length(), bytes = target.length(), convertNote = "Converted to MP4: plays in VLC and other players") }
            true
        } finally {
            converting.remove(id)
            changed()
        }
    }

    /** Puts [audio] into [video] (and gives it an index so it seeks); otherwise keeps the audio beside it. */
    private fun finish(item: Item, video: File, audio: File?): Boolean {
        val mux = File(video.path + ".mux")
        if (Remux.mux(video, audio, mux)) {
            if (!video.delete() || !mux.renameTo(video)) throw IOException("Can't move the finished file to ${video.path}")
            audio?.delete()
            update(item.id) { it.copy(audioFile = null, total = video.length(), bytes = video.length()) }
            return true
        }
        if (audio != null) {
            val keep = File(video.parentFile, video.nameWithoutExtension + ".audio." + audio.extension.ifBlank { "m4a" })
            if (audio.path != keep.path) { keep.delete(); audio.renameTo(keep) }
            update(item.id) { it.copy(audioFile = keep.path) }
        }
        return false
    }

    /** The audio of the chosen picture quality in a master playlist, when it's kept apart (EXT-X-MEDIA). */
    internal fun audioFor(master: String, base: String, variant: String, prefer: String? = null): String? {
        val lines = master.lines().map { it.trim() }
        val inf = lines.indices.firstOrNull { i ->
            lines[i].startsWith("#EXT-X-STREAM-INF") &&
                lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.let { resolveUrl(base, it) } == variant
        }?.let { lines[it] } ?: return null
        val group = Regex("AUDIO=\"([^\"]+)\"").find(inf)?.groupValues?.get(1) ?: return null
        data class A(val uri: String, val lang: String, val default: Boolean)
        val options = lines.filter { it.startsWith("#EXT-X-MEDIA") && it.contains("TYPE=AUDIO") && it.contains("GROUP-ID=\"$group\"") }.mapNotNull { l ->
            val uri = Regex("URI=\"([^\"]+)\"").find(l)?.groupValues?.get(1) ?: return@mapNotNull null
            A(resolveUrl(base, uri), (Regex("LANGUAGE=\"([^\"]+)\"").find(l)?.groupValues?.get(1).orEmpty() + " " +
                Regex("NAME=\"([^\"]+)\"").find(l)?.groupValues?.get(1).orEmpty()).lowercase(), l.contains("DEFAULT=YES"))
        }
        // The audio picked in the chooser: in this quality's group, or (a source that keeps each language apart) any.
        if (prefer != null) {
            options.firstOrNull { it.lang.trim() == prefer }?.let { return it.uri }
            lines.filter { it.startsWith("#EXT-X-MEDIA") && it.contains("TYPE=AUDIO") }.firstOrNull { audioKey(it) == prefer }
                ?.let { l -> Regex("URI=\"([^\"]+)\"").find(l)?.groupValues?.get(1)?.let { return resolveUrl(base, it) } }
        }
        if (options.isEmpty()) return null
        val wanted = runCatching { Settings.audioLanguage }.getOrDefault("").split(',').map { it.trim().lowercase() }.filter { it.isNotBlank() }
        return (wanted.firstNotNullOfOrNull { w -> options.firstOrNull { it.lang.contains(w) } }
            ?: options.firstOrNull { it.default } ?: options.first()).uri
    }

    /** The key of an EXT-X-MEDIA audio line: its language and name, as [audioFor] compares them. */
    private fun audioKey(line: String) = (Regex("LANGUAGE=\"([^\"]+)\"").find(line)?.groupValues?.get(1).orEmpty() + " " +
        Regex("NAME=\"([^\"]+)\"").find(line)?.groupValues?.get(1).orEmpty()).lowercase().trim()

    /** The audio languages a stream offers (its master playlist's own audio), or a file source's separate audio files. */
    suspend fun audioOptions(link: ExtractorLink): List<AudioOption> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val hls = link.type == ExtractorLinkType.M3U8 || link.url.substringBefore('?').endsWith(".m3u8") || link.url.startsWith("data:", true)
        if (!hls) return@withContext link.audioTracks.mapIndexed { i, _ -> AudioOption("#$i", "Audio ${i + 1}") }.takeIf { it.size > 1 }.orEmpty()
        val headers = link.getAllHeaders().toMutableMap().apply { if (keys.none { it.equals("user-agent", true) }) put("User-Agent", USER_AGENT) }
        val master = runCatching { text(link.url, headers) }.getOrNull() ?: return@withContext emptyList()
        audioOptionsOf(master)
    }

    internal fun audioOptionsOf(master: String): List<AudioOption> =
        master.lines().map { it.trim() }.filter { it.startsWith("#EXT-X-MEDIA") && it.contains("TYPE=AUDIO") && it.contains("URI=") }.map { l ->
            val name = Regex("NAME=\"([^\"]+)\"").find(l)?.groupValues?.get(1).orEmpty()
            val lang = Regex("LANGUAGE=\"([^\"]+)\"").find(l)?.groupValues?.get(1).orEmpty()
            val label = name.ifBlank { lang.ifBlank { "Audio" } } + if (lang.isNotBlank() && !name.contains(lang, true)) " ($lang)" else ""
            AudioOption(audioKey(l), label)
        }.distinctBy { it.key }

    /** Asks the extension for sources and picks the best one that can be saved. */
    private suspend fun resolve(item: Item): Item {
        val api = Engine.allProviders().firstOrNull { it.name == item.apiName }
            ?: throw IOException("The extension ${item.apiName} isn't installed or turned on")
        val links = mutableListOf<ExtractorLink>()
        val subs = mutableListOf<SubtitleFile>()
        Engine.links(api, item.data).collect { e ->
            when (e) {
                is LinkEvent.Link -> if (e.link.source != OfflineApi.SOURCE) links += e.link
                is LinkEvent.Subtitle -> subs += e.subtitle
                is LinkEvent.Done -> Unit
            }
        }
        // Torrents can be saved through a signed-in debrid service (it gives a normal link); direct links still come first.
        val debrid = Debrid.active
        val usable = Engine.rank(links.distinctBy { it.url })
            .filter { it.type == ExtractorLinkType.VIDEO || it.type == ExtractorLinkType.M3U8 || debrid && Torrents.isTorrent(it) && Debrid.hashOf(it.url) != null }
            .sortedBy { if (Torrents.isTorrent(it)) 1 else 0 }
        val chosen = item.prefName?.let { n -> usable.firstOrNull { it.name == n && it.source == item.prefSource } ?: usable.firstOrNull { it.name == n } }
        // The chosen quality for a single-file source: the best one at or under it.
        val capped = if (item.maxHeight > 0) usable.filter { it.quality in 1..item.maxHeight }.ifEmpty { null } else null
        val link = chosen ?: capped?.firstOrNull() ?: usable.firstOrNull() ?: throw IOException(if (links.isEmpty()) "No sources found" else "No source can be downloaded (only streams like DASH or torrents)")
        val source = if (Torrents.isTorrent(link)) Debrid.resolve(link.url, Debrid.Want(season = item.season, episode = item.episode)) else link.url
        val hls = link.type == ExtractorLinkType.M3U8 || source.substringBefore('?').endsWith(".m3u8") || source.startsWith("data:", true)
        val base = baseName(item)
        try {
            val ext = if (hls) "mp4" else source.substringBefore('?').substringAfterLast('.', "mp4").lowercase().takeIf { it in videoExtensions } ?: "mp4"
            val headers = link.getAllHeaders().toMutableMap().apply { if (keys.none { it.equals("user-agent", true) }) put("User-Agent", USER_AGENT) }
            val subtitleFiles = saveSubtitles(subs, base, headers)
            return update(item.id) {
                it.copy(source = source, headers = headers, hls = hls, file = File(folder(), "$base.$ext").path, subtitles = subtitleFiles,
                    audio = (item.prefAudio?.removePrefix("#")?.toIntOrNull()?.let { link.audioTracks.getOrNull(it) } ?: link.audioTracks.firstOrNull())?.url)
            } ?: throw CancellationException()
        } finally {
            // The download's file holds the name from now on (or it was given up).
            synchronized(claimed) { claimed -= base.lowercase() }
        }
    }

    /** File names being given to downloads right now (taken until the download's file is set, see [resolve]). */
    private val claimed = HashSet<String>()
    private val videoExtensions = listOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "ts")

    /**
     * A free file name for the download. Two downloads of the same title at once (from two extensions) got the same
     * name and wrote into the same file; now every video kind, unfinished parts and the names other downloads in
     * the list have or are being given count as taken.
     */
    private fun baseName(item: Item): String = synchronized(claimed) {
        val clean = { s: String -> s.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim() }
        val code = listOfNotNull(item.season?.let { "S%02d".format(it) }, item.episode?.let { "E%02d".format(it) }).joinToString("")
        val name = listOfNotNull(clean(item.title).take(80), code.ifBlank { item.label?.let(clean) }?.takeIf { item.isEpisode }).joinToString(" ")
        val listed = items.values.filter { it.id != item.id }.mapNotNull { it.file?.let(::File)?.nameWithoutExtension?.lowercase() }.toSet()
        fun taken(b: String) = b.lowercase() in claimed || b.lowercase() in listed ||
            videoExtensions.any { File(folder(), "$b.$it").exists() || File(folder(), "$b.$it.part").exists() }
        var base = name.ifBlank { "video" }
        var n = 2
        while (taken(base)) base = "$name ($n)".also { n++ }
        claimed += base.lowercase()
        base
    }

    /** Up to three subtitle files, in the preferred languages first, beside the video (VLC finds them by name). */
    private fun saveSubtitles(subs: List<SubtitleFile>, base: String, linkHeaders: Map<String, String>): List<String> {
        val wanted = Settings.subtitleLanguage.split(',').map { it.trim() }.filter { it.isNotBlank() }
        val picked = subs.distinctBy { it.url }.sortedBy { s -> wanted.indexOfFirst { s.lang.contains(it, true) }.let { if (it < 0) 99 else it } }.take(3)
        return picked.mapIndexedNotNull { i, s ->
            runCatching {
                val body = get(s.url, s.headers?.takeIf { it.isNotEmpty() } ?: linkHeaders).use { r -> if (!r.isSuccessful) throw IOException("HTTP ${r.code}"); r.body.bytes() }
                val ext = s.url.substringBefore('?').substringAfterLast('.', "srt").lowercase().takeIf { it in setOf("srt", "vtt", "ass", "ssa") }
                    ?: if (body.take(6).toByteArray().decodeToString().startsWith("WEBVTT")) "vtt" else "srt"
                val lang = s.lang.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").take(24).ifBlank { "sub$i" }
                File(folder(), "$base.$lang.$ext").also { it.writeBytes(body) }.path
            }.getOrNull()
        }
    }

    private fun get(url: String, headers: Map<String, String>, range: String? = null): okhttp3.Response {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> b.header(k, v) }
        if (headers.keys.none { it.equals("user-agent", true) }) b.header("User-Agent", USER_AGENT)
        range?.let { b.header("Range", it) }
        return http.newCall(b.build()).execute()
    }

    /**
     * The app's client (same cookies, DNS and retries) set up for downloading:
     * - HTTP/1.1, so the connections of a download ([Settings.downloadConnections]) are really separate connections.
     *   Over HTTP/2 they all shared one, and servers that limit each connection's speed (most video hosts) gave the
     *   whole download one connection's speed (GitHub #143: 900 KB/s where CloudStream got 15 MB/s on the same line);
     * - no disk cache: pieces were also written into the 100 MB HTTP cache, writing each twice and pushing out the
     *   pictures and pages kept there.
     */
    private val http: okhttp3.OkHttpClient by lazy {
        app.baseClient.newBuilder().cache(null).protocols(listOf(okhttp3.Protocol.HTTP_1_1)).build()
    }

    /** One connection (servers that don't send parts of a file, or small files). */
    private suspend fun single(item: Item) {
        val file = File(item.file!!)
        val part = File(file.path + ".part")
        val have = part.length()
        get(item.source!!, item.headers, if (have > 0) "bytes=$have-" else null).use { r ->
            if (r.code == 416 && have > 0) {
                // Nothing after what's saved: finished only if that's the whole file (every piece, when it was split).
                // Otherwise (a different file behind the link, a split download's unfinished copy) it starts over,
                // instead of keeping a cut-off or broken video as done.
                val size = r.header("Content-Range")?.substringAfter('/')?.trim()?.toLongOrNull() ?: item.total
                val whole = size > 0 && size == have && (item.chunks == 0 || (item.chunksDone.length == item.chunks && '0' !in item.chunksDone))
                if (whole) { place(part, file); return }
                part.delete()
                throw IOException("The saved part didn't match the file: starting again")
            }
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val append = r.code == 206 && have > 0
            val length = r.body.contentLength()
            val total = if (length > 0) (if (append) have + length else length) else 0
            var done = if (append) have else 0
            update(item.id) { it.copy(bytes = done, total = total, chunks = 0, chunksDone = "") }
            RandomAccessFile(part, "rw").use { out ->
                if (!append) out.setLength(0)
                out.seek(done)
                val input = r.body.byteStream()
                val buf = ByteArray(256 * 1024)
                var lastTick = 0L
                val meter = Meter()
                while (true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    val now = System.currentTimeMillis()
                    if (now - lastTick > 500) { lastTick = now; update(item.id, persist = false) { it.copy(bytes = done, speed = meter.tick(done)) }; save(force = false) }
                }
            }
            if (total in 1 until done || (total > 0 && done < total)) throw IOException("Connection closed early")
            update(item.id) { it.copy(bytes = done, total = done) }
        }
        place(part, file)
    }

    /**
     * Like a download manager (IDM): the file is split into 4 MB pieces that several connections fetch at the same
     * time, each written straight into its place. Saved pieces survive a pause, a restart or a dropped connection.
     * Servers that don't send parts of a file get one connection ([single]).
     */
    private suspend fun direct(item: Item) {
        val connections = Settings.downloadConnections
        val total = if (connections > 1) runCatching { probe(item.source!!, item.headers) }.getOrNull() else null
        if (total == null || total < MIN_SPLIT) return single(item)
        try {
            multi(item, total, connections)
        } catch (e: NoRanges) {
            single(item)
        }
    }

    private class NoRanges : IOException("The server sent the whole file instead of a part")

    /** The file's size when the server sends parts of it (Range requests), else null. */
    private fun probe(url: String, headers: Map<String, String>): Long? =
        get(url, headers, "bytes=0-0").use { r ->
            if (r.code != 206) null else r.header("Content-Range")?.substringAfter('/')?.trim()?.toLongOrNull()
        }

    private fun chunkLength(i: Int, total: Long): Long = minOf(CHUNK, total - i.toLong() * CHUNK)

    private suspend fun multi(item: Item, total: Long, connections: Int) {
        val file = File(item.file!!)
        val part = File(file.path + ".part")
        val n = ((total + CHUNK - 1) / CHUNK).toInt()
        val done = BooleanArray(n)
        if (item.chunks == n && item.total == total && part.isFile && part.length() == total)
            item.chunksDone.forEachIndexed { i, c -> if (i < n && c == '1') done[i] = true }
        fun marks() = synchronized(done) { String(CharArray(n) { if (done[it]) '1' else '0' }) }
        val received = java.util.concurrent.atomic.AtomicLong((0 until n).sumOf { if (done[it]) chunkLength(it, total) else 0L })
        update(item.id) { it.copy(total = total, chunks = n, chunksDone = marks(), bytes = received.get()) }
        val pending = java.util.concurrent.ConcurrentLinkedQueue((0 until n).filter { !done[it] })
        val meter = Meter()
        val lastTick = java.util.concurrent.atomic.AtomicLong(0)
        fun tick(force: Boolean = false) {
            val now = System.currentTimeMillis()
            val last = lastTick.get()
            if (!force && now - last < 500) return
            if (!lastTick.compareAndSet(last, now)) return
            val bytes = received.get()
            update(item.id, persist = false) { it.copy(bytes = bytes, chunksDone = marks(), speed = meter.tick(bytes)) }
            save(force = false)
        }
        RandomAccessFile(part, "rw").use { raf ->
            if (raf.length() != total) raf.setLength(total)
            kotlinx.coroutines.coroutineScope {
                repeat(connections.coerceAtMost(pending.size.coerceAtLeast(1))) {
                    launch(Dispatchers.IO) {
                        while (true) {
                            val i = pending.poll() ?: break
                            val from = i.toLong() * CHUNK
                            val to = from + chunkLength(i, total) - 1
                            var attempt = 0
                            while (true) {
                                ensureActive()
                                var got = 0L
                                try {
                                    get(item.source!!, item.headers, "bytes=$from-$to").use { r ->
                                        if (r.code == 200) throw NoRanges()
                                        if (r.code != 206) throw IOException("HTTP ${r.code}")
                                        val input = r.body.byteStream()
                                        val buf = ByteArray(64 * 1024)
                                        var pos = from
                                        while (pos <= to) {
                                            ensureActive()
                                            val k = input.read(buf, 0, minOf(buf.size.toLong(), to - pos + 1).toInt())
                                            if (k < 0) break
                                            synchronized(raf) { raf.seek(pos); raf.write(buf, 0, k) }
                                            pos += k; got += k
                                            received.addAndGet(k.toLong())
                                            tick()
                                        }
                                        if (pos != to + 1) throw IOException("Connection closed early")
                                    }
                                    synchronized(done) { done[i] = true }
                                    tick(force = true)
                                    break
                                } catch (e: IOException) {
                                    received.addAndGet(-got)
                                    if (e is NoRanges || ++attempt >= 5) throw e
                                    kotlinx.coroutines.delay(1000L * attempt)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (synchronized(done) { done.any { !it } }) throw IOException("Some pieces are missing")
        update(item.id) { it.copy(bytes = total, chunksDone = marks(), speed = 0) }
        place(part, file)
    }

    /** Puts the finished file in place (replacing an older one). */
    private fun place(part: File, file: File) {
        if (file.exists()) file.delete()
        if (!part.renameTo(file)) throw IOException("Can't move the finished file to ${file.path}")
    }

    /** Download speed, smoothed: for "4.2 MB/s · 2 min left". */
    private class Meter {
        private var lastBytes = -1L
        private var lastTime = 0L
        private var speed = 0L

        @Synchronized fun tick(bytes: Long): Long {
            val now = System.nanoTime()
            if (lastBytes < 0) { lastBytes = bytes; lastTime = now; return speed }
            val dt = (now - lastTime) / 1e9
            if (dt >= 0.4) {
                val instant = ((bytes - lastBytes) / dt).toLong().coerceAtLeast(0)
                speed = if (speed == 0L) instant else (speed * 0.7 + instant * 0.3).toLong()
                lastBytes = bytes; lastTime = now
            }
            return speed
        }
    }

    // ---------- HLS ----------

    internal data class Segment(val url: String, val keyUrl: String?, val iv: ByteArray?, val sequence: Long, val range: String?, val duration: Double = 0.0)

    private fun resolveUrl(base: String, ref: String): String = base.toHttpUrlOrNull()?.resolve(ref)?.toString() ?: ref

    private fun text(url: String, headers: Map<String, String>): String = DataUrl.decode(url) ?:   // inline playlists (NetMirror)
        get(url, headers).use { r -> if (!r.isSuccessful) throw IOException("HTTP ${r.code} for playlist"); r.body.string() }

    /** The qualities inside a stream source (its HLS master playlist's heights, best first); empty for a single file. */
    suspend fun qualities(link: ExtractorLink): List<Int> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val hls = link.type == ExtractorLinkType.M3U8 || link.url.substringBefore('?').endsWith(".m3u8") || link.url.startsWith("data:", true)
        if (!hls) return@withContext emptyList()
        val headers = link.getAllHeaders().toMutableMap().apply { if (keys.none { it.equals("user-agent", true) }) put("User-Agent", USER_AGENT) }
        val master = runCatching { text(link.url, headers) }.getOrNull() ?: return@withContext emptyList()
        Regex("RESOLUTION=\\d+x(\\d+)").findAll(master).mapNotNull { it.groupValues[1].toIntOrNull() }.filter { it > 0 }
            .distinct().sortedDescending().toList()
    }

    /** The variant closest to the preferred quality (highest when none is set). */
    internal fun pickVariant(master: String, base: String, maxHeight: Int = Settings.preferredQuality): String? {
        val lines = master.lines().map { it.trim() }
        data class V(val url: String, val height: Int, val bandwidth: Long)
        val variants = lines.mapIndexedNotNull { i, l ->
            if (!l.startsWith("#EXT-X-STREAM-INF")) return@mapIndexedNotNull null
            val uri = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: return@mapIndexedNotNull null
            val height = Regex("RESOLUTION=\\d+x(\\d+)").find(l)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val bw = Regex("[^-]BANDWIDTH=(\\d+)").find(",$l")?.groupValues?.get(1)?.toLongOrNull() ?: 0
            V(resolveUrl(base, uri), height, bw)
        }
        if (variants.isEmpty()) return null
        val preferred = maxHeight.takeIf { it > 0 }
        val ok = preferred?.let { p -> variants.filter { it.height in 1..p } }.orEmpty()
        return (ok.ifEmpty { variants }).maxWith(compareBy<V> { it.height }.thenBy { it.bandwidth }).url
    }

    internal fun parseMedia(playlist: String, base: String): Pair<String?, List<Segment>> {
        var keyUrl: String? = null; var iv: ByteArray? = null; var seq = 0L; var map: String? = null
        var range: String? = null; var nextOffset = 0L
        val out = mutableListOf<Segment>()
        var expectSegment = false
        var duration = 0.0
        for (raw in playlist.lines()) {
            val l = raw.trim()
            when {
                l.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> seq = l.substringAfter(':').toLongOrNull() ?: 0
                l.startsWith("#EXT-X-KEY:") -> {
                    val method = Regex("METHOD=([^,]+)").find(l)?.groupValues?.get(1)
                    when (method) {
                        "NONE" -> { keyUrl = null; iv = null }
                        "AES-128" -> {
                            keyUrl = Regex("URI=\"([^\"]+)\"").find(l)?.groupValues?.get(1)?.let { resolveUrl(base, it) }
                            iv = Regex("IV=0[xX]([0-9a-fA-F]+)").find(l)?.groupValues?.get(1)?.padStart(32, '0')?.chunked(2)?.map { it.toInt(16).toByte() }?.toByteArray()
                        }
                        else -> throw IOException("This stream uses $method encryption (DRM); it can't be downloaded")
                    }
                }
                l.startsWith("#EXT-X-MAP:") -> map = Regex("URI=\"([^\"]+)\"").find(l)?.groupValues?.get(1)?.let { resolveUrl(base, it) }
                l.startsWith("#EXT-X-BYTERANGE:") -> {
                    val (len, off) = l.substringAfter(':').split('@').let { it[0].toLong() to (it.getOrNull(1)?.toLong() ?: nextOffset) }
                    range = "bytes=$off-${off + len - 1}"; nextOffset = off + len
                }
                l.startsWith("#EXTINF") -> { duration = l.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0; expectSegment = true }
                l.isNotEmpty() && !l.startsWith("#") && expectSegment -> {
                    out += Segment(resolveUrl(base, l), keyUrl, iv, seq++, range, duration)
                    range = null; expectSegment = false
                }
            }
        }
        return map to out
    }

    /** One piece of a stream, fetched and decrypted (AES-128). */
    private suspend fun segmentBytes(s: Segment, headers: Map<String, String>, keys: MutableMap<String, ByteArray>): ByteArray {
        var bytes = fetch(s.url, headers, s.range)
        if (s.keyUrl != null) {
            val key = keys[s.keyUrl] ?: fetch(s.keyUrl, headers, null).also { keys[s.keyUrl] = it }
            val iv = s.iv ?: ByteArray(16).also { b -> var v = s.sequence; for (k in 15 downTo 8) { b[k] = (v and 0xff).toByte(); v = v shr 8 } }
            bytes = Cipher.getInstance("AES/CBC/PKCS5Padding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv)) }.doFinal(bytes)
        }
        return bytes
    }

    /** A stream download joined into one file while someone watched it from its pieces: where each piece now is. */
    private class Joined(val file: File, val initLength: Int, val starts: LongArray)
    private val joined = ConcurrentHashMap<String, Joined>()
    /** The stream's playlist (its address on the first line), remembered after the pieces folder is gone. */
    private val hlsSaved = ConcurrentHashMap<String, String>()
    private val hlsKeys = ConcurrentHashMap<String, ByteArray>()

    private fun hlsSource(id: String, audio: Boolean = false): Pair<String?, List<Segment>>? {
        val i = byId(id) ?: return null
        val name = if (audio) "audio.m3u8" else "media.m3u8"
        val text = hlsSaved["$id/$name"] ?: File(i.file + ".parts", name).takeIf { it.isFile }?.readText()?.also { hlsSaved["$id/$name"] = it } ?: return null
        return runCatching { parseMedia(text.substringAfter('\n'), text.substringBefore('\n')) }.getOrNull()
    }

    /**
     * A playlist for watching a stream download before it's finished: every piece goes through the proxy, which
     * gives the saved ones from the phone and fetches the rest from the source ([hlsPiece]).
     */
    internal fun hlsPlaylist(id: String, name: String = "index.m3u8"): String? {
        val hasAudio = hlsSource(id, audio = true)?.second?.isNotEmpty() == true
        // With separate sound: a main playlist that pairs the picture with it.
        if (hasAudio && name == "index.m3u8") return "#EXTM3U\n" +
            "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"Audio\",DEFAULT=YES,AUTOSELECT=YES,URI=\"audio.m3u8\"\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=3000000,AUDIO=\"a\"\nvideo.m3u8\n"
        val audio = name == "audio.m3u8"
        val prefix = if (audio) "a" else ""
        val (init, segments) = hlsSource(id, audio) ?: return null
        if (segments.isEmpty()) return null
        return buildString {
            append("#EXTM3U\n#EXT-X-VERSION:${if (init != null) 7 else 3}\n")
            append("#EXT-X-TARGETDURATION:${kotlin.math.ceil(segments.maxOf { it.duration }.coerceAtLeast(1.0)).toInt()}\n")
            append("#EXT-X-PLAYLIST-TYPE:VOD\n#EXT-X-MEDIA-SEQUENCE:0\n")
            if (init != null) append("#EXT-X-MAP:URI=\"${prefix}init.mp4\"\n")
            segments.forEachIndexed { k, seg -> append("#EXTINF:${seg.duration},\n${prefix}piece-$k.${if (init != null) "m4s" else "ts"}\n") }
            append("#EXT-X-ENDLIST\n")
        }
    }

    /** One piece of [hlsPlaylist] ("init" or its number): saved, joined, or fetched from the source. */
    internal fun hlsPiece(id: String, name: String): ByteArray? {
        val i = byId(id) ?: return null
        val dir = File(i.file + ".parts")
        if (name.startsWith("a")) {
            val audio = hlsSource(id, audio = true) ?: return null
            if (name == "ainit") {
                File(dir, "ainit").takeIf { it.isFile }?.let { f -> runCatching { return f.readBytes() } }
                return audio.first?.let { u -> runCatching { kotlinx.coroutines.runBlocking { fetch(u, i.headers, null) } }.getOrNull() }
            }
            val k = name.removePrefix("a").toIntOrNull() ?: return null
            File(dir, "a%05d".format(k)).takeIf { it.isFile }?.let { f -> runCatching { return f.readBytes() } }
            val seg = audio.second.getOrNull(k) ?: return null
            return runCatching { kotlinx.coroutines.runBlocking { segmentBytes(seg, i.headers, hlsKeys) } }.getOrNull()
        }
        val j = joined[id]
        if (name == "init") {
            File(dir, "init").takeIf { it.isFile }?.let { f -> runCatching { return f.readBytes() } }
            if (j != null && j.initLength > 0) return readAt(j.file, 0, j.initLength)
            val init = hlsSource(id)?.first ?: return null
            return runCatching { kotlinx.coroutines.runBlocking { fetch(init, i.headers, null) } }.getOrNull()
        }
        val k = name.toIntOrNull() ?: return null
        File(dir, "%05d".format(k)).takeIf { it.isFile }?.let { f -> runCatching { return f.readBytes() } }
        if (j != null && k + 1 < j.starts.size) return readAt(j.file, j.starts[k], (j.starts[k + 1] - j.starts[k]).toInt())
        val seg = hlsSource(id)?.second?.getOrNull(k) ?: return null
        return runCatching { kotlinx.coroutines.runBlocking { segmentBytes(seg, i.headers, hlsKeys) } }.getOrNull()
    }

    private fun readAt(file: File, at: Long, length: Int): ByteArray? = runCatching {
        RandomAccessFile(file, "r").use { raf -> ByteArray(length).also { raf.seek(at); raf.readFully(it) } }
    }.getOrNull()

    private suspend fun hls(item: Item) {
        val headers = item.headers
        var url = item.source!!
        var playlist = text(url, headers)
        var audioUrl: String? = null
        if (playlist.contains("#EXT-X-STREAM-INF")) {
            val master = playlist
            // The quality picked in the chooser (before, Settings' preferred quality was used whatever was picked).
            url = pickVariant(master, item.source, item.maxHeight.takeIf { it > 0 } ?: Settings.preferredQuality) ?: throw IOException("Empty HLS playlist")
            // Many sources keep the sound in its own playlist: without it the download had no audio.
            audioUrl = audioFor(master, item.source, url, item.prefAudio)
            playlist = text(url, headers)
        }
        if (!playlist.contains("#EXT-X-ENDLIST") && playlist.contains("#EXTINF")) throw IOException("This is a live stream; it can't be downloaded")
        val (init, segments) = parseMedia(playlist, url)
        if (segments.isEmpty()) throw IOException("Empty HLS playlist")
        val audioText = audioUrl?.let { runCatching { text(it, headers) }.getOrNull() }
        val (audioInit, audioSegments) = audioText?.let { parseMedia(it, audioUrl!!) } ?: (null to emptyList())
        // Older downloads saved as .ts: the finished file is an MP4 now.
        val item0 = if (item.file!!.endsWith(".ts")) update(item.id) { it.copy(file = it.file!!.removeSuffix(".ts") + ".mp4") } ?: item else item
        val file = File(item0.file!!)
        val part = File(file.path + ".part")
        // Several pieces at a time (like a download manager), each saved on its own, joined in order at the end.
        val dir = File(file.path + ".parts").apply { mkdirs() }
        // Kept for watching while it downloads ([hlsPlaylist]): the playlists and their first pieces.
        runCatching { File(dir, "media.m3u8").writeText(url + "\n" + playlist) }
        if (audioText != null && audioSegments.isNotEmpty()) runCatching { File(dir, "audio.m3u8").writeText(audioUrl + "\n" + audioText) }
        if (init != null && !File(dir, "init").isFile) runCatching { File(dir, "init").writeBytes(fetch(init, headers, null)) }
        if (audioInit != null && !File(dir, "ainit").isFile) runCatching { File(dir, "ainit").writeBytes(fetch(audioInit, headers, null)) }
        if (part.isFile && dir.listFiles().isNullOrEmpty()) part.delete()   // left by an older version: start over
        fun piece(i: Int) = File(dir, "%05d".format(i))
        fun audioPiece(i: Int) = File(dir, "a%05d".format(i))
        // Every piece: picture ones first (so watching early works sooner), then sound ones.
        val all = segments.indices.map { Triple(segments[it], piece(it), it) } + audioSegments.indices.map { Triple(audioSegments[it], audioPiece(it), -1) }
        val doneCount = java.util.concurrent.atomic.AtomicInteger(all.count { it.second.isFile })
        val written = java.util.concurrent.atomic.AtomicLong(all.sumOf { it.second.takeIf { f -> f.isFile }?.length() ?: 0L })
        update(item.id) { it.copy(segments = all.size, segmentsDone = doneCount.get(), bytes = written.get()) }
        val keys = ConcurrentHashMap<String, ByteArray>()
        val pending = java.util.concurrent.ConcurrentLinkedQueue(all.filter { !it.second.isFile })
        val meter = Meter()
        val lastTick = java.util.concurrent.atomic.AtomicLong(0)
        kotlinx.coroutines.coroutineScope {
            repeat(Settings.downloadConnections.coerceAtMost(pending.size.coerceAtLeast(1))) {
                launch(Dispatchers.IO) {
                    while (true) {
                        ensureActive()
                        val (seg, target, _) = pending.poll() ?: break
                        val bytes = segmentBytes(seg, headers, keys)
                        // Stopped or deleted while this piece was downloading: don't write into a removed folder.
                        ensureActive()
                        dir.mkdirs()
                        val tmp = File(target.path + ".tmp")
                        tmp.writeBytes(bytes)
                        if (!tmp.renameTo(target)) throw IOException("Can't save a piece in ${dir.path}")
                        val d = doneCount.incrementAndGet()
                        val w = written.addAndGet(bytes.size.toLong())
                        val now = System.currentTimeMillis()
                        val last = lastTick.get()
                        if (now - last >= 500 && lastTick.compareAndSet(last, now)) {
                            update(item.id, persist = false) { it.copy(segmentsDone = d, bytes = w, speed = meter.tick(w)) }
                            save(force = false)
                        }
                    }
                }
            }
        }
        fun join(to: File, initFile: String, initUrl: String?, pieces: List<File>): Int {
            val head = if (initUrl != null) File(dir, initFile).takeIf { it.isFile }?.readBytes() ?: kotlinx.coroutines.runBlocking { fetch(initUrl, headers, null) } else null
            java.io.FileOutputStream(to).use { out ->
                head?.let { out.write(it) }
                for (p in pieces) p.inputStream().use { it.copyTo(out, 256 * 1024) }
            }
            return head?.size ?: 0
        }
        val initLength = join(part, "init", init, segments.indices.map(::piece))
        val audioPart = if (audioSegments.isNotEmpty()) File(file.path + ".audio.part").also { join(it, "ainit", audioInit, audioSegments.indices.map(::audioPiece)) } else null
        place(part, file)
        // One ordinary MP4: the sound put in, and an index so it seeks (pieces joined end to end didn't).
        val audioFile = audioPart?.let { a -> File(file.path + ".audio." + (if (audioInit != null) "m4a" else "ts")).also { it.delete(); a.renameTo(it) } }
        val rebuilt = finish(item0, file, audioFile)
        if (!rebuilt && audioFile == null) {
            // Not rebuilt (Android couldn't): someone watching from the pieces carries on from the joined file.
            val starts = LongArray(segments.size + 1)
            starts[0] = initLength.toLong()
            for (i in segments.indices) starts[i + 1] = starts[i] + piece(i).length()
            joined[item.id] = Joined(file, initLength, starts)
        }
        dir.deleteRecursively()
        val total = file.length()
        update(item.id) { it.copy(segmentsDone = all.size, segments = all.size, total = total, bytes = total, speed = 0) }
    }

    /** One segment or key, with a few retries for flaky connections. */
    private suspend fun fetch(url: String, headers: Map<String, String>, range: String?): ByteArray {
        var last: Throwable? = null
        repeat(4) { attempt ->
            coroutineContext.ensureActive()
            try {
                return get(url, headers, range).use { r -> if (!r.isSuccessful) throw IOException("HTTP ${r.code}"); r.body.bytes() }
            } catch (t: IOException) {
                last = t
                kotlinx.coroutines.delay(1000L * (attempt + 1))
            }
        }
        throw last ?: IOException("Download failed")
    }

    // ---------- JSON ----------

    private fun toJson(i: Item) = JSONObject().apply {
        put("prefName", i.prefName ?: ""); put("prefSource", i.prefSource ?: ""); put("maxHeight", i.maxHeight); put("prefAudio", i.prefAudio ?: ""); put("convertNote", i.convertNote ?: "")
        put("chunks", i.chunks); put("chunksDone", i.chunksDone)
        put("id", i.id); put("profile", i.profile); put("apiName", i.apiName); put("url", i.url); put("title", i.title)
        put("poster", i.poster ?: ""); put("type", i.type); put("data", i.data); put("label", i.label ?: "")
        i.season?.let { put("season", it) }; i.episode?.let { put("episode", it) }; put("episodeName", i.episodeName ?: "")
        put("file", i.file ?: ""); put("state", i.state.name); put("bytes", i.bytes); put("total", i.total)
        put("segmentsDone", i.segmentsDone); put("segments", i.segments); put("error", i.error ?: ""); put("created", i.created)
        put("source", i.source ?: ""); put("headers", JSONObject(i.headers)); put("hls", i.hls); put("subtitles", JSONArray(i.subtitles))
        put("retried", i.retried); put("audio", i.audio ?: ""); put("audioFile", i.audioFile ?: "")
    }

    private fun fromJson(o: JSONObject): Item {
        fun s(k: String) = o.optString(k).ifBlank { null }
        val h = o.optJSONObject("headers")
        val subs = o.optJSONArray("subtitles")
        return Item(
            o.getString("id"), o.optString("profile", Profiles.DEFAULT), o.getString("apiName"), o.getString("url"), o.getString("title"),
            s("poster"), o.optString("type", TvType.Movie.name), o.getString("data"), s("label"),
            if (o.has("season")) o.getInt("season") else null, if (o.has("episode")) o.getInt("episode") else null, s("episodeName"),
            s("file"), runCatching { State.valueOf(o.getString("state")) }.getOrDefault(State.PAUSED), o.optLong("bytes"), o.optLong("total"),
            o.optInt("segmentsDone"), o.optInt("segments"), s("error"), o.optLong("created"),
            s("source"), h?.keys()?.asSequence()?.associateWith { h.getString(it) }.orEmpty(), o.optBoolean("hls"),
            subs?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(), o.optBoolean("retried"),
            s("prefName"), s("prefSource"), o.optInt("maxHeight"), o.optInt("chunks"), o.optString("chunksDone"),
            audio = s("audio"), audioFile = s("audioFile"), prefAudio = s("prefAudio"), convertNote = s("convertNote"),
        )
    }
}

/**
 * Plays downloaded files. It takes the extension's name, so the player records progress under
 * the same title and episode as when streaming.
 */
class OfflineApi(original: String) : MainAPI() {
    override var name = original
    override var mainUrl = "offline://"
    override val hasMainPage = false

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val item = Downloads.get(name, data) ?: return false
        val file = item.file?.let(::File)?.takeIf { it.isFile || Downloads.canPlayEarly(item) } ?: return false
        // The file itself comes from Engine.links (a downloaded copy always plays first); add its subtitles.
        item.subtitles.map(::File).filter { it.isFile }.forEach { f ->
            subtitleCallback(newSubtitleFile(f.name.removePrefix(file.nameWithoutExtension).trim('.').substringBeforeLast('.').ifBlank { "Subtitles" }, android.net.Uri.fromFile(f).toString()))
        }
        return true
    }

    /** A title page made from what's downloaded of it (for playing and next episode offline). */
    suspend fun response(item: Downloads.Item): LoadResponse {
        val siblings = Downloads.all().filter { it.apiName == item.apiName && it.url == item.url && (it.state == Downloads.State.DONE || it.id == item.id) }
            .sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }, { it.created }))
        val type = runCatching { TvType.valueOf(item.type) }.getOrDefault(TvType.Movie)
        val meta = DownloadMeta.get(item.apiName, item.url)
        val details: LoadResponse.() -> Unit = {
            posterUrl = meta?.poster ?: item.poster
            meta?.let { m -> plot = m.plot; year = m.year; tags = m.tags.ifEmpty { null }; duration = m.minutes; backgroundPosterUrl = m.backdrop }
        }
        return if (!item.isEpisode) newMovieLoadResponse(item.title, item.url, type, item.data) { details() }
        else newTvSeriesLoadResponse(item.title, item.url, type, siblings.map { d ->
            newEpisode(d.data) { name = d.episodeName; season = d.season; episode = d.episode }
        }) { details() }
    }

    companion object {
        const val SOURCE = "Downloaded"

        /** A finished download; [audio] is its sound kept as its own file (played along with it). */
        suspend fun local(file: File, audio: String? = null): ExtractorLink = newExtractorLink(SOURCE, SOURCE, android.net.Uri.fromFile(file).toString(), ExtractorLinkType.VIDEO) {
            quality = com.lagradost.cloudstream3.utils.Qualities.Unknown.value
            audio?.let { File(it) }?.takeIf { it.isFile }?.let { audioTracks = listOf(com.lagradost.cloudstream3.newAudioFile(android.net.Uri.fromFile(it).toString())) }
        }

        /** An unfinished download: what's saved plays from the phone while the rest keeps downloading. */
        suspend fun early(item: Downloads.Item): ExtractorLink {
            val pct = if (item.progress >= 0) " · ${(item.progress * 100).toInt().coerceIn(0, 99)}% saved" else ""
            val type = if (item.hls) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
            return newExtractorLink(SOURCE, "Downloading$pct", StreamProxy.wrapDownload(item.id, if (item.hls) "index.m3u8" else item.file!!), type) {
                quality = com.lagradost.cloudstream3.utils.Qualities.Unknown.value
            }
        }
    }
}
