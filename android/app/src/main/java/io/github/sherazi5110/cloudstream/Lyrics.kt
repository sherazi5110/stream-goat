package io.github.sherazi5110.cloudstream

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/** Time-synced song lyrics from LRCLIB (free, open, no key): lines with the time each one starts. */
object Lyrics {
    data class Line(val ms: Long, val text: String)

    private val cache = java.util.concurrent.ConcurrentHashMap<String, List<Line>>()

    /** "Song (Official Video) | Film" → "Song". */
    private fun clean(title: String) = title.replace(Regex("\\s*[(\\[][^)\\]]*[)\\]]"), "").substringBefore(" | ").substringBefore(" - Official").trim()

    suspend fun find(t: Music.Track): List<Line> = withContext(Dispatchers.IO) {
        cache[t.url]?.let { return@withContext it }
        val artist = t.artist.substringBefore(',').substringBefore('&').trim()
        val title = clean(t.title.substringAfter(" - ", t.title).takeIf { " - " in t.title && t.title.startsWith(artist, true) } ?: t.title)
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        val synced = runCatching {
            val o = JSONObject(com.lagradost.cloudstream3.app.get("https://lrclib.net/api/get?artist_name=${enc(artist)}&track_name=${enc(title)}" +
                (if (t.seconds > 0) "&duration=${t.seconds}" else ""), timeout = 10).text)
            o.optString("syncedLyrics")
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: runCatching {
            val a = JSONArray(com.lagradost.cloudstream3.app.get("https://lrclib.net/api/search?q=${enc("$title $artist")}", timeout = 10).text)
            (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optString("syncedLyrics").isNotBlank() }?.optString("syncedLyrics")
        }.getOrNull().orEmpty()
        parse(synced).also { cache[t.url] = it }
    }

    fun parse(lrc: String): List<Line> = lrc.lines().mapNotNull { l ->
        val m = Regex("^\\[(\\d+):(\\d+(?:\\.\\d+)?)]\\s*(.*)$").find(l.trim()) ?: return@mapNotNull null
        Line(m.groupValues[1].toLong() * 60_000 + (m.groupValues[2].toDouble() * 1000).toLong(), m.groupValues[3])
    }
}
