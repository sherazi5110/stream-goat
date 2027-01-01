// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream

import io.github.sherazi5110.cloudstream.yt.Yt
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A finished match's highlights, found on YouTube by the teams' names (no key: the app's own YouTube). Only videos
 * that name both teams, say they are highlights and were posted after the match began; the leagues', teams' and
 * broadcasters' own channels first.
 */
object SportsHighlights {
    private val prefs get() = App.context.getSharedPreferences("sports_favourites", 0)
    var officialOnly: Boolean
        get() = prefs.getBoolean("clips_official", false)
        set(v) { prefs.edit().putBoolean("clips_official", v).apply() }
    var longFirst: Boolean
        get() = prefs.getBoolean("clips_long", false)
        set(v) { prefs.edit().putBoolean("clips_long", v).apply() }

    data class Clip(val item: Yt.Item, val official: Boolean, val score: Int)

    private val found = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<Clip>>>()

    /** What was found for [m]; an empty answer is asked again after ten minutes (the video may not be out yet). */
    suspend fun find(m: Sports.Match): List<Clip> {
        found[m.id]?.let { (at, list) -> if (list.isNotEmpty() || System.currentTimeMillis() - at < 10 * 60_000L) return list }
        Yt.init(App.context)
        val names = m.sides.take(2).joinToString(" vs ") { it.name }
        val rows = withTimeoutOrNull(20_000) { Yt.search("$names highlights ${m.league}").toList().lastOrNull() } ?: error("YouTube didn't answer")
        val now = System.currentTimeMillis()
        val list = rows.flatMap { it.items }.filter { it.isVideo && !it.live && !it.shorts }.distinctBy { it.videoId }.mapNotNull { rate(it, m, now) }.sortedByDescending { it.score }
        found[m.id] = now to list
        return list
    }

    fun forget(m: Sports.Match) { found.remove(m.id) }

    /** [list] as the two settings want it. */
    fun chosen(list: List<Clip>): List<Clip> {
        val kept = if (officialOnly) list.filter { it.official } else list
        return if (longFirst) kept.sortedWith(compareByDescending<Clip> { it.official }.thenByDescending { it.item.durationMs }) else kept
    }

    private val YES = Regex("highlight|extended|full recap|\\brecap\\b|all goals|resumen|résumé|resume|riassunto|zusammenfassung|ملخص|हाइलाइट", RegexOption.IGNORE_CASE)
    private val NO = Regex("predict|preview|reaction|live ?stream|watch ?along|e-?football|\\bfc ?2\\d\\b|\\bfifa ?\\d\\d\\b|\\bpes\\b|2k\\d\\d|madden|gameplay|simulat|press conference|line-?ups?\\b", RegexOption.IGNORE_CASE)
    private val BROADCASTERS = listOf("espn", "skysports", "tntsports", "bein", "cbssports", "nbcsports", "nbc", "foxsports", "dazn", "starsports", "willow", "cricketcomau", "icc", "uefa", "fifa", "premierleague",
        "laliga", "bundesliga", "seriea", "ligue1", "mls", "majorleaguesoccer", "nba", "nfl", "nhl", "mlb", "ufc", "formula1", "wta", "atptour", "wnba", "ncaa", "pakistancricket", "ptvsports", "asports", "tensports", "ssc", "englandwalescricketboard")

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** How well [v] fits, or null when it isn't this match's highlights. */
    internal fun rate(v: Yt.Item, m: Sports.Match, now: Long): Clip? {
        val channel = v.subtitle.split("•", "·", " - ").first().trim()
        val length = v.durationMs / 1000
        return rate(v.title, channel, v.subtitle, length, m, now)?.let { (official, score) -> Clip(v, official, score) }
    }

    internal fun rate(title: String, channel: String, about: String, seconds: Long, m: Sports.Match, now: Long): Pair<Boolean, Int>? {
        if (m.sides.size != 2 || !YES.containsMatchIn(title) || NO.containsMatchIn(title)) return null
        if (seconds in 1..44 || seconds > 60 * 60) return null
        val words = m.sides.map { SportsWatch.teamWords(it.name, it.short) }
        if (SportsWatch.score(title, words) < 2) return null
        ago(about)?.let { if (it > now - m.start) return null }   // an older meeting of the same two
        val c = norm(channel)
        val official = BROADCASTERS.any { c.startsWith(it) } || norm(m.league).let { it.length > 2 && c.contains(it) } || words.any { w -> w.any { it.length > 3 && c.contains(it) } }
        val full = m.sides.count { norm(it.name) in norm(title) }
        return official to (if (official) 10 else 0) + full * 2 + (if (title.contains("highlight", true)) 3 else 0) + (if (seconds in 120..1500) 1 else 0)
    }

    private val AGO = Regex("(\\d+) (second|minute|hour|day|week|month|year)s? ago", RegexOption.IGNORE_CASE)
    /** "3 weeks ago" in ms, the least it can be; null when it doesn't say. */
    internal fun ago(text: String): Long? = AGO.find(text)?.let { g ->
        val unit = when (g.groupValues[2].lowercase()) { "second" -> 1_000L; "minute" -> 60_000L; "hour" -> 3600_000L; "day" -> 86400_000L; "week" -> 7 * 86400_000L; "month" -> 30 * 86400_000L; else -> 365 * 86400_000L }
        (g.groupValues[1].toLongOrNull() ?: return null) * unit
    }
}
