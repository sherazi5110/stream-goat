package com.lagradost.cloudstream3.linux.yt

/**
 * YouTube's automatic captions "roll": every line comes twice, once being spoken and once as the line above the next
 * one, and the players showed both. Here each line is shown once, until the next one.
 */
object YtCaptions {
    private val tags = Regex("<[^>]*>")
    private val spoken = Regex("<\\d{2}:\\d{2}:\\d{2}\\.\\d{3}>")

    /** [vtt] with the rolling taken out; anything else comes back as it was. */
    fun clean(vtt: String): String {
        if (!spoken.containsMatchIn(vtt)) return vtt
        val lines = ArrayList<Triple<Long, Long, String>>()
        for (block in vtt.replace("\r\n", "\n").split(Regex("\n(?=(?:\\d+:)?\\d{2}:\\d{2}\\.\\d{3} +-->)"))) {
            val rows = block.lines()
            val at = rows.indexOfFirst { "-->" in it }
            if (at < 0) continue
            val (from, to) = rows[at].split("-->").map { time(it.trim().substringBefore(' ')) ?: return vtt }
            // The line being spoken has its words' times in it; one word alone is the block's only new line.
            val text = rows.drop(at + 1).filter { spoken.containsMatchIn(it) }.joinToString("\n") { plain(it) }
                .ifBlank { if (to - from > 50) rows.drop(at + 1).lastOrNull { it.isNotBlank() }?.let(::plain)?.takeIf { it != lines.lastOrNull()?.third } else null }
            if (!text.isNullOrBlank()) lines += Triple(from, to, text)
        }
        return buildString {
            append("WEBVTT\n\n")
            lines.forEachIndexed { i, (from, to, text) ->
                val until = lines.getOrNull(i + 1)?.first?.takeIf { it in (from + 1)..(to + 5_000) } ?: to
                append(stamp(from)).append(" --> ").append(stamp(until)).append('\n').append(text).append("\n\n")
            }
        }
    }

    private fun plain(line: String) = line.replace(tags, "").replace("&nbsp;", " ").trim()

    private fun time(s: String): Long? {
        val p = s.split(':').map { it.toDoubleOrNull() ?: return null }
        return (p.fold(0.0) { a, b -> a * 60 + b } * 1000).toLong()
    }
    private fun stamp(ms: Long) = "%02d:%02d:%02d.%03d".format(java.util.Locale.ROOT, ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)

}
