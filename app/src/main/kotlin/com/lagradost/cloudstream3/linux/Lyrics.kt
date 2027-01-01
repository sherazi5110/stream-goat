// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Song lyrics, line by line with the time each one starts. Yours come first (added from a file or pasted, kept per
 * song), then LRCLIB's (free, open, no key) for exactly this song, then what other listeners shared for this video
 * (`lyrics-service/` in the repository), then LRCLIB's closest match. The same file is in both apps.
 */
object Lyrics {
    /** [ms]: when it starts ([NO_TIME]: only words); [end]: when it's over, if that's known. */
    data class Line(val ms: Long, val text: String, val end: Long? = null)

    /** Lyrics without times: shown, but they can't follow the song. */
    const val NO_TIME = -1L

    private const val SERVICE = "https://stream-goat-lyrics.pages.dev"
    private val service get() = System.getProperty("cs.lyrics.base") ?: SERVICE
    private val prefs get() = Platform.context.getSharedPreferences("music_lyrics", 0)

    private val cache = ConcurrentHashMap<String, List<Line>>()
    /** Songs whose lyrics came from another listener → their number at the service. */
    private val fromListeners = ConcurrentHashMap<String, Long>()

    /** Lyrics already there for a song (shown at once when the player opens again); yours first. */
    fun cached(url: String): List<Line>? = own(url)?.let { read(it) }?.ifEmpty { null } ?: cache[url]

    /** Tests: lyrics without the internet. */
    internal fun putForTests(url: String, lines: List<Line>) { cache[url] = lines }
    internal fun clearForTests() { cache.clear(); fromListeners.clear(); prefs.edit().clear().commit() }

    // ---------- finding them ----------

    /** "Song (Official Video) | Film" → "Song". */
    private fun clean(title: String) = title.replace(Regex("\\s*[(\\[][^)\\]]*[)\\]]"), "").substringBefore(" | ").substringBefore(" - Official").trim()

    suspend fun find(t: Music.Track): List<Line> = withContext(Dispatchers.IO) {
        cached(t.url)?.let { return@withContext it }
        val artist = t.artist.substringBefore(',').substringBefore('&').trim()
        val title = clean(t.title.substringAfter(" - ", t.title).takeIf { " - " in t.title && t.title.startsWith(artist, true) } ?: t.title)
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        val exact = orNull {
            JSONObject(com.lagradost.cloudstream3.app.get("https://lrclib.net/api/get?artist_name=${enc(artist)}&track_name=${enc(title)}" +
                (if (t.seconds > 0) "&duration=${t.seconds}" else ""), timeout = 10).text).optString("syncedLyrics")
        }?.takeIf { it.isNotBlank() }
        val lines = exact?.let(::parse)?.ifEmpty { null } ?: orNull { shared(t) } ?: parse(orNull {
            val a = JSONArray(com.lagradost.cloudstream3.app.get("https://lrclib.net/api/search?q=${enc("$title $artist")}", timeout = 10).text)
            (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optString("syncedLyrics").isNotBlank() }?.optString("syncedLyrics")
        }.orEmpty())
        lines.also { cache[t.url] = it }
    }

    private inline fun <T> orNull(block: () -> T): T? = runCatching(block).onFailure { if (it is CancellationException) throw it }.getOrNull()

    // ---------- your own ----------

    private fun key(url: String) = Music.idIn(url) ?: url
    private fun saved(url: String): JSONObject? = prefs.getString(key(url), null)?.let { runCatching { JSONObject(it) }.getOrNull() }
    private fun save(url: String, o: JSONObject?) = prefs.edit().apply { if (o == null) remove(key(url)) else putString(key(url), o.put("updatedAt", System.currentTimeMillis()).toString()) }.apply()

    /** The text you added for a song, as you added it. */
    fun own(url: String): String? = saved(url)?.optString("text")?.ifBlank { null }

    /** Whether your lyrics for a song are shared with other listeners. */
    fun isShared(url: String) = saved(url)?.optBoolean("shared") == true && own(url) != null

