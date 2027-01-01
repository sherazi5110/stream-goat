// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Free song charts for Music's Home: the top songs in your country, in your languages and worldwide. The charts only
 * give names and artists (no account or key needed): each song plays from YouTube, found by its name when played
 * ("ytsearch:" tracks, see [Music.audioUrl]).
 *  - your country: Apple Music's public charts feed (the 50 most played songs per country);
 *  - a language: Deezer's top playlist for it ("Top Urdu"…), else the chart of the country that speaks it most;
 *  - worldwide: Deezer's worldwide chart.
 * Kept for a day (and shown offline from the copy).
 */
object MusicCharts {
    data class Chart(val key: String, val title: String, val tracks: List<Music.Track>)

    /** Song languages to choose from in Music's setup, with the country whose chart stands in for each. */
    val languages = linkedMapOf(
        "English" to "us", "Urdu" to "pk", "Hindi" to "in", "Punjabi" to "in", "Arabic" to "sa", "Spanish" to "es",
        "Portuguese" to "br", "French" to "fr", "Turkish" to "tr", "Bengali" to "bd", "Tamil" to "in", "Telugu" to "in",
        "Indonesian" to "id", "Korean" to "kr", "Japanese" to "jp", "German" to "de", "Italian" to "it", "Persian" to "ae",
        "Malay" to "my", "Filipino" to "ph", "Russian" to "ru", "Swahili" to "ke", "Croatian" to "hr", "Serbian" to "rs",
    )

    private val dir get() = File(Platform.context.getFilesDir(), "music-charts").also { it.mkdirs() }

    /** The rows for the current choices (country, languages, worldwide), each loaded at most once a day. */
    suspend fun load(force: Boolean = false): List<Chart> = withContext(Dispatchers.IO) {
        val cc = Settings.musicCountry.ifBlank { java.util.Locale.getDefault().country.lowercase() }.ifBlank { "us" }.lowercase()
        val wanted = buildList {
            add("country:$cc" to "Top in ${countryName(cc)}")
            Settings.musicLanguages.forEach { add("lang:$it" to "Top $it") }
            add("world" to "Top worldwide")
        }
        coroutineScope {
            wanted.map { (key, title) -> async { runCatching { Chart(key, title, cached(key, force)) }.getOrNull() } }.awaitAll()
                .filterNotNull().filter { it.tracks.isNotEmpty() }
        }
    }

    private fun countryName(cc: String) = java.util.Locale("", cc.uppercase()).getDisplayCountry(java.util.Locale.ENGLISH).ifBlank { cc.uppercase() }

    private suspend fun cached(key: String, force: Boolean): List<Music.Track> {
        // "-2": charts saved by 12.0.0's first test build (a Spanish "Top Urdu") are fetched again.
        val f = File(dir, key.replace(Regex("[^a-zA-Z0-9]+"), "_") + "-2.tsv")
        if (!force && f.isFile && System.currentTimeMillis() - f.lastModified() < 24 * 3600_000L) return readTsv(f.readText())
        val fresh = runCatching { fetch(key) }.getOrDefault(emptyList())
        if (fresh.isNotEmpty()) { runCatching { f.writeText(toTsv(fresh)) }; return fresh }
        return if (f.isFile) readTsv(f.readText()) else emptyList()
    }

    private suspend fun fetch(key: String): List<Music.Track> = when {
        key.startsWith("country:") -> apple(key.removePrefix("country:"))
        key.startsWith("lang:") -> {
            // A playlist that's really in the language ("Top Urdu" once gave a Spanish one): Deezer's only when its
            // name says the language, else YouTube Music's top songs for it, else the chart of a country that speaks it.
            val lang = key.removePrefix("lang:")
            runCatching { deezerPlaylist("top $lang", lang) }.getOrNull()?.takeIf { it.size >= 10 }
                ?: runCatching { Music.search("top $lang songs") }.getOrNull()?.takeIf { it.size >= 8 }?.map { track(it.title, it.artist, it.thumbnail) }
                ?: apple(languages[lang] ?: "us")
        }
        else -> deezer("https://api.deezer.com/chart/0/tracks?limit=50")
    }

    private suspend fun apple(cc: String): List<Music.Track> =
        parseApple(app.get("https://rss.applemarketingtools.com/api/v2/$cc/music/most-played/50/songs.json", timeout = 15).text)

    private suspend fun deezer(url: String): List<Music.Track> = parseDeezerTracks(app.get(url, timeout = 15).text)

    private suspend fun deezerPlaylist(query: String, language: String): List<Music.Track> {
        val found = JSONObject(app.get("https://api.deezer.com/search/playlist?q=" + java.net.URLEncoder.encode(query, "UTF-8") + "&limit=10", timeout = 15).text)
        val lists = found.optJSONArray("data") ?: return emptyList()
        val best = pickPlaylist((0 until lists.length()).map { lists.getJSONObject(it) }, language) ?: return emptyList()
        return deezer("https://api.deezer.com/playlist/${best.getLong("id")}/tracks?limit=50")
    }

    /** The biggest playlist whose name says [language]; none when no name does. */
    internal fun pickPlaylist(lists: List<JSONObject>, language: String): JSONObject? =
        lists.filter { it.optString("title").contains(language, ignoreCase = true) }.maxByOrNull { it.optInt("nb_tracks") }

    /** A chart song: found on YouTube by its name and artist when it's played. */
    internal fun track(title: String, artist: String, art: String?) =
        Music.Track("ytsearch:$title $artist", title, artist, art, 0)

    /** Apple's charts feed: {"feed":{"results":[{"name","artistName","artworkUrl100"}]}}. */
    internal fun parseApple(text: String): List<Music.Track> {
        val results = JSONObject(text).optJSONObject("feed")?.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { i ->
            val o = results.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            track(name, o.optString("artistName"), o.optString("artworkUrl100").ifBlank { null }?.replace("100x100", "400x400"))
        }
    }

    /** Deezer's lists: {"data":[{"title","artist":{"name"},"album":{"cover_medium"}}]}. */
    internal fun parseDeezerTracks(text: String): List<Music.Track> {
        val data = JSONObject(text).optJSONArray("data") ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            val o = data.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("title").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            track(name, o.optJSONObject("artist")?.optString("name").orEmpty(), o.optJSONObject("album")?.optString("cover_big")?.ifBlank { null })
        }
    }

    private fun toTsv(list: List<Music.Track>) = list.joinToString("\n") { listOf(it.title, it.artist, it.thumbnail.orEmpty()).joinToString("\t") { s -> s.replace('\t', ' ').replace('\n', ' ') } }

    private fun readTsv(text: String) = text.lineSequence().mapNotNull { l ->
        val p = l.split('\t'); if (p.size < 2 || p[0].isBlank()) null else track(p[0], p[1], p.getOrNull(2)?.ifBlank { null })
    }.toList()
}
