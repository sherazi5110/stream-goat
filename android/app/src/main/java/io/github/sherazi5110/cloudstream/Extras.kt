// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Extras: Sports, YouTube, Settings → Appearance and the profile picture patterns open with the key pinned in the
 * Telegram channel. Free, and the same key for everyone; the app knows only its fingerprint and checks it on the device,
 * without asking any server. Language, text size, layout, tabs and memory use stay open to everyone.
 */
object Extras {
    /** What the key opens. */
    enum class Extra(val label: String) {
        SPORTS("Sports: live scores, your teams and where to watch"), YOUTUBE("YouTube, without ads"),
        APPEARANCE("Appearance: themes, fonts, backgrounds and more"), PATTERNS("Patterns behind your profile picture")
    }

    /** SHA-256 of the keys that work. A new key: put its fingerprint first; the older ones stay, so nobody loses what they opened. Made by scripts/extras-code.py. */
    private val CODES = listOf("749223cbed7fccc93304ea9423eb3a9793db5c8f47be075448edea7c2fc6dbaf")

    private val prefs get() = App.context.getSharedPreferences("app_settings", 0)
    private var known by mutableStateOf<Boolean?>(null)
    /** The key was entered here (or came with a backup). */
    var open: Boolean
        get() = known ?: runCatching { works(prefs.getString("extras_code", null).orEmpty()) }.getOrDefault(false)
        private set(v) { known = v }
    /** Set in tests only. */
    internal fun openForTests(v: Boolean?) { known = v }

    /** As typed: small letters, spaces and missing dashes are fine. */
    internal fun fingerprint(code: String): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(code.uppercase(java.util.Locale.ROOT).filter { it in 'A'..'Z' || it in '0'..'9' }.toByteArray()).joinToString("") { "%02x".format(it) }

    fun works(code: String, codes: List<String> = CODES): Boolean = fingerprint(code) in codes

    /** Opens the extras; false when the key isn't right. */
    fun unlock(code: String): Boolean {
        if (!works(code)) return false
        prefs.edit().putString("extras_code", code.trim()).apply()
        open = true
        return true
    }
}