    /** Whether lyrics you add are shared (your last choice). */
    var sharing: Boolean
        get() = prefs.getBoolean("share", true)
        set(v) = prefs.edit().putBoolean("share", v).apply()

    fun saveOwn(url: String, text: String) = save(url, (saved(url) ?: JSONObject()).put("text", text.trim()))

    /** Back to the lyrics found by themselves. A shared copy is taken back with [takeBack]. */
    fun removeOwn(url: String) = save(url, saved(url)?.takeIf { it.optString("key").isNotEmpty() }?.put("text", ""))

    // ---------- shared with other listeners ----------

    /** Shares your lyrics for [t]; null when that worked, else why not. */
    suspend fun share(t: Music.Track): String? = withContext(Dispatchers.IO) {
        val lines = own(t.url)?.let(::read).orEmpty()
        if (!timed(lines)) return@withContext "Only lyrics with times can be shared"
        val video = Music.videoId(t) ?: return@withContext "Play this song first, then share its lyrics"
        val o = saved(t.url) ?: return@withContext "No lyrics"
        // A new random key for every song: it only proves that this device added these, so it can change or remove them.
        val secret = o.optString("key").ifEmpty { java.util.UUID.randomUUID().toString().replace("-", "") }
        save(t.url, o.put("key", secret).put("video", video))
        val body = JSONObject().put("text", srt(lines)).put("title", t.title).put("artist", t.artist).put("seconds", t.seconds)
        orNull {
            val r = com.lagradost.cloudstream3.app.put("$service/v1/songs/$video", headers = mapOf("X-Lyrics-Key" to secret),
                requestBody = body.toString().toRequestBody("application/json".toMediaType()), timeout = 20)
            if (r.isSuccessful) { saved(t.url)?.let { save(t.url, it.put("shared", true)) }; return@withContext null }
            runCatching { JSONObject(r.text).optString("error") }.getOrNull()?.ifBlank { null } ?: "The lyrics service answered ${r.code}"
        } ?: "The lyrics service can't be reached: check your internet"
    }

    /** Takes your shared copy back; false when the service couldn't be reached (it's tried again next time). */
    suspend fun takeBack(url: String): Boolean = withContext(Dispatchers.IO) {
        val o = saved(url) ?: return@withContext true
        val secret = o.optString("key").ifEmpty { return@withContext true }
        val done = orNull { com.lagradost.cloudstream3.app.delete("$service/v1/songs/${o.optString("video")}", headers = mapOf("X-Lyrics-Key" to secret), timeout = 20).isSuccessful } == true
        if (done) { listOf("key", "video", "shared").forEach(o::remove); save(url, o.takeIf { it.optString("text").isNotBlank() }) }
        done
    }

    /** Lyrics showing now came from another listener (they can be marked as wrong). */
    fun isFromListener(url: String) = own(url) == null && fromListeners.containsKey(url)

    /** These lyrics are wrong: not shown here again ([find] looks further); [report] tells the service. */
    fun wrong(url: String): Long? {
        val id = fromListeners.remove(url) ?: return null
        cache.remove(url)
        prefs.edit().putStringSet("wrong", prefs.getStringSet("wrong", null).orEmpty() + id.toString()).apply()
        return id
    }

    /** After a few reports from different people nobody gets those lyrics any more. */
    suspend fun report(id: Long) = withContext(Dispatchers.IO) { orNull { com.lagradost.cloudstream3.app.post("$service/v1/lyrics/$id/report", timeout = 15) }; Unit }

    private suspend fun shared(t: Music.Track): List<Line>? {
        // A shared copy that couldn't be taken back earlier (no internet then).
        if (saved(t.url) != null && own(t.url) == null) takeBack(t.url)
        // A chart song's video is known once it plays.
        var video = Music.videoId(t)
        var waited = 0
        while (video == null && waited++ < 16) { delay(500); video = Music.videoId(t) }
        val items = JSONObject(com.lagradost.cloudstream3.app.get("$service/v1/songs/${video ?: return null}", timeout = 10).text).getJSONArray("items")
        val wrong = prefs.getStringSet("wrong", null).orEmpty()
        return (0 until items.length()).map { items.getJSONObject(it) }.filter { it.getLong("id").toString() !in wrong }
            .firstNotNullOfOrNull { o -> read(o.getString("text")).takeIf(::timed)?.also { fromListeners[t.url] = o.getLong("id") } }
    }

