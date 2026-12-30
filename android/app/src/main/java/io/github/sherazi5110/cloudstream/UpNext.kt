package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Up next: the next episode to watch of each show you're following, newest first.
 *
 * - One card per show, even when it was watched in several extensions: the latest play decides.
 * - Only when that play was finished (a show you're halfway through an episode of is in Continue Watching).
 * - The episode after the furthest one watched (played here, marked watched, or watched on WeTrakr), in the same dub,
 *   so marking a whole season watched or catching up elsewhere moves it on (or removes it at the end).
 * - The episode is found again by season and episode when the extension changed its addresses.
 * - Nothing when the next episode hasn't come out yet; it shows up once it has.
 * Shows played in the last 90 days.
 */
object UpNext {
    data class Item(val entry: WatchEntry, val api: MainAPI, val response: LoadResponse, val next: Playable)

    /**
     * Tells [found] the list as it grows: a slow extension only holds up its own card (the row used to wait for every
     * show, so the episode after the one you had just finished came late). [last] is the list shown until now: a
     * show's card stays while it's looked up again, and goes at once when it no longer fits.
     */
    suspend fun items(last: List<Item> = emptyList(), limit: Int = 12, found: (List<Item>) -> Unit) = withContext(Dispatchers.IO) {
        val since = System.currentTimeMillis() - 90L * 24 * 3600_000
        val latest = Library.history().filter { it.updatedAt >= since }
            .groupBy { showKey(it.name) }.values.map { it.first() }   // history is newest first
        val shows = latest.filter { it.finished && it.episodeLabel != null }.take(limit * 2)
        // One card per show, also when two extensions name it differently ("Dark Matter" and "Dark Matter 2024").
        val slots = shows.map { e -> kept(e, last) }.toMutableList()
        fun list() = slots.filterNotNull().distinctBy { showKey(it.response.name) }.take(limit)
        var told = list()
        withContext(Dispatchers.Main) { found(told) }
        coroutineScope {
            shows.forEachIndexed { i, e -> launch {
                val item = runCatching { find(e) }.getOrNull()
                withContext(Dispatchers.Main) {
                    slots[i] = item
                    list().let { if (it != told) { told = it; found(it) } }
                }
            } }
        }
    }

    /** The card [last] had for this show, when it's still for the same episode. */
    private fun kept(e: WatchEntry, last: List<Item>) = last.firstOrNull {
        it.entry.apiName == e.apiName && it.entry.url == e.url && it.entry.episodeData == e.episodeData && !Library.isWatched(it.api.name, it.next.data)
    }

    /** The same show in any extension: the name without case, punctuation or a year in brackets. */
    internal fun showKey(name: String) = name.lowercase().replace(Regex("\\(\\d{4}\\)"), "").filter { it.isLetterOrDigit() }
        .replace(Regex("(?<=.)(19|20)\\d{2}$"), "")

    private suspend fun find(e: WatchEntry): Item? {
        val api = Engine.provider(e.apiName) ?: return null
        val response = Titles.load(api, e.url) ?: return null
        val list = Engine.playables(response)
        val now = System.currentTimeMillis()
        val unreleased = when (response) {
            is TvSeriesLoadResponse -> response.episodes.filter { (it.date ?: 0) > now }.map { it.data }
            is AnimeLoadResponse -> response.episodes.values.flatten().filter { (it.date ?: 0) > now }.map { it.data }
            else -> emptyList()
        }.toSet()
        val ids = if (WeTrakr.connected) runCatching { WeTrakrSync.idsOf(response) }.getOrNull() else null
        val watched = { p: Playable ->
            Library.isWatched(api.name, p.data) || (ids != null && p.season != null && p.episode != null &&
                WeTrakrSync.episodeWatched(ids.first, ids.second, p.season, p.episode))
        }
        val next = nextAfter(list, e.episodeData, e.episodeLabel, unreleased, watched) ?: return null
        // A placeholder for an episode that isn't out yet ("TBA"), often with no date to tell.
        if (next.name?.trim()?.matches(Regex("(?i)tba|tbd|to be announced|coming soon")) == true) return null
        return Item(e, api, response, next)
    }

    /**
     * The first episode, in the dub of the last one played ([lastData], or by season and episode from [lastLabel]
     * when the address changed), after the furthest one [watched] that isn't watched; null at the end, or when that
     * episode is [unreleased].
     */
    internal fun nextAfter(list: List<Playable>, lastData: String, lastLabel: String? = null, unreleased: Set<String> = emptySet(),
                           watched: (Playable) -> Boolean): Playable? {
        var i = list.indexOfFirst { it.data == lastData }
        if (i < 0) {
            val m = lastLabel?.let { Regex("S(\\d+)\\s*E(\\d+)", RegexOption.IGNORE_CASE).find(it) } ?: return null
            val (s, ep) = m.destructured
            i = list.indexOfFirst { it.season == s.toInt() && it.episode == ep.toInt() }
            if (i < 0) return null
        }
        val dub = list[i].dub
        val furthest = maxOf(i, list.indices.lastOrNull { list[it].dub == dub && watched(list[it]) } ?: -1)
        val next = list.drop(furthest + 1).firstOrNull { it.dub == dub && !watched(it) } ?: return null
        return next.takeIf { it.data !in unreleased }
    }
}
