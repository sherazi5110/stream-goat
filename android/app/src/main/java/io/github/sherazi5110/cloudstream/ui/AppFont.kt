// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.FontFit
import io.github.sherazi5110.cloudstream.R
import java.io.File

/**
 * The app's font (Settings → Appearance → Font): its own, one of these, or one from a file. They are measured to match
 * the app's own (the same line height, letters no wider: [FontFit]), so the pages keep their sizes. Letters a font
 * doesn't have come from the device's own.
 */
object AppFont {
    enum class Choice(val label: String) { DEFAULT("Stream Goat"), NOTO("Noto Sans Arabic"), RUQAA("Aref Ruqaa"), PINPRINT("Pinprint Dots"), VOLT("Volt Notch"),
        COIN("Coin Hopper"), LIFE("Extra Life"), SAVE("Save Point"), TOKEN("Token Blaze"), VECTOR("Vector Clamp"), OWN("Your own font") }

    private val prefs get() = io.github.sherazi5110.cloudstream.Settings.profilePrefs
    private val store get() = App.context.getSharedPreferences("own_font", 0)
    /** A new name for every font: the system keeps drawing a file it has opened. */
    private val file: File? get() = store.getString("file", null)?.let { File(App.context.filesDir, "fonts/$it") }
    var choice by mutableStateOf(Choice.DEFAULT)
        private set
    /** The file's own name, once there is one. */
    var ownName by mutableStateOf<String?>(null)
        private set
    private var own by mutableStateOf<FontFamily?>(null)
    /** Your own font's size beside the app's, where its file couldn't be changed (see [FontFit.isCff]). */
    private var ownScale by mutableStateOf(1f)

    private val noto = FontFamily(Font(R.font.notoarabic_regular, FontWeight.Normal), Font(R.font.notoarabic_bold, FontWeight.Bold))
    private val ruqaa = FontFamily(Font(R.font.arefruqaa_regular, FontWeight.Normal), Font(R.font.arefruqaa_bold, FontWeight.Bold))
    private val pinprint = FontFamily(Font(R.font.pinprint_regular, FontWeight.Normal))
    private val volt = FontFamily(Font(R.font.voltnotch_regular, FontWeight.Normal))
    private val coinhopper = FontFamily(Font(R.font.coinhopper_regular, FontWeight.Normal))
    private val extralife = FontFamily(Font(R.font.extralife_regular, FontWeight.Normal))
    private val savepoint = FontFamily(Font(R.font.savepoint_regular, FontWeight.Normal))
    private val tokenblaze = FontFamily(Font(R.font.tokenblaze_regular, FontWeight.Normal))
    private val vectorclamp = FontFamily(Font(R.font.vectorclamp_regular, FontWeight.Normal))

    /** Null: the app's own. */
    fun family(c: Choice = choice): FontFamily? = when (c) {
        Choice.DEFAULT -> null; Choice.NOTO -> noto; Choice.RUQAA -> ruqaa; Choice.PINPRINT -> pinprint; Choice.VOLT -> volt
        Choice.COIN -> coinhopper; Choice.LIFE -> extralife; Choice.SAVE -> savepoint; Choice.TOKEN -> tokenblaze; Choice.VECTOR -> vectorclamp; Choice.OWN -> own
    }
    val scale: Float get() = if (choice == Choice.OWN && own != null) ownScale else 1f

    /** The current profile's choice; the file is shared by all of them. */
    fun load() {
        readOwn()
        choice = runCatching { Choice.valueOf(prefs.getString("theme_font", null) ?: "DEFAULT") }.getOrDefault(Choice.DEFAULT).let { if (it == Choice.OWN && own == null) Choice.DEFAULT else it }
    }

    fun choose(c: Choice) { choice = c; prefs.edit().putString("theme_font", c.name).apply() }

    private fun readOwn() {
        val f = runCatching { file }.getOrNull()
        // Opened once here: a file that can't be drawn would close the app at the first word.
        val ok = f != null && f.isFile && open(f) != null
        own = if (ok) FontFamily(Font(f!!, FontWeight.Normal)) else null
        ownName = if (ok) store.getString("name", null) ?: "font" else null
        ownScale = if (ok) store.getFloat("scale", 1f).coerceIn(0.5f, 1.1f) else 1f
    }

    private fun open(f: File): Typeface? = runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 26) Typeface.Builder(f).build() else Typeface.createFromFile(f)
    }.getOrNull()?.takeIf { it != Typeface.DEFAULT }

    /** Takes the font in [uri] for the app. Throws with words to show when it isn't one. Not on the main thread. */
    fun add(uri: Uri) {
        val cr = App.context.contentResolver
        val name = runCatching { cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull() ?: "font"
        val bytes = cr.openInputStream(uri)!!.use { i ->
            val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(65536)
            while (true) { val n = i.read(buf); if (n < 0) break; out.write(buf, 0, n); require(out.size() < 30_000_000) { "That file is too big for a font." } }
            out.toByteArray()
        }
        require(FontFit.isFont(bytes)) { "That isn't a font the app can use. Choose a .ttf or .otf file (a .zip has to be opened first)." }
        val dir = File(App.context.filesDir, "fonts").apply { mkdirs() }; val part = File(dir, "new.ttf")
        try {
            part.writeBytes(bytes)
            val face = requireNotNull(open(part)) { "That font can't be read." }
            val width = Paint().apply { typeface = face; textSize = 200f }.measureText(FontFit.SAMPLE) / 200.0
            part.writeBytes(FontFit.fit(bytes, width))
            requireNotNull(open(part)) { "That font can't be read." }
            val old = file; val new = File(dir, "own-${System.currentTimeMillis()}.ttf")
            check(part.renameTo(new)) { "The font couldn't be saved." }
            store.edit().putString("file", new.name).putString("name", name.substringBeforeLast('.').take(60))
                .putFloat("scale", if (FontFit.isCff(bytes) && width > 0) (FontFit.WIDTH / width).toFloat().coerceIn(0.5f, 1.06f) else 1f).apply()
            old?.delete()
        } finally { part.delete() }
    }

    /** After [add]: drawn with it from now on (main thread). */
    fun useOwn() { readOwn(); if (own != null) choose(Choice.OWN) }
    fun removeOwn() { file?.delete(); store.edit().clear().apply(); readOwn(); if (choice == Choice.OWN) choose(Choice.DEFAULT) }
}
