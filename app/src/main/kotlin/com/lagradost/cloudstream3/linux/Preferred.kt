// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux

import java.util.Locale

/**
 * Settings → Player → Language, quality and subtitles: which sources and tracks are in the languages you chose, and in
 * which order (your first language, then your second…).
 */
object Preferred {
    /** The languages of a "hi,en" setting in order, as English names; a name typed there stays one. */
    fun languages(setting: String): List<String> =
        setting.split(',').map { it.trim() }.filter { it.isNotBlank() }.map { Lang.of(it).english }.distinct()

    /** A language with every way a name says it: "Hindi", "hi", "hin", "हिन्दी", and its name in this computer's language. */
    private class Lang(val english: String, val names: Set<String>, val codes: Set<String>) {
        companion object {
            private val cache = java.util.concurrent.ConcurrentHashMap<String, Lang>()
            private val byName by lazy { Locale.getISOLanguages().associateBy { Locale(it).getDisplayLanguage(Locale.ENGLISH).lowercase() } }

            fun of(wanted: String): Lang = cache.getOrPut(wanted.trim().lowercase()) {
                val w = wanted.trim()
                val code = byName[w.lowercase()] ?: Locale.forLanguageTag(w).language.takeIf { it.isNotBlank() && w.length <= 6 }
                val l = code?.let { Locale(it) }
                val name = l?.getDisplayLanguage(Locale.ENGLISH)?.takeIf { it.isNotBlank() && it != code } ?: w.replaceFirstChar { it.uppercase() }
                Lang(name, listOfNotNull(name, l?.getDisplayLanguage(l), l?.displayLanguage, *(if (code == "bn") arrayOf("Bengali", "Bangla") else emptyArray())).map { it.lowercase() }.filter { it.length > 2 }.toSet(),
                    (listOfNotNull(code, runCatching { l?.isO3Language }.getOrNull()) + OTHER_CODES[code].orEmpty()).map { it.lowercase() }.filter { it.isNotBlank() }.toSet())
            }
        }
    }

    private val OTHER_CODES = mapOf("fr" to listOf("fre"), "de" to listOf("ger"), "zh" to listOf("chi"), "nl" to listOf("dut"), "fa" to listOf("per"), "el" to listOf("gre"),
        "cs" to listOf("cze"), "ro" to listOf("rum"), "sk" to listOf("slo"), "sq" to listOf("alb"), "mk" to listOf("mac"), "ms" to listOf("may"), "ja" to listOf("jap"))
    private val word = Regex("[\\p{L}\\p{M}\\p{N}]+")

    /** An audio or subtitle track's [name] ("Hindi · 5.1", "Track 2 - [hin]", "en") says it's in [language]. */
    fun speaks(name: String, language: String): Boolean {
        val l = Lang.of(language); val t = name.lowercase()
        return l.names.any { it in t } || word.findAll(t).any { it.value in l.codes }
    }

    /** The first of [tracks] in your first language; without one, in your second, and so on. */
    fun <T> pick(tracks: List<T>, languages: List<String>, name: (T) -> String): T? = languages.firstNotNullOfOrNull { l -> tracks.firstOrNull { speaks(name(it), l) } }

    // Short ways source names say a language, for the ones that aren't ordinary words.
    private val short = mapOf("Hindi" to "hin", "English" to "eng", "Tamil" to "tam", "Telugu" to "tel", "Malayalam" to "mal", "Kannada" to "kan", "Japanese" to "jpn", "Korean" to "kor",
        "Spanish" to "spa", "French" to "fre", "German" to "ger", "Italian" to "ita", "Arabic" to "ara", "Turkish" to "tur", "Russian" to "rus")
    private val flags = listOf("IN" to "Hindi", "GB" to "English", "US" to "English", "PK" to "Urdu", "JP" to "Japanese", "KR" to "Korean", "CN" to "Chinese",
        "ES" to "Spanish", "MX" to "Spanish", "FR" to "French", "DE" to "German", "IT" to "Italian", "PT" to "Portuguese", "BR" to "Portuguese", "SA" to "Arabic", "TR" to "Turkish",
        "RU" to "Russian", "ID" to "Indonesian", "TH" to "Thai", "VN" to "Vietnamese", "PL" to "Polish").map { (c, l) -> c.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") to l }

    /** The languages a source's name says, and "Multi audio" / "Dual audio". */
    fun tags(name: String): List<String> {
        val words = word.findAll(name.lowercase()).map { it.value }.toSet()
        val out = mutableListOf<String>()
        (short.keys + listOf("Chinese", "Urdu", "Punjabi", "Marathi", "Gujarati", "Bengali", "Portuguese", "Indonesian", "Thai", "Vietnamese", "Polish")).forEach { if (it.lowercase() in words || short[it] in words) out += it }
        if ('\uD83C' in name) flags.forEach { (flag, lang) -> if (lang !in out && flag in name) out += lang }
        if ("dual" in words) out += "Dual audio"
        if ("multi" in words) out += "Multi audio"
        return out
    }

    /** What a source's name says. [tags]: the languages (and "Multi audio") found in it. Short codes aren't looked for here: "it" and "no" are words too. */
    fun place(name: String, tags: List<String>, languages: List<String>): Int {
        if (languages.isEmpty()) return 0
        val low = name.lowercase()
        val i = languages.indexOfFirst { l -> val n = Lang.of(l).names; tags.any { it.lowercase() in n } || n.any { it in low } }
        return when {
            i >= 0 -> i
            tags.any { it == "Multi audio" || it == "Dual audio" } -> languages.size      // perhaps in there
            tags.none { it in known } -> languages.size + 1                                // doesn't say
            else -> languages.size + 2                                                     // in another language
        }
    }

    /** The language names a tag can have (the others are qualities and kinds of audio). */
    private val known by lazy { Locale.getISOLanguages().map { Locale(it).getDisplayLanguage(Locale.ENGLISH) }.toSet() + "Bengali" }

    private val inName = Regex("(?i)\\b(4k|uhd|2160p|1440p|1080p|720p|576p|480p|360p)\\b")

    /** A source's height: what the extension says, else what its name says; 0 when neither does. */
    fun height(name: String, quality: Int): Int = if (quality > 0 && quality != UNKNOWN) quality else when (val q = inName.find(name)?.value?.lowercase()) {
        null -> 0
        "4k", "uhd" -> 2160
        else -> q.dropLast(1).toInt()
    }
    /** CloudStream's number for "unknown quality". */
    private const val UNKNOWN = 400
}
