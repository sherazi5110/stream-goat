package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Up next: for each show whose last watched episode is finished, the next episode not watched yet (in the same
 * dub). Shows from the last 60 days, newest first. A weekly show comes back when its extension lists the new episode.
 */
object UpNext {
    data class Item(val entry: WatchEntry, val api: MainAPI, val response: LoadResponse, val next: Playable)

    suspend fun items(limit: Int = 12): List<Item> = withContext(Dispatchers.IO) {
        val since = System.currentTimeMillis() - 60L * 24 * 3600_000
        val shows = Library.history().filter { it.finished && it.episodeLabel != null && it.updatedAt >= since }.take(limit)
        coroutineScope { shows.map { e -> async { runCatching { find(e) }.getOrNull() } }.awaitAll().filterNotNull() }
    }

    private suspend fun find(e: WatchEntry): Item? {
        val api = Engine.provider(e.apiName) ?: return null
        val response = Titles.load(api, e.url) ?: return null
        val next = nextAfter(Engine.playables(response), e.episodeData) { Library.isWatched(api.name, it.data) } ?: return null
        return Item(e, api, response, next)
    }

    /** The first episode after [lastData] in the same dub that [watched] says isn't watched; null at the end. */
    internal fun nextAfter(list: List<Playable>, lastData: String, watched: (Playable) -> Boolean): Playable? {
        val i = list.indexOfFirst { it.data == lastData }
        if (i < 0) return null
        val dub = list[i].dub
        return list.drop(i + 1).firstOrNull { it.dub == dub && !watched(it) }
    }
}
