package io.github.sherazi5110.cloudstream.yt

/**
 * Up next's filters: YouTube's own rows when they have names, else made from the videos. The way the app asks, YouTube
 * sends the rows unnamed, so the names its website shows ("From Blender"…) have to be worked out here.
 */
object UpNextFilters {
    /** One video, as far as the filters care. [by] is its line: "Blender • 23M views • 2 days ago". */
    class Video(val channelId: String?, val by: String, val live: Boolean, val watched: Int)

    /**
     * The filters with what's in each (places in [videos]). One that has under two videos, or all of them, isn't worth a
     * button. [author] and [channelId] are the playing video's.
     */
    fun of(videos: List<Video>, author: String?, channelId: String?): List<Pair<String, List<Int>>> {
        fun pick(test: (Video) -> Boolean) = videos.indices.filter { test(videos[it]) }
        val name = author?.trim().orEmpty()
        return buildList {
            if (name.isNotEmpty()) add("From $name" to pick { it.channelId?.let { c -> c == channelId } ?: (it.by.substringBefore('•').trim() == name) })
            add("Continue watching" to pick { it.watched in 1..94 })
            add("New to you" to pick { it.watched == 0 && !it.live }.takeIf { videos.any { v -> v.watched > 0 } }.orEmpty())
            add("Recently uploaded" to pick { !it.live && recent(it.by) })
            add("Live" to pick { it.live })
        }.filter { (label, list) -> list.size >= (if (label == "Continue watching") 1 else 2) && list.size < videos.size }
    }

    /** "3 days ago", "2w ago", "5h ago": out for a month at most. (In English; in other languages the filter isn't there.) */
    internal fun recent(by: String): Boolean {
        val (n, unit) = Regex("""(\d+)\s*([a-z]+)\s+ago""", RegexOption.IGNORE_CASE).find(by)?.destructured ?: return false
        val count = n.toIntOrNull() ?: return false
        return when (unit.lowercase()) {
            "s", "sec", "second", "seconds", "m", "min", "minute", "minutes", "h", "hr", "hour", "hours", "d", "day", "days" -> true
            "w", "week", "weeks" -> count <= 4
            "mo", "month", "months" -> count <= 1
            else -> false
        }
    }
}
