package com.lagradost.cloudstream3.linux

/**
 * Makes a font file sit like the app's own font: the same line height, and letters that aren't wider, so choosing a font
 * never moves or cuts off anything in the pages. Only the font's measurements change, not its letters.
 */
internal object FontFit {
    /** What's measured, and how wide the app's own font draws it (in ems). */
    const val SAMPLE = "Continue Watching Settings Podcasts 123"
    const val WIDTH = 18.9

    /** "OTTO": its letters are in the other outline format, whose size can't be changed this way. */
    fun isCff(b: ByteArray) = b.size > 4 && String(b, 0, 4, Charsets.ISO_8859_1) == "OTTO"

    /** A .ttf or .otf (not a collection, and not a web font). */
    fun isFont(b: ByteArray): Boolean = b.size in 200..30_000_000 && (isCff(b) || int(b, 0) == 0x00010000L || String(b, 0, 4, Charsets.ISO_8859_1) == "true") &&
        runCatching { tables(b).keys.containsAll(listOf("head", "hhea", "cmap", "hmtx")) }.getOrDefault(false)

    /** [b] with the app's line height; [width]: how wide [SAMPLE] is in it now, in ems; [family]: its new name. */
    fun fit(b: ByteArray, width: Double, family: String): ByteArray {
        val out = named(b, family); val t = tables(out)
        val head = t.getValue("head").first; val hhea = t.getValue("hhea").first
        var em = short(out, head + 18)
        if (!isCff(out) && width > 0) em = Math.round(em / (WIDTH / width).coerceIn(0.5, 1.06)).toInt().coerceIn(16, 16384).also { put(out, head + 18, it) }
        val up = Math.round(em * 0.95).toInt(); val down = Math.round(em * 0.25).toInt()
        put(out, hhea + 4, up); put(out, hhea + 6, -down); put(out, hhea + 8, 0)
        t["OS/2"]?.takeIf { it.second >= 78 }?.first?.let { o ->
            put(out, o + 68, up); put(out, o + 70, -down); put(out, o + 72, 0); put(out, o + 74, up); put(out, o + 76, down)
        }
        // The check sums of what changed (Windows and macOS look at them).
        val n = short(out, 4)
        for (i in 0 until n) {
            val e = 12 + i * 16; val name = String(out, e, 4, Charsets.ISO_8859_1)
            if (name == "head") putInt(out, int(out, e + 8).toInt() + 8, 0)
            if (name in listOf("head", "hhea", "OS/2", "name")) putInt(out, e + 4, sum(out, int(out, e + 8).toInt(), int(out, e + 12).toInt()))
        }
        putInt(out, head + 8, 0xB1B0AFBAL - sum(out, 0, out.size))
        return out
    }

    /** [b] with a names table at its end that holds only [family], in place of its own. */
    private fun named(b: ByteArray, family: String): ByteArray {
        val texts = listOf(1 to family, 2 to "Regular", 4 to family, 6 to family.replace(" ", ""))
        val words = java.io.ByteArrayOutputStream(); val head = java.io.ByteArrayOutputStream()
        fun two(v: Int) { head.write(v shr 8); head.write(v) }
        two(0); two(texts.size); two(6 + 12 * texts.size)
        texts.forEach { (id, t) -> val w = t.toByteArray(Charsets.UTF_16BE); two(3); two(1); two(0x409); two(id); two(w.size); two(words.size()); words.write(w) }
        val table = head.toByteArray() + words.toByteArray()
        val at = (b.size + 3) / 4 * 4
        val out = b.copyOf((at + table.size + 3) / 4 * 4); table.copyInto(out, at)
        val e = (0 until short(b, 4)).map { 12 + it * 16 }.firstOrNull { String(b, it, 4, Charsets.ISO_8859_1) == "name" } ?: return b.copyOf()
        putInt(out, e + 8, at.toLong()); putInt(out, e + 12, table.size.toLong())
        return out
    }

    /** Name → where it is and how long. */
    private fun tables(b: ByteArray): Map<String, Pair<Int, Int>> = (0 until short(b, 4)).associate { i ->
        val e = 12 + i * 16; val at = int(b, e + 8); val len = int(b, e + 12)
        require(at + len <= b.size) { "cut off" }
        String(b, e, 4, Charsets.ISO_8859_1) to (at.toInt() to len.toInt())
    }
    private fun short(b: ByteArray, i: Int) = ((b[i].toInt() and 255) shl 8) or (b[i + 1].toInt() and 255)
    private fun int(b: ByteArray, i: Int): Long = (short(b, i).toLong() shl 16) or short(b, i + 2).toLong()
    private fun put(b: ByteArray, i: Int, v: Int) { b[i] = (v shr 8).toByte(); b[i + 1] = v.toByte() }
    private fun putInt(b: ByteArray, i: Int, v: Long) { put(b, i, (v shr 16).toInt()); put(b, i + 2, v.toInt()) }
    private fun sum(b: ByteArray, at: Int, len: Int): Long {
        var s = 0L; var i = at; val end = at + len
        while (i < end) { var w = 0L; for (k in 0 until 4) w = (w shl 8) or (if (i + k < b.size && i + k < end) (b[i + k].toLong() and 255) else 0L); s = (s + w) and 0xFFFFFFFFL; i += 4 }
        return s
    }
}
