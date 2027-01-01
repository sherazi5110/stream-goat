// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.sherazi5110.cloudstream.R

enum class ThemeMode(val label: String) {
    CINEMA("Cinema"),
    DARK("Dark"),
    AMOLED("AMOLED black"),
    MIDNIGHT("Midnight blue"),
    GLASS("Liquid glass"),
}

/** Ready-made looks: a background style plus an accent (and a second colour for gradients), applied together. */
enum class ThemePreset(val label: String, val mode: ThemeMode, val accent: String, val accent2: String? = null) {
    GOAT_GOLD("Goat Gold", ThemeMode.CINEMA, "#ffcf33"),
    CRIMSON_NIGHT("Crimson Night", ThemeMode.DARK, "#e8194f"),
    MATCHDAY("Matchday", ThemeMode.CINEMA, "#ff7a1a", "#e3261b"),
    OCEAN_GLASS("Ocean Glass", ThemeMode.GLASS, "#22b8f0"),
    AURORA_GLASS("Aurora Glass", ThemeMode.GLASS, "#8b5cf6"),
    ROSE_GLASS("Rose Glass", ThemeMode.GLASS, "#f0468c"),
    EMERALD_BLACK("Emerald Black", ThemeMode.AMOLED, "#10b981"),
    DEEP_SEA("Deep Sea", ThemeMode.MIDNIGHT, "#3b82f6"),
}

enum class Accent(val label: String, val hex: String) {
    GOLD("Gold", "#ffcf33"),
    CRIMSON("Crimson", "#e8194f"),
    SUNSET("Sunset", "#f97316"),
    EMERALD("Emerald", "#10b981"),
    TEAL("Teal", "#14b8a6"),
    OCEAN("Ocean", "#3b82f6"),
    VIOLET("Violet", "#8b5cf6"),
    ROSE("Rose", "#ec4899"),
}

/** How fast things move: selection, pages, panels. */
enum class Motion(val label: String, val factor: Float) { OFF("Off", 0f), FAST("Fast", 0.5f), NORMAL("Normal", 1f) }

/** A look you saved (Settings → Appearance → Custom): up to 5, next to the ready-made ones. */
data class CustomTheme(val name: String, val mode: ThemeMode, val accent: String, val accent2: String?, val tint: Int)

fun colorOf(hex: String): Color = Color(android.graphics.Color.parseColor(hex))

fun Color.toHex(): String = "#%06x".format(toArgb() and 0xffffff)

