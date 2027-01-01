// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.AppDirs
import com.lagradost.cloudstream3.linux.FontFit
import com.lagradost.cloudstream3.linux.Settings
import javafx.scene.text.Font
import javafx.scene.text.Text
import java.io.File

/**
 * The app's font (Settings → Appearance → Font), as on Android: its own, one of these, or one from a file, measured to
 * match the app's own ([FontFit]) so the pages keep their sizes.
 */
object AppFont {
    enum class Choice(val label: String, private vararg val files: String) {
        DEFAULT("Stream Goat"), NOTO("Noto Sans Arabic", "notoarabic_regular", "notoarabic_bold"), RUQAA("Aref Ruqaa", "arefruqaa_regular", "arefruqaa_bold"),
        PINPRINT("Pinprint Dots", "pinprint_regular"), VOLT("Volt Notch", "voltnotch_regular"),
        COIN("Coin Hopper", "coinhopper_regular"), LIFE("Extra Life", "extralife_regular"), SAVE("Save Point", "savepoint_regular"), TOKEN("Token Blaze", "tokenblaze_regular"), VECTOR("Vector Clamp", "vectorclamp_regular"),
        OWN("Your own font");

        /** Its name for the style sheets; read when it's first needed. Null: the app's own. */
        val family: String? by lazy {
            files.mapNotNull { f -> AppFont::class.java.getResourceAsStream("/ui/fonts/$f.ttf")?.use { Font.loadFont(it, 13.0) } }.firstOrNull()?.family
        }
    }

    private val file = File(AppDirs.data, "own-font.ttf")
    private var own: String? = null
    private var looked = false

    val choice: Choice get() = runCatching { Choice.valueOf(Settings.profilePrefs.getString("theme_font", null) ?: "DEFAULT") }.getOrDefault(Choice.DEFAULT).let { if (it == Choice.OWN && family(it) == null) Choice.DEFAULT else it }
    val ownName: String? get() = if (family(Choice.OWN) == null) null else Settings.profilePrefs.getString("theme_font_name", null) ?: own

    fun family(c: Choice = choice): String? {
        if (c != Choice.OWN) return c.family
        if (!looked) { looked = true; own = if (file.isFile) runCatching { file.inputStream().use { Font.loadFont(it, 13.0) }?.family }.getOrNull() else null }
        return own
    }

    fun choose(c: Choice) { Settings.profilePrefs.edit().putString("theme_font", c.name).apply(); Theme.changed() }

    /** Takes the font in [from]. Throws with words to show when it isn't one. */
    fun add(from: File) {
        require(from.length() in 200..30_000_000) { "That isn't a font the app can use. Choose a .ttf or .otf file." }
        val bytes = from.readBytes()
        require(FontFit.isFont(bytes)) { "That isn't a font the app can use. Choose a .ttf or .otf file (a .zip has to be opened first)." }
        val face = requireNotNull(bytes.inputStream().use { Font.loadFont(it, 100.0) }) { "That font can't be read." }
        val width = Text(FontFit.SAMPLE).apply { font = face }.layoutBounds.width / 100
        // Its own name in the app: a font of that name may be on the computer, or have been loaded just now, unfitted.
        file.writeBytes(FontFit.fit(bytes, width, family = "Goat own ${System.currentTimeMillis()}"))
        looked = false
        requireNotNull(family(Choice.OWN)) { "That font can't be read." }
        Settings.profilePrefs.edit().putString("theme_font_name", from.nameWithoutExtension.take(60)).apply()
        choose(Choice.OWN)
    }

    fun removeOwn() { file.delete(); looked = false; choose(Choice.DEFAULT) }

    /** A style sheet over theme.css for the places that name the app's font; null with the app's own. */
    fun styleSheet(): String? {
        val f = family()?.replace("\"", "") ?: return null
        val css = ".root, .hero-big-title, .picker-title, .music-line .music-word, .music-line .music-sung-word { -fx-font-family: \"$f\"; }"
        return "data:text/css;base64," + java.util.Base64.getEncoder().encodeToString(css.toByteArray())
    }
}
