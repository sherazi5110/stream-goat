// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream

import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Where to watch a match: Live TV channels named like the channels showing it (ESPN says which: "NBA TV", "Sky
 * Sports"), and streams in live sports extensions (Cricify, SKTech, LiveSports…), whose events are named by the teams
 * ("Pelicans vs Lakers").
 */
object SportsWatch {
    data class Stream(val api: MainAPI, val item: SearchResponse)
    data class Found(val channels: List<LiveTv.Channel>, val streams: List<Stream>)

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** Words that tell a team apart: "Los Angeles Lakers" → lakers, losangeleslakers, its short name. */
    internal fun teamWords(name: String, short: String): List<String> {
        val common = setOf("fc", "cf", "sc", "afc", "club", "city", "united", "women", "men", "real", "the", "de", "team")
        val words = name.split(Regex("[^\\p{L}\\p{N}]+")).map { it.lowercase() }.filter { it.length >= 4 && it !in common }
        return (listOf(norm(name)) + words.takeLast(1) + listOf(norm(short)).filter { it.length >= 3 }).distinct().filter { it.isNotBlank() }
    }

    /** True when [title] names one of the teams (both rank first). */
    internal fun score(title: String, teams: List<List<String>>): Int {
        val t = norm(title)
        return teams.count { words -> words.any { it in t } }
    }

    suspend fun find(m: Sports.Match, broadcasts: List<String>): Found = withContext(Dispatchers.IO) {
        coroutineScope {
            val channels = async { channelsFor(broadcasts) }
            val streams = async { streamsFor(m) }
            Found(channels.await(), streams.await())
        }
    }

    private suspend fun channelsFor(broadcasts: List<String>): List<LiveTv.Channel> {
        val wanted = broadcasts.map(::norm).filter { it.length >= 3 }.distinct()
        if (wanted.isEmpty()) return emptyList()
        val all = runCatching { LiveTv.channels() }.getOrDefault(emptyList())
        return all.filter { c -> val n = norm(c.name); wanted.any { w -> n == w || n.startsWith(w) || (n.length >= 4 && w.startsWith(n)) } }
            .distinctBy { it.key }.take(30)
    }

    private suspend fun streamsFor(m: Sports.Match): List<Stream> = coroutineScope {
        val teams = m.sides.map { teamWords(it.name, it.short) }.filter { it.isNotEmpty() }
        if (teams.isEmpty()) return@coroutineScope emptyList()
        val live = Engine.providers().filter { TvType.Live in it.supportedTypes }
        live.map { api ->
            async {
                withTimeoutOrNull(20_000) {
                    // Their search first (by each team); many list today's events only on their Home page.
                    val searched = m.sides.flatMap { side -> runCatching { api.search(side.name).orEmpty() }.getOrDefault(emptyList()) }
                    val pool = searched.ifEmpty {
                        api.mainPage.take(4).flatMap { req ->
                            runCatching { api.getMainPage(1, MainPageRequest(req.name, req.data, req.horizontalImages))?.items?.flatMap { it.list } }
                                .getOrNull().orEmpty()
                        }
                    }
                    pool.map { it to score(it.name, teams) }.filter { it.second > 0 }.sortedByDescending { it.second }
                        .map { Stream(api, it.first) }.distinctBy { it.item.url }.take(6)
                }.orEmpty()
            }
        }.awaitAll().flatten()
    }
}
