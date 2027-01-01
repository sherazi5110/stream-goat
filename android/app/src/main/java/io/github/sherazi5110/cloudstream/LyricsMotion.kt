// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream

import kotlin.math.PI
import kotlin.math.sin

/**
 * How a line of lyrics comes to life as it's sung (Settings → Music → Lyrics animation). It only says how each word
 * looks at a moment; the apps draw it, from the side the line is read from: the right in Urdu, Arabic and Persian.
 * The same file is in both apps.
 *
 * [moving]: how long after a line begins something still moves (nothing is drawn again after that).
 */
enum class LyricsMotion(val title: String, val about: String, val moving: Long) {
    FILL("Fill", "The colour runs through the words as they're sung.", Long.MAX_VALUE),
    WORDS("Word by word", "Each word lights up when it's sung.", Long.MAX_VALUE),
    WRITE("Write", "The words are written as they're sung.", Long.MAX_VALUE),
    BOUNCE("Bounce", "Each word jumps when it's sung.", Long.MAX_VALUE),
    POP("Pop", "Each word grows for a moment when it's sung.", Long.MAX_VALUE),
    GLOW("Glow", "The word being sung shines.", Long.MAX_VALUE),
    SLIDE("Slide in", "The words slide in from the side the line is read from.", 1_500),
    FADE("Fade in", "The whole line lights up softly.", 1_000),
    NONE("None", "The line changes colour at once.", 0);

    /** One word of a line: its place in the text, and its part of the time the line is sung (0 to 1). */
    class Word(val start: Int, val end: Int, val from: Float, val to: Float)

    /**
     * A word at one moment. [part]: how much of it has the colour, from where it's read; [lit]: how strong that colour
     * is; [rest]: how visible the word is without it. [lift] and [shift] (towards the side it's read from) are in text
     * heights, [glow] is 0 to 1.
     */
    class Look(val part: Float = 1f, val lit: Float = 1f, val rest: Float = 1f, val lift: Float = 0f, val scale: Float = 1f, val shift: Float = 0f, val glow: Float = 0f) {
        /** It isn't where (or as) the text itself stands. */
        val moved get() = rest != 1f || lift != 0f || scale != 1f || shift != 0f
    }

    /** How [w] looks [at] ms after its line began, of the [length] ms the line is sung. */
    fun look(w: Word, at: Long, length: Long): Look {
        val ms = length.coerceAtLeast(1).toFloat()
        val part = ((at / ms - w.from) / (w.to - w.from).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
        // Since this word began; a jump lasts as long as the word, but never drags on in a slow song.
        val since = at - w.from * ms
        val lit = (since / 160f).coerceIn(0f, 1f)
        val jump = ((w.to - w.from) * ms).coerceIn(200f, 520f)
        val beat = if (since <= 0 || since >= jump) 0f else sin(PI * since / jump).toFloat()
        return when (this) {
            FILL -> Look(part)
            WORDS -> Look(lit = lit)
            WRITE -> Look(part, rest = 0.16f)
            BOUNCE -> Look(lit = lit, lift = 0.32f * beat)
            POP -> Look(lit = lit, scale = 1 + 0.2f * beat)
            GLOW -> Look(part, glow = minOf((since / 200f).coerceIn(0f, 1f), (1 - (at - w.to * ms) / 450f).coerceIn(0f, 1f)))
            // One after the other, the first ones first.
            SLIDE -> { val e = ease((at - w.from * 700f) / 600f); Look(lit = e, rest = e, shift = 2.4f * (1 - e)) }
            FADE -> Look(lit = ease(at / 800f))
            NONE -> Look()
        }
    }

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: FILL

        private fun ease(x: Float): Float { val r = 1 - x.coerceIn(0f, 1f); return 1 - r * r * r }

        /** The words of a line (one or more rows); a longer word takes longer to sing. */
        fun words(text: String): List<Word> {
            val found = Regex("\\S+").findAll(text).map { it.range }.toList()
            val letters = found.sumOf { it.last - it.first + 1 }.coerceAtLeast(1).toFloat()
            var before = 0
            return found.map { r -> val n = r.last - r.first + 1; Word(r.first, r.last + 1, before / letters, (before + n) / letters).also { before += n } }
        }

        /** What Settings shows it with: a line read from each side. */
        val SAMPLES = listOf("This is how the words light up", "گیت کے بول یوں روشن ہوتے ہیں")
        const val SAMPLE_MS = 3_400L
    }
}