private fun Color.toArgb(): Int = android.graphics.Color.argb((alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())

private val HEX = Regex("#[0-9a-fA-F]{6}")

/**
 * The look of the current profile: a background style, an accent (and second colour), a background tint and the
 * effects. Kept as Compose state, so changing it in Settings, or switching profile, repaints every screen at once.
 */
object ThemeState {
    private val prefs get() = io.github.sherazi5110.cloudstream.Settings.profilePrefs
    var mode by mutableStateOf(ThemeMode.CINEMA)
        private set
    var accentHex by mutableStateOf(Accent.GOLD.hex)
        private set
    /** A second colour: buttons and highlights become a gradient from the accent to it. */
    var accent2Hex by mutableStateOf<String?>(null)
        private set
    /** How much of the accent tints the background: 0 none, 1 a little, 2 a lot. */
    var tint by mutableStateOf(0)
        private set
    /** The accent follows the artwork on screen (the selected title's colours). */
    var fromArtwork by mutableStateOf(false)
        private set
    /** The artwork's colour now (set by the screen showing a backdrop), used when [fromArtwork] is on. */
    var artwork by mutableStateOf<Color?>(null)
    /** Glass blur on bars, sheets and dialogs (off: solid colours, for slow TVs). */
    var blur by mutableStateOf(true)
        private set
    /** A fine film grain over backdrops. */
    var grain by mutableStateOf(true)
        private set
    var motion by mutableStateOf(Motion.NORMAL)
        private set
    var customThemes by mutableStateOf<List<CustomTheme>>(emptyList())
        private set
    /** The goat logo's circle: the artwork's own rainbow, or the accent colour (circle and inner ears). */
    var logoRainbow by mutableStateOf(true)
        private set

    /** Reads the current profile's look (at start and after switching profile). New profiles get Goat Gold. */
    fun load() {
        mode = runCatching { ThemeMode.valueOf(prefs.getString("theme_mode", null) ?: "CINEMA") }.getOrDefault(ThemeMode.CINEMA)
        accentHex = prefs.getString("theme_accent", null)?.takeIf { it.matches(HEX) } ?: Accent.GOLD.hex
        accent2Hex = prefs.getString("theme_accent2", null)?.takeIf { it.matches(HEX) }
        // Read by type with a fallback: a restored backup can hold these as another type (it closed the app at start).
        fun other(k: String): Any? = runCatching { prefs.all?.get(k) }.getOrNull()
        fun flag(k: String, def: Boolean) = runCatching { prefs.getBoolean(k, def) }.getOrElse {
            when (val v = other(k)) { is String -> v.toBooleanStrictOrNull() ?: def; else -> def } }
        tint = runCatching { prefs.getInt("theme_tint", 0) }.getOrElse {
            (other("theme_tint") as? Number)?.toInt() ?: (other("theme_tint") as? String)?.toIntOrNull() ?: 0 }.coerceIn(0, 2)
        fromArtwork = flag("theme_artwork", false)
        blur = flag("theme_blur", !io.github.sherazi5110.cloudstream.Images.lowMemoryDevice)
        grain = flag("theme_grain", true)
        motion = runCatching { Motion.valueOf(prefs.getString("theme_motion", null) ?: "NORMAL") }.getOrDefault(Motion.NORMAL)
        customThemes = runCatching { parseCustom(prefs.getString("theme_custom", null)) }.getOrDefault(emptyList())
        logoRainbow = prefs.getString("theme_logo", null) != "accent"
        AppFont.load()
    }

    fun changeLogo(rainbow: Boolean) { logoRainbow = rainbow; prefs.edit().putString("theme_logo", if (rainbow) "rainbow" else "accent").apply() }
    fun changeMode(m: ThemeMode) { mode = m; prefs.edit().putString("theme_mode", m.name).apply() }
    fun changeAccent(hex: String) { accentHex = hex; prefs.edit().putString("theme_accent", hex).apply() }
    fun changeAccent2(hex: String?) { accent2Hex = hex; prefs.edit().putString("theme_accent2", hex).apply() }
    fun changeTint(t: Int) { tint = t.coerceIn(0, 2); prefs.edit().putInt("theme_tint", tint).apply() }
    fun changeFromArtwork(on: Boolean) { fromArtwork = on; prefs.edit().putBoolean("theme_artwork", on).apply() }
    fun changeBlur(on: Boolean) { blur = on; prefs.edit().putBoolean("theme_blur", on).apply() }
    fun changeGrain(on: Boolean) { grain = on; prefs.edit().putBoolean("theme_grain", on).apply() }
    fun changeMotion(m: Motion) { motion = m; prefs.edit().putString("theme_motion", m.name).apply() }

    fun apply(p: ThemePreset) { changeMode(p.mode); changeAccent(p.accent); changeAccent2(p.accent2); changeTint(0) }
    val preset: ThemePreset? get() = ThemePreset.entries.firstOrNull {
        it.mode == mode && it.accent.equals(accentHex, true) && (it.accent2 ?: "").equals(accent2Hex ?: "", true) && tint == 0
    }

    fun apply(t: CustomTheme) { changeMode(t.mode); changeAccent(t.accent); changeAccent2(t.accent2); changeTint(t.tint) }
    val custom: CustomTheme? get() = customThemes.firstOrNull {
        it.mode == mode && it.accent.equals(accentHex, true) && (it.accent2 ?: "").equals(accent2Hex ?: "", true) && it.tint == tint
    }

    /** Saves the current look under [name] (the oldest goes past 5). */
    fun saveCustom(name: String) {
        val t = CustomTheme(name.trim().ifBlank { "My theme" }, mode, accentHex, accent2Hex, tint)
        customThemes = (customThemes.filterNot { it.name == t.name } + t).takeLast(5)
        prefs.edit().putString("theme_custom", customJson(customThemes)).apply()
    }

    fun deleteCustom(t: CustomTheme) {
        customThemes = customThemes - t
        prefs.edit().putString("theme_custom", customJson(customThemes)).apply()
    }

    internal fun customJson(list: List<CustomTheme>): String = org.json.JSONArray(list.map { t ->
        org.json.JSONObject().put("name", t.name).put("mode", t.mode.name).put("accent", t.accent).put("accent2", t.accent2 ?: "").put("tint", t.tint)
    }).toString()

    internal fun parseCustom(json: String?): List<CustomTheme> {
        if (json.isNullOrBlank()) return emptyList()
        val a = org.json.JSONArray(json)
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val accent = o.optString("accent").takeIf { it.matches(HEX) } ?: return@mapNotNull null
            CustomTheme(o.optString("name", "My theme"), runCatching { ThemeMode.valueOf(o.optString("mode")) }.getOrDefault(ThemeMode.CINEMA),
                accent, o.optString("accent2").takeIf { it.matches(HEX) }, o.optInt("tint", 0).coerceIn(0, 2))
        }
    }
}

