package io.github.sherazi5110.cloudstream

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/**
 * The app's language (Settings → Appearance → Language). The screens are written in English; each language is a file
 * in assets/i18n (ur.json, hi.json…) mapping English text to its translation, so a language can be added or
 * corrected without touching the screens. Text with a name or number in it is matched by templates ("Hello, {}").
 * Anything not in the file stays English. Urdu and Arabic lay the app out right to left.
 */
object I18n {
    /** The languages offered: code to its own name. */
    val languages = linkedMapOf("" to "System default", "en" to "English", "ur" to "اردو (Urdu)", "hi" to "हिन्दी (Hindi)",
        "ar" to "العربية (Arabic)", "es" to "Español (Spanish)", "fr" to "Français (French)", "pt" to "Português (Portuguese)",
        "tr" to "Türkçe (Turkish)", "id" to "Bahasa Indonesia (Indonesian)")

    /** The language in use ("en" when none of ours matches the system's). */
    var current by mutableStateOf("en")
        private set
    /** Bumped when the language changes, so the screens draw again. */
    var version by mutableStateOf(0)
        private set
    val rtl: Boolean get() = current == "ur" || current == "ar"
    /** For month and day names in the app's language (not the phone's). */
    val locale: java.util.Locale get() = if (current == "en") java.util.Locale.getDefault() else java.util.Locale.forLanguageTag(current)

    private var exact: Map<String, String> = emptyMap()
    private var templates: List<Pair<Regex, String>> = emptyList()

    fun load() {
        val chosen = Settings.appLanguage.ifBlank { java.util.Locale.getDefault().language }
        current = if (chosen in languages.keys && chosen.isNotBlank()) chosen else "en"
        val text = if (current == "en") null else runCatching {
            App.context.assets.open("i18n/$current.json").bufferedReader().use { it.readText() }
        }.getOrNull()
        val (e, t) = parse(text)
        exact = e; templates = t
        version++
    }

    fun change(code: String) { Settings.appLanguage = code; load() }

    /** A language from its file's text (screenshot tests). */
    internal fun use(code: String, json: String?) {
        current = code
        val (e, t) = parse(json)
        exact = e; templates = t
        version++
    }

    /** [english] in the current language (itself when there's no translation). */
    fun tr(english: String): String = if (current == "en") english else translate(english, exact, templates)

    internal fun translate(english: String, exact: Map<String, String>, templates: List<Pair<Regex, String>>): String {
        if (english.isEmpty()) return english
        exact[english]?.let { return it }
        for ((re, out) in templates) {
            val m = re.matchEntire(english) ?: continue
            // "{}" takes the parts in order; "{2}" a given part (languages that put them the other way round).
            var i = 0
            return Regex("\\{(\\d*)\\}").replace(out) { p ->
                val n = p.groupValues[1].toIntOrNull() ?: ++i
                m.groupValues.getOrNull(n)?.let { v -> exact[v] ?: v } ?: ""
            }
        }
        return english
    }

    /** The file's entries: plain ones, and templates with {} where a name or number goes. */
    internal fun parse(json: String?): Pair<Map<String, String>, List<Pair<Regex, String>>> {
        if (json.isNullOrBlank()) return emptyMap<String, String>() to emptyList()
        val o = JSONObject(json)
        val exact = HashMap<String, String>()
        val templates = ArrayList<Pair<Regex, String>>()
        for (k in o.keys()) {
            val v = o.optString(k).takeIf { it.isNotBlank() } ?: continue
            if ("{}" in k) templates += Regex(k.split("{}").joinToString("(.+?)") { Regex.escape(it) }) to v
            else exact[k] = v
        }
        return exact to templates
    }
}
