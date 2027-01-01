// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

enum class ThemeMode(val label: String) {
    CINEMA("Cinema"),
    DARK("Dark"),
    AMOLED("AMOLED black"),
    MIDNIGHT("Midnight blue"),
    LIGHT("Light"),
    GLASS("Liquid glass"),
}

/** Ready-made looks: a mode plus an accent, applied together. */
enum class ThemePreset(val label: String, val mode: ThemeMode, val accent: String) {
    GOAT_GOLD("Goat Gold", ThemeMode.CINEMA, "#ffcf33"),
    CRIMSON_NIGHT("Crimson Night", ThemeMode.DARK, "#e8194f"),
    MATCHDAY("Matchday", ThemeMode.CINEMA, "#ff7a1a"),
    OCEAN_GLASS("Ocean Glass", ThemeMode.GLASS, "#22b8f0"),
    AURORA_GLASS("Aurora Glass", ThemeMode.GLASS, "#8b5cf6"),
    ROSE_GLASS("Rose Glass", ThemeMode.GLASS, "#f0468c"),
    EMERALD_BLACK("Emerald Black", ThemeMode.AMOLED, "#10b981"),
    DEEP_SEA("Deep Sea", ThemeMode.MIDNIGHT, "#3b82f6"),
    PAPER("Paper", ThemeMode.LIGHT, "#e8194f"),
}

/** The same colours as the Android app's. */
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

/**
 * The look of the app: a base mode (surfaces/text) plus an accent colour and an optional
 * wallpaper. Applied as CSS looked-up colours on the root, so every page follows live.
 */
object Theme {
    /** Each profile has its own look. */
    private val prefs get() = com.lagradost.cloudstream3.linux.Settings.profilePrefs
    private val listeners = mutableListOf<() -> Unit>()

    fun onChange(listener: () -> Unit) {
        listeners += listener
    }

    fun changed() = listeners.forEach { it() }