/**
 * Colours of the current look, by role (read in composition, so they follow [ThemeState]). Every screen takes its
 * colours from here, so a theme reaches the whole app.
 */
object Palette {
    private val mode get() = ThemeState.mode
    /**
     * A phone (never a TV, tablet or computer): its own look, from the phone design. Flat surfaces, white pills for
     * what's chosen, Figtree. Set by the theme from the window's size.
     */
    var phone by mutableStateOf(false)
        internal set
    /** Phones, with the blue and glass themes: the design's own colours, turned to the colour chosen in Settings. */
    private val flat: Boolean get() = phone && (mode == ThemeMode.GLASS || mode == ThemeMode.MIDNIGHT)
    private val shades = HashMap<Long, Color>()
    /** One of the design's blue tones, in the accent's hue (with a blue accent, exactly as designed). */
    private fun shade(rgb: Int): Color {
        val a = accent
        val key = (a.toArgb().toLong() shl 32) or rgb.toLong()
        return synchronized(shades) { shades.getOrPut(key) {
            if (shades.size > 400) shades.clear()
            val of = FloatArray(3); val to = FloatArray(3)
            android.graphics.Color.colorToHSV(a.copy(alpha = 1f).toArgb(), of)
            android.graphics.Color.colorToHSV(rgb or (0xFF shl 24), to)
            if (kotlin.math.abs(of[0] - 220f) < 14f && of[1] > 0.3f) Color(rgb or (0xFF shl 24))
            else { to[0] = of[0]; to[1] *= (of[1] / 0.6f).coerceAtMost(1f); Color(android.graphics.Color.HSVToColor(to)) }
        } }
    }
    /** How much of the accent mixes into the background (Settings → Appearance → Background tint). */
    private val tintAmount: Float get() = when (ThemeState.tint) { 1 -> 0.06f; 2 -> 0.14f; else -> 0f }
    // AMOLED stays pure black: no accent tint in the background.
    private fun tinted(c: Color): Color = if (tintAmount == 0f || mode == ThemeMode.GLASS || mode == ThemeMode.AMOLED) c
        else androidx.compose.ui.graphics.lerp(c, colorOf(ThemeState.accentHex), tintAmount)

    val background: Color get() = if (flat) shade(0x0A0E18) else tinted(when (mode) {
        ThemeMode.CINEMA -> Color(0xFF0B1216)
        ThemeMode.DARK -> Color(0xFF0C0C10)
        ThemeMode.AMOLED -> Color(0xFF000000)
        ThemeMode.MIDNIGHT -> Color(0xFF0A0F1C)
        ThemeMode.GLASS -> ink(0.15f)
    })
    val rail: Color get() = if (flat) shade(0x0A0E18) else tinted(when (mode) {
        ThemeMode.CINEMA -> Color(0xFF0A1014)
        ThemeMode.DARK -> Color(0xFF09090C)
        ThemeMode.AMOLED -> Color(0xFF000000)
        ThemeMode.MIDNIGHT -> Color(0xFF0D1324)
        ThemeMode.GLASS -> Color.White.copy(alpha = 0.07f)
    })
    val surface: Color get() = if (flat) shade(0x141B2B) else tinted(when (mode) {
        ThemeMode.CINEMA -> Color(0xFF15212A)
        ThemeMode.DARK -> Color(0xFF17171C)
        ThemeMode.AMOLED -> Color(0xFF0B0B0D)
        ThemeMode.MIDNIGHT -> Color(0xFF121A2E)
        ThemeMode.GLASS -> Color.White.copy(alpha = 0.08f)
    })
    val surfaceHigh: Color get() = if (flat) shade(0x1E2740) else tinted(when (mode) {
        ThemeMode.CINEMA -> Color(0xFF1F2E39)
        ThemeMode.DARK -> Color(0xFF25252C)
        ThemeMode.AMOLED -> Color(0xFF17171B)
        ThemeMode.MIDNIGHT -> Color(0xFF1C2742)
        ThemeMode.GLASS -> Color.White.copy(alpha = 0.13f)
    })
    val isGlass: Boolean get() = mode == ThemeMode.GLASS && !phone
    /** Near-black with [t] of the accent in it: the glass theme's dark tones, all from the chosen colour (never a fixed purple). */
    fun ink(t: Float, of: Color = accent): Color = androidx.compose.ui.graphics.lerp(Color(0xFF0B0B0B), of, t)
    /** AMOLED black: pages stay pure black, with no coloured glow behind them. */
    val isAmoled: Boolean get() = mode == ThemeMode.AMOLED
    /** Bars, sheets and dialogs over pictures: see-through glass when blur is on, else solid. */
    val bar: Color get() = surface.copy(alpha = if (ThemeState.blur) 0.72f else 0.96f)
    /**
     * Sheets, dialogs and menus: the theme's solid surface, or in the glass theme a dark glass tint (never "white at
     * 8%" made more opaque, which turned panels white with white text on them).
     */
    val panel: Color get() = if (isGlass) Glass.solid else surface.copy(alpha = 1f)
    /**
     * Panels and cards at [alpha]: the theme's surface, or in the glass themes the theme's own dark glass (deep ink
     * tinted with the accent, as the bars), never "white at 8%" made more opaque, which gave white panels with white
     * text on them (Live TV, YouTube).
     */
    fun pane(alpha: Float): Color = if (isGlass)
        ink(0.24f).copy(alpha = alpha.coerceAtLeast(0.6f))
        else surface.copy(alpha = alpha)