    // ---------- reading them ----------

    /** Whether these lines have times (else they're only words). */
    fun timed(lines: List<Line>) = lines.any { it.ms >= 0 }

    /** Whether [text] reads from right to left (Urdu, Arabic, Persian, Hebrew…): its first letter decides. */
    fun rightToLeft(text: String): Boolean {
        for (c in text) when (Character.getDirectionality(c)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> return true
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return false
            else -> Unit
        }
        return false
    }

    /** What [content] holds, in words: "27 lines, 0:20 to 29:12". Null: no lyrics in it. */
    fun about(content: String): String? {
        val lines = read(content).filter { it.text.isNotBlank() }
        if (lines.isEmpty()) return null
        val n = if (lines.size == 1) "1 line" else "${lines.size} lines"
        fun clock(ms: Long) = "%d:%02d".format(java.util.Locale.ROOT, ms / 60_000, ms / 1000 % 60)
        return if (timed(lines)) "$n with times, ${clock(lines.first().ms)} to ${clock(lines.last().let { it.end ?: it.ms })}"
            else "$n without times: they show, but can't follow the song"
    }

    private val steering = Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]")
    private val timing = Regex("(?:(\\d{1,3}):)?(\\d{1,2}):(\\d{1,2})(?:[.,](\\d{1,3}))?[ \\t]*(?:[-–—]+[ \\t]*>|→)[ \\t]*" +
        "(?:(\\d{1,3}):)?(\\d{1,2}):(\\d{1,2})(?:[.,](\\d{1,3}))?((?:[ \\t]+(?:align|position|line|size|vertical|region):\\S+)*)")
    private val stamp = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    private val stamps = Regex("^((?:\\[\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?]\\s*)+)(.*)$")
    private val header = Regex("^\\[[a-zA-Z#]+:.*]$")

    /** Silence longer than this between two lines shows as a ♪ of its own. */
    private const val PAUSE = 4_000L

    /**
     * Lyrics someone added: SRT or WebVTT subtitles (also pasted without their line breaks), an LRC or ASS/SSA file, or
     * just the words. Empty when there are none in it.
     */
    fun read(content: String): List<Line> {
        // Invisible marks that steer the text's direction end up inside the times of Urdu and Arabic subtitles.
        val text = content.replace("\r\n", "\n").replace('\r', '\n').replace(steering, "").replace("--&gt;", "-->")
        if ('\u0000' in text || text.none { it.isLetter() }) return emptyList()
        cues(text).ifEmpty { ass(text) }.ifEmpty { null }?.let { return tidy(it) }
        parse(text).ifEmpty { null }?.let { return it }
        return text.lines().map { words(it) }.filterNot(header::matches).dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }.map { Line(NO_TIME, it) }
    }

    private fun ms(h: String, m: String, s: String, part: String) =
        ((h.toLongOrNull() ?: 0) * 3600 + m.toLong() * 60 + s.toLong()) * 1000 + (part.padEnd(3, '0').take(3).toLongOrNull() ?: 0)

    /** Formatting out, spaces tidy; rows stay rows. */
    private fun words(s: String) = s.replace(Regex("<[^>\\n]*>|\\{[^\\}\\n]*\\}"), "").replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&#39;", "'")
        .replace("&quot;", "\"").replace("&amp;", "&").lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

    private fun cues(text: String): List<Line> {
        // Times may be written with Urdu, Arabic or Hindi digits: looked for in a copy of the same length with 0 to 9.
        val plain = String(CharArray(text.length) { i -> text[i].let { c -> if (c.isDigit()) '0' + Character.digit(c, 10) else c } })
        val times = timing.findAll(plain).toList()
        val vtt = plain.trimStart().startsWith("WEBVTT")
        val first = times.firstOrNull()?.let { Regex("(\\d{1,5})\\s*$").find(plain.substring(0, it.range.first))?.groupValues?.get(1)?.toIntOrNull() }
        return times.mapIndexed { i, m ->
            val from = m.range.last + 1
            var to = times.getOrNull(i + 1)?.range?.first ?: text.length
            if (vtt) text.indexOf("\n\n", from).let { if (it in from until to) to = it }
            else if (i < times.lastIndex) {
                // The next line's number stands before its time: on a row of its own, or in place when the breaks got lost.
                val n = Regex("(^|\\s)(\\d{1,5})\\s*$").find(plain.substring(from, to))
                if (n != null) {
                    val own = Regex("(^|\\n)[ \\t]*\\d+[ \\t]*\\n?[ \\t]*$").containsMatchIn(plain.substring(from, to))
                    if (own || first != null && n.groupValues[2].toInt() == first + i + 1) to = from + n.range.first
                }
            }
            val (h, min, s, part, h2, min2, s2, part2) = m.destructured
            Line(ms(h, min, s, part), words(text.substring(from, to)), ms(h2, min2, s2, part2))
        }
    }

    /** ASS/SSA: "Dialogue: 0,0:00:20.00,0:00:35.00,Default,,0,0,0,,the words". */
    private fun ass(text: String): List<Line> = text.lines().filter { it.startsWith("Dialogue:", true) }.mapNotNull { l ->
        val p = l.substringAfter(':').split(',', limit = 10).takeIf { it.size == 10 } ?: return@mapNotNull null
        fun at(s: String) = Regex("(\\d+):(\\d{1,2}):(\\d{1,2})(?:\\.(\\d{1,3}))?").find(s)?.groupValues?.let { ms(it[1], it[2], it[3], it[4]) }
        Line(at(p[1]) ?: return@mapNotNull null, words(p[9].replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")), at(p[2]))
    }

    /** In order, one line at a time, with a ♪ where nobody sings for a while. */
    private fun tidy(lines: List<Line>): List<Line> {
        val merged = lines.groupBy { it.ms }.toSortedMap().map { (ms, l) -> Line(ms, l.map { it.text }.filter { it.isNotEmpty() }.distinct().joinToString("\n"), l.mapNotNull { it.end }.maxOrNull()?.takeIf { it > ms }) }
        return merged.flatMapIndexed { i, l ->
            val next = merged.getOrNull(i + 1)?.ms
            val end = if (next != null && l.end != null) minOf(l.end, next) else l.end
            listOfNotNull(l.copy(end = end), Line(end ?: 0, "").takeIf { next != null && end != null && next - end >= PAUSE && l.text.isNotEmpty() })
        }
    }

    /** LRC: "[00:12.50] words", also several times before one line. */
    fun parse(lrc: String): List<Line> {
        val shift = Regex("\\[offset:\\s*([+-]?\\d+)\\s*]", RegexOption.IGNORE_CASE).find(lrc)?.groupValues?.get(1)?.toLongOrNull() ?: 0
        return lrc.lines().flatMap { l ->
            val m = stamps.find(l.trim()) ?: return@flatMap emptyList()
            stamp.findAll(m.groupValues[1]).map { s -> Line((ms("", s.groupValues[1], s.groupValues[2], s.groupValues[3]) - shift).coerceAtLeast(0), words(m.groupValues[2])) }.toList()
        }.sortedBy { it.ms }
    }

    /** As SRT, the form the service takes. */
    fun srt(lines: List<Line>): String {
        fun at(ms: Long) = "%02d:%02d:%02d,%03d".format(java.util.Locale.ROOT, ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
        return lines.withIndex().filter { it.value.ms >= 0 && it.value.text.isNotBlank() }.mapIndexed { n, (i, l) ->
            "${n + 1}\n${at(l.ms)} --> ${at(l.end ?: lines.getOrNull(i + 1)?.ms ?: (l.ms + 4_000))}\n${l.text}\n"
        }.joinToString("\n")
    }
}