    var mode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(prefs.getString("theme_mode", null) ?: "CINEMA") }.getOrDefault(ThemeMode.CINEMA)
        set(v) { prefs.edit().putString("theme_mode", v.name).apply(); changed() }

    /** Accent as #rrggbb; one of [Accent] or a custom colour. */
    var accent: String
        get() = prefs.getString("theme_accent", null)?.takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) } ?: Accent.GOLD.hex
        set(v) { prefs.edit().putString("theme_accent", v).apply(); changed() }

    /** The goat logo's circle: the artwork's own rainbow, or the accent colour (circle and inner ears). */
    var logoRainbow: Boolean
        get() = prefs.getString("theme_logo", null) != "accent"
        set(v) { prefs.edit().putString("theme_logo", if (v) "rainbow" else "accent").apply(); changed() }

    /** For drawing a preview of the other style (Settings): no listeners are told. */
    internal fun setLogoRainbowQuietly(v: Boolean) { prefs.edit().putString("theme_logo", if (v) "rainbow" else "accent").apply() }

    /** Optional wallpaper image file behind every page. */
    var wallpaper: String?
        get() = prefs.getString("theme_wallpaper", null)?.takeIf { it.isNotBlank() && java.io.File(it).exists() }
        set(v) { prefs.edit().putString("theme_wallpaper", v ?: "").apply(); changed() }

    /** How strongly the wallpaper is darkened (or lightened in light mode), 0..1. */
    var wallpaperDim: Double
        get() = prefs.getString("theme_wallpaper_dim", null)?.toDoubleOrNull() ?: 0.65
        set(v) { prefs.edit().putString("theme_wallpaper_dim", v.toString()).apply(); changed() }

    var wallpaperBlur: Boolean
        get() = prefs.getString("theme_wallpaper_blur", null) != "false"
        set(v) { prefs.edit().putString("theme_wallpaper_blur", v.toString()).apply(); changed() }

    val isLight get() = mode == ThemeMode.LIGHT
    val isGlass get() = mode == ThemeMode.GLASS

    fun apply(preset: ThemePreset) {
        prefs.edit().putString("theme_mode", preset.mode.name).putString("theme_accent", preset.accent).apply()
        changed()
    }

    /** The preset matching the current mode and accent, if any. */
    val preset: ThemePreset? get() = ThemePreset.entries.firstOrNull { it.mode == mode && it.accent.equals(accent, true) }

    /** Near-black with [t] of [hex] in it: the glass theme's dark tones, all from the chosen colour (never a fixed purple). */
    fun ink(hex: String, t: Double, alpha: Double = 1.0): String = mix("#0b0b0b", hex, t, alpha)

    /** [hex] turned a little around the colour wheel, so the backdrop has depth and still reads as one colour. */
    private fun near(hex: String, degrees: Double): String {
        val c = javafx.scene.paint.Color.web(hex).deriveColor(degrees, 1.0, 1.0, 1.0)
        return "#%02x%02x%02x".format((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
    }

    /** [hex] as light behind text: bright colours (gold, green) deeper, so white and grey text keeps its contrast. */
    fun glow(hex: String): String {
        val f = Math.pow((0.17 / luminance(hex).coerceAtLeast(0.01)).coerceAtMost(1.0), 1 / 2.2)
        return hex.removePrefix("#").let { c -> listOf(0, 2, 4).joinToString("", "#") { "%02x".format((c.substring(it, it + 2).toInt(16) * f).toInt()) } }
    }

    /** The accent as text on a page: lighter in the glass theme, whose pages have the same colour behind them. */
    val accentText: String get() = if (isGlass) hex(mix(accent, "#ffffff", 0.5, 1.0)) else accent

    /**
     * Liquid glass backdrop when no wallpaper is set: soft light in the chosen colour (a touch warmer and cooler, never another colour) over
     * near-black ink of the same colour, as on Android. JavaFX paints the first layer at the bottom and the last on top.
     */
    fun glassBackdropStyle(accent: String = this.accent): String {
        val a = glow(accent); val warm = near(a, 4.0); val cool = near(a, -3.0)
        return "-fx-background-color: " +
            "linear-gradient(to bottom right, ${ink(accent, 0.27)}, ${ink(accent, 0.23)} 55%, ${ink(accent, 0.21)}), " +
            "radial-gradient(center 62% 108%, radius 65%, ${rgba(warm, 0.30)}, ${rgba(warm, 0.0)}), " +
            "radial-gradient(center 92% 18%, radius 52%, ${rgba(cool, 0.30)}, ${rgba(cool, 0.0)}), " +
            "radial-gradient(center 14% 8%, radius 60%, ${rgba(a, 0.44)}, ${rgba(a, 0.0)});"
    }

    private data class Palette(
        val bg: String, val rail: String, val surface: String, val surface2: String, val surface3: String,
        val line: String, val text: String, val muted: String, val faint: String, val scrim: String, val chip: String,
    )

    private fun palette() = when (mode) {
        // The new look (as on Android): dark slate, a hint of blue-green.
        ThemeMode.CINEMA -> Palette("#0b1216", "#0a1014", "#15212a", "#1f2e39", "#2a3c49", "rgba(160,210,230,0.10)", "#f4f7f9", "#9db0bc", "#68808e", "rgba(3,8,12,0.68)", "rgba(255,255,255,0.07)")
        ThemeMode.DARK -> Palette("#0b0b10", "#101016", "#15151c", "#1d1d26", "#282832", "rgba(255,255,255,0.07)", "#f3f3f6", "#a0a0ad", "#6c6c79", "rgba(0,0,0,0.66)", "rgba(255,255,255,0.06)")
        ThemeMode.AMOLED -> Palette("#000000", "#000000", "#0b0b0d", "#131316", "#1d1d21", "rgba(255,255,255,0.08)", "#f5f5f7", "#9d9da8", "#66666f", "rgba(0,0,0,0.75)", "rgba(255,255,255,0.06)")
        ThemeMode.MIDNIGHT -> Palette("#0a0f1c", "#0d1324", "#121a2e", "#18223a", "#22304d", "rgba(160,190,255,0.10)", "#eef2fb", "#9aa6c2", "#66728e", "rgba(3,6,15,0.7)", "rgba(160,190,255,0.07)")
        // Translucent layers: whatever is behind (glass backdrop or wallpaper) shows through.
        ThemeMode.GLASS -> Palette(hex(ink(accent, 0.15)), "rgba(255,255,255,0.09)", "rgba(255,255,255,0.075)", "rgba(255,255,255,0.11)", "rgba(255,255,255,0.17)", "rgba(255,255,255,0.16)", "#ffffff", "rgba(255,255,255,0.72)", "rgba(255,255,255,0.50)", "rgba(0,0,0,0.55)", "rgba(255,255,255,0.10)")
        ThemeMode.LIGHT -> Palette("#f4f4f7", "#ffffff", "#ffffff", "#f0f0f4", "#e3e3ea", "rgba(0,0,0,0.09)", "#15151b", "#5d5d6b", "#8a8a98", "rgba(20,20,30,0.45)", "rgba(0,0,0,0.05)")
    }

    /** Inline style for the scene root: overrides the looked-up colours in theme.css. */
    fun rootStyle(): String {
        val p = palette()
        val a = accent
        return "-cs-bg: ${p.bg}; -cs-rail: ${p.rail}; -cs-surface: ${p.surface}; -cs-surface-2: ${p.surface2}; " +
            "-cs-surface-3: ${p.surface3}; -cs-line: ${p.line}; -cs-text: ${p.text}; -cs-muted: ${p.muted}; " +
            "-cs-faint: ${p.faint}; -cs-scrim: ${p.scrim}; -cs-chip: ${p.chip}; " +
            // The record player's board: solid, also in Glass, whose surfaces are see-through.
            "-cs-deck: ${when (mode) { ThemeMode.GLASS -> hex(ink(a, 0.26)); ThemeMode.LIGHT -> "#e9ebee"; else -> p.surface2 }}; " +
            "-cs-accent: $a; -cs-accent-text: $accentText; -cs-on-accent: ${onAccent(a)}; " +
            "-cs-glass-tint: ${ink(a, 0.24, 0.66)}; -cs-glass-bar: ${ink(a, 0.22, 0.97)}; -cs-glass-bar-low: ${ink(a, 0.22, 0.93)}; " +
            "-cs-glass-pane: ${ink(a, 0.24, 0.96)}; -cs-glass-pane-low: ${ink(a, 0.18, 0.97)}; -cs-glass-glow: ${rgba(a, 0.10)}; " +
            "-cs-accent-hover: derive($a, 18%); -cs-accent-soft: ${rgba(a, 0.16)}; -cs-accent-glow: ${rgba(a, 0.55)}; " +
            "-cs-bg-0: ${rgba(p.bg, 0.0)}; -cs-bg-60: ${rgba(p.bg, 0.6)}; -cs-bg-85: ${rgba(p.bg, 0.85)}; -cs-bg-96: ${rgba(p.bg, 0.96)}; " +
            // -fx-base feeds derive() in modena, so it must be opaque.
            "-fx-base: ${if (isGlass) hex(ink(a, 0.26)) else p.surface2}; -fx-control-inner-background: ${if (isGlass) hex(ink(a, 0.18)) else p.surface};"
    }

    /** Black or white, whichever reads better on [hex] (dark text on Goat Gold). */
    fun onAccent(hex: String): String {
        return if (luminance(hex) > 0.45) "#14181a" else "white"
    }

    /** How bright [hex] looks, 0..1 (WCAG). */
    fun luminance(hex: String): Double {
        val c = hex.removePrefix("#")
        fun ch(i: Int) = (c.substring(i, i + 2).toInt(16) / 255.0).let { v -> if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4) }
        return 0.2126 * ch(0) + 0.7152 * ch(2) + 0.0722 * ch(4)
    }

    /** [a] mixed with [b] by [t], as rgba with [alpha] . */
    fun mix(a: String, b: String, t: Double, alpha: Double): String {
        fun rgb(h: String) = h.removePrefix("#").let { c -> listOf(0, 2, 4).map { c.substring(it, it + 2).toInt(16) } }
        val x = rgb(a); val y = rgb(b)
        val m = x.indices.map { (x[it] + (y[it] - x[it]) * t).toInt() }
        return "rgba(${m[0]},${m[1]},${m[2]},$alpha)"
    }

    /** "rgba(r,g,b,1.0)" as #rrggbb. */
    private fun hex(rgba: String): String = rgba.substringAfter('(').split(',').take(3).joinToString("", "#") { "%02x".format(it.trim().toInt()) }

    fun rgba(hex: String, alpha: Double): String {
        if (hex.startsWith("rgba")) return hex
        val c = hex.removePrefix("#")
        val (r, g, b) = listOf(0, 2, 4).map { c.substring(it, it + 2).toInt(16) }
        return "rgba($r,$g,$b,$alpha)"
    }

    val background: String get() = palette().bg
}