    /** Solid content cards that need readable text whatever is behind (episode titles…): dark ink in glass. */
    val card: Color get() = if (isGlass) ink(0.18f).copy(alpha = 0.92f) else surface.copy(alpha = 0.92f)
    val outline: Color get() = if (flat) shade(0x2C3857) else when (mode) {
        ThemeMode.GLASS -> Color.White.copy(alpha = 0.18f)
        ThemeMode.CINEMA -> Color(0xFF2B3C48)
        else -> Color(0xFF34343C)
    }
    /** The accent: the chosen colour, or the artwork's when "Colours from artwork" is on. */
    val accent: Color get() = ThemeState.artwork?.takeIf { ThemeState.fromArtwork } ?: colorOf(ThemeState.accentHex)
    /** The accent as text on a page: lighter in the glass theme, whose pages have the same colour behind them. */
    val accentText: Color get() = when {
        phone -> androidx.compose.ui.graphics.lerp(accent, Color.White, (0.62f - accent.luminance()).coerceIn(0f, 0.34f))
        isGlass -> androidx.compose.ui.graphics.lerp(accent, Color.White, 0.50f)
        else -> accent
    }
    /** The rest of a progress line. */
    val track: Color get() = if (flat) shade(0x33405F) else Color.White.copy(alpha = 0.22f)
    /** The Extensions card in Settings: the accent deep enough for white text. */
    val extensionsCard: Color get() = if (flat) shade(0x2450B8) else androidx.compose.ui.graphics.lerp(Color.Black, accent, if (accent.luminance() > 0.3f) 0.5f else 0.75f)
    /** Phones: what's chosen (a chip, a section, the open page) and the main buttons: a white pill with dark text. */
    val chosen = Color(0xFFF4F6FB)
    val onChosen = Color(0xFF0A0E18)
    /** [c] as light behind text: bright colours (gold, green) deeper, so white and grey text keeps its contrast. */
    fun glow(c: Color): Color {
        val f = Math.pow((0.17 / c.luminance().coerceAtLeast(0.01f)).coerceAtMost(1.0), 1 / 2.2).toFloat()
        return Color(c.red * f, c.green * f, c.blue * f)
    }
    /** The second colour of gradients (the accent itself when none is chosen). */
    val accent2: Color get() = ThemeState.accent2Hex?.let { colorOf(it) }?.takeIf { !ThemeState.fromArtwork || ThemeState.artwork == null } ?: accent
    /** Main buttons and selected chips: the accent, or a gradient to the second colour. */
    val accentBrush: Brush get() = Brush.horizontalGradient(listOf(accent, accent2))
    /** Text and icons on the accent: black on light accents (gold), white on dark ones. */
    val onAccent: Color get() = onColor(accent)
    val text = Color(0xFFFFFFFF)
    val muted: Color get() = if (flat) shade(0xA0ABC2) else when (mode) {
        ThemeMode.MIDNIGHT -> Color(0xFF9AA6C2)
        ThemeMode.CINEMA -> Color(0xFF9DB0BC)
        // Glass: light grey with a touch of the colour (the usual grey leans blue).
        ThemeMode.GLASS -> androidx.compose.ui.graphics.lerp(Color(0xFFB4B4B4), accent, 0.14f)
        else -> Color(0xFFA1A1AA)
    }
    /** The remote's selection ring. */
    val focusRing = Color(0xFFFFFFFF)
    val error = Color(0xFFF87171)
    val warning = Color(0xFFF59E0B)
    /** "LIVE" badges and the live pill. */
    val live = Color(0xFFE11D48)
    /** The "New episodes" badge. */
    val newEpisodes = Color(0xFFFF9F1C)
    val tmdb = Color(0xFF01B4E4)
    val imdb = Color(0xFFF5C518)
    val anilist = Color(0xFF3DB4F2)
    val watched = Color(0xFF4ADE80)
}

