package io.github.sherazi5110.cloudstream

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.module.kotlin.readValue
import com.lagradost.cloudstream3.mapper

/** What the user watched last for one title; drives Continue Watching and Resume. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class WatchEntry(
    val apiName: String,
    val url: String,
    val name: String,
    val posterUrl: String?,
    val episodeData: String,
    val episodeLabel: String?,
    val position: Double,
    val duration: Double,
    val updatedAt: Long,
) {
    val progress: Double get() = if (duration > 0) (position / duration).coerceIn(0.0, 1.0) else 0.0
    val finished: Boolean get() = progress >= Library.WATCHED_AT
}

@JsonIgnoreProperties(ignoreUnknown = true)
data class Bookmark(
    val apiName: String,
    val url: String,
    val name: String,
    val posterUrl: String?,
    val type: String?,
    val addedAt: Long,
)

/** A list you made (Movies, Anime, To watch with family…): its titles, newest first. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class UserList(val id: String, val name: String, val items: List<Bookmark> = emptyList(), val createdAt: Long = 0, val updatedAt: Long = 0)

@JsonIgnoreProperties(ignoreUnknown = true)
data class Progress(val position: Double, val duration: Double)

/** History, per-episode progress and bookmarks, persisted as JSON in the app data dir. */
object Library {

    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    /** Returns a function that unregisters the listener. */
    fun onChange(listener: () -> Unit): () -> Unit {
        listeners += listener
        return { listeners -= listener }
    }

    /**
     * Parsed values, per profile file and key. Reading parsed the whole saved JSON on every call: a long show's
     * page asked once per episode and spent seconds on the main thread (6.4 s for 1,000 episodes and 3,000 saved
     * progress entries on a fast computer; a TV is slower). Now each value is parsed once and forgotten whenever its
     * key changes, however it changes (this object, a backup being restored, a sync).
     */
    @PublishedApi internal val parsed = java.util.concurrent.ConcurrentHashMap<String, Any>()
    private val watching = java.util.concurrent.ConcurrentHashMap<String, android.content.SharedPreferences.OnSharedPreferenceChangeListener>()