/** Black or white, whichever reads better on [c]. */
fun onColor(c: Color): Color = if (c.luminance() > 0.45f) Color(0xFF14181A) else Color.White

private fun Color.luminance(): Float = androidx.compose.ui.graphics.Color(red, green, blue).let {
    fun ch(v: Float) = if (v <= 0.03928f) v / 12.92f else Math.pow(((v + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    0.2126f * ch(it.red) + 0.7152f * ch(it.green) + 0.0722f * ch(it.blue)
}

/** Liquid glass: soft light in the chosen colour (and its second one, when set) over near-black ink of the same colour. */
@Composable
fun GlassBackdrop(modifier: Modifier = Modifier) = androidx.compose.foundation.layout.Box(modifier.glassBackdrop())

/** The glass theme's background, drawn behind what this is on. */
fun Modifier.glassBackdrop(): Modifier = composed {
    val a = Palette.glow(Palette.accent)
    val b = if (Palette.accent2 == Palette.accent) nearHue(a, -3f) else Palette.glow(Palette.accent2)
    // The whole page in the colour, not only the lit corners: they used to fade to plain black.
    val ink = listOf(Palette.ink(0.27f), Palette.ink(0.23f), Palette.ink(0.21f))
    drawBehind {
        drawRect(Brush.linearGradient(ink))
        fun blob(cx: Float, cy: Float, r: Float, c: Color) = drawCircle(
            Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), center = androidx.compose.ui.geometry.Offset(size.width * cx, size.height * cy), radius = size.maxDimension * r),
            radius = size.maxDimension * r, center = androidx.compose.ui.geometry.Offset(size.width * cx, size.height * cy))
        blob(0.62f, 1.05f, 0.65f, nearHue(a, 4f).copy(alpha = 0.30f))
        blob(0.88f, 0.22f, 0.5f, b.copy(alpha = 0.30f))
        blob(0.18f, 0.12f, 0.6f, a.copy(alpha = 0.46f))
    }
}

/** [c] turned a little around the colour wheel: a touch of depth that still reads as the same colour. */
private fun nearHue(c: Color, degrees: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.copy(alpha = 1f).toArgb(), hsv)
    hsv[0] = (hsv[0] + degrees + 360f) % 360f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private val InterText = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)
private val InterTitle = FontFamily(Font(R.font.inter_display_extrabold, FontWeight.ExtraBold))
/** The phone design's font. Letters it doesn't have (Cyrillic, Arabic…) come from the phone's own. */
private val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold),
    Font(R.font.figtree_extrabold, FontWeight.ExtraBold),
)
/** What the app is drawn in when no other font is chosen. */
internal val appOwnFont: FontFamily get() = if (Palette.phone) Figtree else InterText
/** The app's font, and its heavy one for titles. */
val Inter: FontFamily get() = AppFont.family() ?: if (Palette.phone) Figtree else InterText
val InterDisplay: FontFamily get() = AppFont.family() ?: if (Palette.phone) Figtree else InterTitle

private val base = TextStyle(fontFamily = InterText, color = Palette.text)

private val typography = Typography(
    displayLarge = base.copy(fontFamily = InterTitle, fontWeight = FontWeight.ExtraBold, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-0.5).sp),
    displayMedium = base.copy(fontFamily = InterTitle, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, lineHeight = 36.sp),
    headlineSmall = base.copy(fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleLarge = base.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp),
    titleMedium = base.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    titleSmall = base.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
    bodyLarge = base.copy(fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = base.copy(fontSize = 13.sp, lineHeight = 18.sp, color = Palette.muted),
    bodySmall = base.copy(fontSize = 11.sp, color = Palette.muted),
    labelLarge = base.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    labelMedium = base.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
    labelSmall = base.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
)