    @PublishedApi internal fun file(): Pair<String, android.content.SharedPreferences> {
        val name = Profiles.file("library")
        val p = App.context.getSharedPreferences(name, 0)
        watching.computeIfAbsent(name) {
            android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null) parsed.keys.removeIf { it.startsWith("$name|") } else parsed.remove("$name|$key")
            }.also { p.registerOnSharedPreferenceChangeListener(it) }   // kept in [watching]: the prefs hold it weakly
        }
        return name to p
    }

    private fun forgetParsed() { val name = file().first; parsed.keys.removeIf { it.startsWith("$name|") } }

    private inline fun <reified T> read(key: String, default: T): T {
        val (name, p) = file()
        @Suppress("UNCHECKED_CAST")
        (parsed["$name|$key"] as? T)?.let { return it }
        val value = p.getString(key, null)?.let { runCatching { mapper.readValue<T>(it) }.getOrNull() } ?: default
        if (value != null) parsed["$name|$key"] = value
        return value
    }

    private fun write(key: String, value: Any) {
        val (name, p) = file()
        parsed.remove("$name|$key")
        p.edit().putString(key, mapper.writeValueAsString(value)).apply()
        parsed.remove("$name|$key")
        listeners.forEach { it() }
    }

    fun history(): List<WatchEntry> = read<List<WatchEntry>>("history", emptyList()).sortedByDescending { it.updatedAt }

    /**
     * From here an episode or film counts as watched (its tick, the poster's stamp, gone from Continue Watching),
     * the same as WeTrakr. Playing it again still starts where you stopped (up to 92%, see the player).
     */
    const val WATCHED_AT = 0.8

    fun continueWatching(): List<WatchEntry> = history().filter { it.progress >= 0.02 && it.progress < WATCHED_AT }

    fun lastWatched(apiName: String, url: String): WatchEntry? = history().find { it.apiName == apiName && it.url == url }

    fun progress(apiName: String, episodeData: String): Progress? =
        read<Map<String, Progress>>("progress", emptyMap())["$apiName|$episodeData"]

    @Synchronized
    fun record(entry: WatchEntry) {
        write("history", (listOf(entry) + history().filterNot { it.apiName == entry.apiName && it.url == entry.url }).take(500))
        val progress = read<Map<String, Progress>>("progress", emptyMap()).toMutableMap()
        progress["${entry.apiName}|${entry.episodeData}"] = Progress(entry.position, entry.duration)
        write("progress", progress)
    }

    @Synchronized
    fun removeHistory(apiName: String, url: String) = write("history", history().filterNot { it.apiName == apiName && it.url == url })

    fun clearHistory() = write("history", emptyList<WatchEntry>())

    /**
     * Marks episodes (or a film) as watched: each gets a finished progress, and the title's
     * history entry points at the last one, so it leaves Continue Watching and shows as watched.
     */
    @Synchronized
    fun markWatched(apiName: String, url: String, name: String, posterUrl: String?, episodes: List<Pair<String, String?>>) {
        if (episodes.isEmpty()) return
        val progress = read<Map<String, Progress>>("progress", emptyMap()).toMutableMap()
        episodes.forEach { (data, _) ->
            val d = progress["$apiName|$data"]?.duration?.takeIf { it > 0 } ?: 1.0
            progress["$apiName|$data"] = Progress(d, d)
        }
        val (lastData, lastLabel) = episodes.last()
        val d = progress["$apiName|$lastData"]!!.duration
        val entry = WatchEntry(apiName, url, name, posterUrl, lastData, lastLabel, d, d, System.currentTimeMillis())
        file().second.edit()
            .putString("progress", mapper.writeValueAsString(progress))
            .putString("history", mapper.writeValueAsString((listOf(entry) + history().filterNot { it.apiName == apiName && it.url == url }).take(500)))
            .apply()
        forgetParsed()
        listeners.forEach { it() }
    }

    /** The opposite of [markWatched]: forgets the progress of those episodes and the history entry. */
    @Synchronized
    fun markUnwatched(apiName: String, url: String, episodes: List<String>) {
        val progress = read<Map<String, Progress>>("progress", emptyMap()).toMutableMap()
        episodes.forEach { progress.remove("$apiName|$it") }
        file().second.edit()
            .putString("progress", mapper.writeValueAsString(progress))
            .putString("history", mapper.writeValueAsString(history().filterNot { it.apiName == apiName && it.url == url }))
            .apply()
        forgetParsed()
        listeners.forEach { it() }
    }

    /** Marks the episode a Continue Watching entry is on as watched. */
    /** Tells the screens to redraw (after watched marks arrived from WeTrakr). */
    fun notifyChanged() = listeners.forEach { it() }

    fun markWatched(e: WatchEntry) = markWatched(e.apiName, e.url, e.name, e.posterUrl, listOf(e.episodeData to e.episodeLabel))

    /**
     * For poster stamps: true when something of this title was finished here (a film, or an episode of a show), with
     * whether that entry had no episode label (a film). Null when nothing was finished. Kept in memory per change.
     */
    fun titleFinished(apiName: String, url: String): Boolean? {
        val index = stampIndex ?: history().filter { it.finished }.associate { e -> "${e.apiName}|${e.url}" to (e.episodeLabel == null) }
            .also { stampIndex = it }
        return index["$apiName|$url"]
    }
    @Volatile private var stampIndex: Map<String, Boolean>? = null
    init { listeners += { stampIndex = null } }

    fun isWatched(apiName: String, episodeData: String) =
        progress(apiName, episodeData)?.let { it.duration > 0 && it.position / it.duration >= WATCHED_AT } == true

    fun bookmarks(): List<Bookmark> = read<List<Bookmark>>("bookmarks", emptyList()).sortedByDescending { it.addedAt }

    fun isBookmarked(apiName: String, url: String) = bookmarks().any { it.apiName == apiName && it.url == url }

    // ---------- your own lists (issue #90) ----------

    fun lists(): List<UserList> = read<List<UserList>>("lists", emptyList()).sortedBy { it.createdAt }

    @Synchronized
    fun createList(name: String): UserList {
        val now = System.currentTimeMillis()
        val list = UserList(java.util.UUID.randomUUID().toString().take(8), name.trim().ifBlank { "My list ${lists().size + 1}" }, emptyList(), now, now)
        write("lists", lists() + list)
        return list
    }

    @Synchronized
    fun renameList(id: String, name: String) =
        write("lists", lists().map { if (it.id == id) it.copy(name = name.trim().ifBlank { it.name }, updatedAt = System.currentTimeMillis()) else it })

    @Synchronized
    fun deleteList(id: String) = write("lists", lists().filterNot { it.id == id })

    /** Adds the title to the list, or takes it out; true when it's now in the list. */
    @Synchronized
    fun toggleInList(id: String, b: Bookmark): Boolean {
        var added = false
        write("lists", lists().map { l ->
            if (l.id != id) l else {
                val has = l.items.any { it.apiName == b.apiName && it.url == b.url }
                added = !has
                l.copy(items = if (has) l.items.filterNot { it.apiName == b.apiName && it.url == b.url } else listOf(b) + l.items,
                    updatedAt = System.currentTimeMillis())
            }
        })
        return added
    }

    fun listsWith(apiName: String, url: String): Set<String> =
        lists().filter { l -> l.items.any { it.apiName == apiName && it.url == url } }.map { it.id }.toSet()

    /** Returns true if the title is now bookmarked. */
    @Synchronized
    fun toggleBookmark(b: Bookmark): Boolean {
        val current = bookmarks()
        val exists = current.any { it.apiName == b.apiName && it.url == b.url }
        write("bookmarks", if (exists) current.filterNot { it.apiName == b.apiName && it.url == b.url } else listOf(b) + current)
        return !exists
    }
}