private val phoneBase = TextStyle(fontFamily = Figtree, color = Palette.text)

private val phoneTypography = Typography(
    displayLarge = phoneBase.copy(fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.7).sp),
    displayMedium = phoneBase.copy(fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.6).sp),
    headlineSmall = phoneBase.copy(fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, lineHeight = 31.sp, letterSpacing = (-0.5).sp),
    titleLarge = phoneBase.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 25.sp, letterSpacing = (-0.2).sp),
    titleMedium = phoneBase.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp),
    titleSmall = phoneBase.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
    bodyLarge = phoneBase.copy(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = phoneBase.copy(fontSize = 14.sp, lineHeight = 20.sp, color = Color.Unspecified),
    bodySmall = phoneBase.copy(fontSize = 13.sp, lineHeight = 18.sp, color = Color.Unspecified),
    labelLarge = phoneBase.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    labelMedium = phoneBase.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 17.sp),
    labelSmall = phoneBase.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp),
)

/** These texts in another font. Spaced letters would pull Arabic ones apart, so the spacing goes. */
private fun Typography.inFont(f: FontFamily): Typography {
    fun TextStyle.f() = copy(fontFamily = f, letterSpacing = 0.sp)
    return Typography(displayLarge.f(), displayMedium.f(), displaySmall.f(), headlineLarge.f(), headlineMedium.f(), headlineSmall.f(), titleLarge.f(), titleMedium.f(), titleSmall.f(),
        bodyLarge.f(), bodyMedium.f(), bodySmall.f(), labelLarge.f(), labelMedium.f(), labelSmall.f())
}

/** The chosen text size (Settings → Appearance → Text size), applied to every screen. */
object TextSize {
    var scale by androidx.compose.runtime.mutableFloatStateOf(io.github.sherazi5110.cloudstream.Settings.textScale)
}

@Composable
fun CloudStreamTheme(content: @Composable () -> Unit) {
    val d = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale * TextSize.scale * AppFont.scale),
        // Urdu (and Arabic) read right to left: the whole app is laid out that way.
        androidx.compose.ui.platform.LocalLayoutDirection provides
            if (io.github.sherazi5110.cloudstream.I18n.rtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,
    ) { ThemedContent(content) }
}

@Composable
private fun ThemedContent(content: @Composable () -> Unit) {
    // Before anything reads a colour: everything in the theme follows it.
    Palette.phone = !isTv && androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp.let { it in 1..599 }
    // The window behind the app (seen while pages change, behind the keyboard and the system bars) takes the
    // theme's background too: it was always dark grey, so AMOLED wasn't black everywhere.
    val view = androidx.compose.ui.platform.LocalView.current
    val bg = Palette.background
    if (!view.isInEditMode) androidx.compose.runtime.SideEffect {
        (view.context as? android.app.Activity)?.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bg.copy(alpha = 1f).toArgb()))
    }
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.accent,
            onPrimary = Palette.onAccent,
            background = Palette.background,
            onBackground = Palette.text,
            surface = Palette.surface,
            onSurface = Palette.text,
            surfaceVariant = Palette.surfaceHigh,
            onSurfaceVariant = Palette.muted,
            // Menus, dialogs and sheets from Material draw on these: solid enough to read in every theme.
            surfaceContainer = if (Palette.isGlass) Palette.panel else Palette.surface,
            surfaceContainerLow = if (Palette.isGlass) Palette.panel else Palette.surface,
            surfaceContainerHigh = if (Palette.isGlass) Palette.panel else Palette.surfaceHigh,
            surfaceContainerHighest = if (Palette.isGlass) Palette.panel else Palette.surfaceHigh,
            outline = Palette.outline,
            secondaryContainer = Palette.accent.copy(alpha = 0.25f),
            onSecondaryContainer = Palette.text,
        ),
        typography = run {
            val font = AppFont.family()
            androidx.compose.runtime.remember(Palette.muted, Palette.phone, font) {
                val t = if (Palette.phone) phoneTypography.copy(bodyMedium = phoneTypography.bodyMedium.copy(color = Palette.muted), bodySmall = phoneTypography.bodySmall.copy(color = Palette.muted)) else typography
                if (font == null) t else t.inFont(font)
            }
        },
        content = content,
    )
}
