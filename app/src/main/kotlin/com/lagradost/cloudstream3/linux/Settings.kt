// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux

import android.content.SharedPreferences

/** DNS-over-HTTPS resolvers, the same list the Android app offers (RequestsHelper.kt / DohProviders.kt). */
enum class DnsProvider(val label: String, val url: String?, val ips: List<String>) {
    SYSTEM("System default", null, emptyList()),
    CLOUDFLARE("Cloudflare", "https://cloudflare-dns.com/dns-query", listOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001")),
    GOOGLE("Google", "https://dns.google/dns-query", listOf("8.8.4.4", "8.8.8.8")),
    ADGUARD("AdGuard", "https://dns.adguard.com/dns-query", listOf("94.140.14.140", "94.140.14.141")),
    QUAD9("Quad9", "https://dns.quad9.net/dns-query", listOf("9.9.9.9", "149.112.112.112")),
    DNS_SB("DNS.SB", "https://doh.dns.sb/dns-query", listOf("185.222.222.222", "45.11.45.11")),
    DNS_WATCH("DNS.Watch", "https://resolver2.dns.watch/dns-query", listOf("84.200.69.80", "84.200.70.40")),
    CANADIAN_SHIELD("Canadian Shield", "https://private.canadianshield.cira.ca/dns-query", listOf("149.112.121.10", "149.112.122.10")),
}

/**
 * App settings (separate from the key store extensions use). App-wide ones live in
 * "linux_settings"; the look and player preferences belong to the current [Profiles] profile.
 */
object Settings {
    private val prefs: SharedPreferences get() = Platform.context.getSharedPreferences("linux_settings", 0)

    /** The current profile's preferences (theme, player, home). */
    val profilePrefs: SharedPreferences get() = Platform.context.getSharedPreferences(Profiles.file("profile_settings"), 0)

    private val PROFILE_KEYS = setOf(
        "auto_play_next", "skip_buttons", "auto_skip", "subtitle_language", "subtitle_start", "preferred_quality", "player_volume", "hero_slider", "anti_spoiler",
        "player_equalizer", "audio_language", "subtitle_size", "subtitle_color", "subtitle_outline", "subtitle_background",
        "player_zoom", "last_home_provider", "show_nsfw",
        "theme_mode", "theme_accent", "theme_wallpaper", "theme_wallpaper_dim", "theme_wallpaper_blur",
    )

    private fun store(key: String) = if (key in PROFILE_KEYS) profilePrefs else prefs
    private fun string(key: String, def: String) = store(key).getString(key, null) ?: def
    private fun put(key: String, value: Any) {
        store(key).edit().putString(key, value.toString()).apply()
    }

    /** Before profiles (v5 and older) these were app-wide: they become the first profile's. */
    fun migrateToProfiles() {
        if (prefs.contains("profiles_migrated")) return
        val target = Platform.context.getSharedPreferences("profile_settings", 0).edit()
        prefs.getAll().forEach { (k, v) -> if (k in PROFILE_KEYS && v is String) target.putString(k, v) }
        target.apply()
        prefs.edit().putString("profiles_migrated", "true").apply()
    }

    /** Lower-power playback for low-end PCs and battery: skip H.264 deblocking, buffer more. */
    var batterySaver: Boolean
        get() = string("battery_saver", "false").toBoolean()
        set(v) = put("battery_saver", v)

    var autoPlayNext: Boolean
        get() = string("auto_play_next", "true").toBoolean()
        set(v) = put("auto_play_next", v)

    /** Anime: show "Skip intro" / "Skip credits" buttons (times from AniSkip). */
    var skipButtons: Boolean
        get() = string("skip_buttons", "true").toBoolean()
        set(v) = put("skip_buttons", v)

    /** Anime: skip intros and recaps without asking. */
    var autoSkip: Boolean
        get() = string("auto_skip", "false").toBoolean()
        set(v) = put("auto_skip", v)

    /** Subtitles when a video starts: OFF, LANGUAGE (yours, [subtitleLanguage]) or VIDEO (as the video has them). */
    var subtitleStart: String
        get() = string("subtitle_start", "").takeIf { it in listOf("OFF", "LANGUAGE", "VIDEO") } ?: if (subtitleLanguage.isBlank()) "VIDEO" else "LANGUAGE"
        set(v) = put("subtitle_start", v)

    /** Subtitle languages to turn on automatically, e.g. "en" or "ar,en", in order. */
    var subtitleLanguage: String
        get() = string("subtitle_language", "")
        set(v) = put("subtitle_language", v)

    /** What Play does: BEST (as it comes) starts the best source; LANGUAGE starts the best one in your language, and lists the sources when there's none; CHOOSE always lists them. */
    var playStart: String
        get() = when (string("auto_play", "true")) { "true" -> "BEST"; "language" -> "LANGUAGE"; else -> "CHOOSE" }
        set(v) = put("auto_play", when (v) { "BEST" -> "true"; "LANGUAGE" -> "language"; else -> "false" })

    // ---- Debrid (Settings → Metadata & integrations → Debrid service), kept when signing out ----

    /** Prepare links: how many ⚡ cached torrents get their stream ready in the background (0 = off). */
    var debridPrepare: Int
        get() = string("debrid_prepare", "1").toIntOrNull()?.coerceIn(0, 3) ?: 1
        set(v) = put("debrid_prepare", v.coerceIn(0, 3))
    /** Hide torrents the service says aren't ready (⚡ only). */
    var debridOnlyCached: Boolean
        get() = string("debrid_only_cached", "false").toBoolean()
        set(v) = put("debrid_only_cached", v)
    /** Hide cinema recordings (CAM, TS, screeners). */
    var debridHideCam: Boolean
        get() = string("debrid_hide_cam", "false").toBoolean()
        set(v) = put("debrid_hide_cam", v)
    /** Torrent order: "best" (quality, as for all sources), "largest" or "smallest". */
    var debridSort: String
        get() = string("debrid_sort", "best")
        set(v) = put("debrid_sort", v)
    /** Largest torrent shown, in GB (0 = any size). */
    var debridMaxGb: Int
        get() = string("debrid_max_gb", "0").toIntOrNull() ?: 0
        set(v) = put("debrid_max_gb", v)
    /** At most this many torrents of each resolution (0 = no limit). */
    var debridPerResolution: Int
        get() = string("debrid_per_resolution", "0").toIntOrNull() ?: 0
        set(v) = put("debrid_per_resolution", v)
    /** At most this many torrents in all (0 = all). */
    var debridMaxResults: Int
        get() = string("debrid_max_results", "0").toIntOrNull() ?: 0
        set(v) = put("debrid_max_results", v)

    /** Preferred maximum quality in pixels; higher sources are ranked below it. 0 = best available. */
    var preferredQuality: Int
        get() = string("preferred_quality", "1080").toInt()
        set(v) = put("preferred_quality", v)

    var dns: DnsProvider
        get() = runCatching { DnsProvider.valueOf(string("dns", "SYSTEM")) }.getOrDefault(DnsProvider.SYSTEM)
        set(v) = put("dns", v.name)

    /** [Unblock]: reach extension sites a network blocks by their name, automatically. On unless turned off. */
    var autoUnblock: Boolean
        get() = string("auto_unblock", "true").toBoolean()
        set(v) = put("auto_unblock", v)

    /** Use system DNS for a while when the DNS-over-HTTPS resolver fails. */
    var dnsFallback: Boolean
        get() = string("dns_fallback", "true").toBoolean()
        set(v) = put("dns_fallback", v)

    /** Upper bound for one provider's loadLinks call; links found before it are kept. */
    var sourcesTimeoutSeconds: Int
        get() = string("sources_timeout", "60").toInt()
        set(v) = put("sources_timeout", v)

    var autoUpdateExtensions: Boolean
        get() = string("auto_update_extensions", "true").toBoolean()
        set(v) = put("auto_update_extensions", v)

    /** Built-in player volume, 0–200 (VLC allows boosting above 100). */
    var playerVolume: Int
        get() = string("player_volume", "100").toIntOrNull()?.coerceIn(0, 200) ?: 100
        set(v) = put("player_volume", v)

    /** Look for a newer release on GitHub once a day at startup. */
    var checkUpdates: Boolean
        get() = string("check_updates", "true") == "true"
        set(v) = put("check_updates", v)

    /** Updates from the "test-build" pre-release instead of releases. */
    var testBuilds: Boolean
        get() = string("update_test_builds", "false") == "true"
        set(v) = put("update_test_builds", v)

    /** Home: rotate the featured banner through the first catalog's top titles. */
    var heroSlider: Boolean
        get() = string("hero_slider", "true") == "true"
        set(v) = put("hero_slider", v)

    /** Hide thumbnails and descriptions of episodes not watched yet. */
    var antiSpoiler: Boolean
        get() = string("anti_spoiler", "false") == "true"
        set(v) = put("anti_spoiler", v)

    /** VLC equalizer preset name ("Rock", "Classical", …); empty = off. */
    var playerEqualizer: String
        get() = string("player_equalizer", "")
        set(v) = put("player_equalizer", v)

    /** Audio languages to pick automatically, e.g. "en" or "ja,en"; empty = the stream's default. */
    var audioLanguage: String
        get() = string("audio_language", "")
        set(v) = put("audio_language", v.trim())

    /** Subtitle look: size SMALL/NORMAL/LARGE/HUGE, text colour, outline 0–6, background box. */
    var subtitleSize: String
        get() = string("subtitle_size", "NORMAL")
        set(v) = put("subtitle_size", v)
    var subtitleColor: String
        get() = string("subtitle_color", "#ffffff")
        set(v) = put("subtitle_color", v)
    var subtitleOutline: Int
        get() = string("subtitle_outline", "4").toIntOrNull()?.coerceIn(0, 6) ?: 4
        set(v) = put("subtitle_outline", v)
    var subtitleBackground: Boolean
        get() = string("subtitle_background", "false") == "true"
        set(v) = put("subtitle_background", v)

    /** Built-in player zoom mode, a [com.lagradost.cloudstream3.linux.ui.Zoom] name. */
    /**
     * Which player plays a source: "AUTO" (mpv, VLC when mpv isn't there) or "VLC". The player menu can switch while
     * watching.
     */
    var playerEngine: String
        get() = string("player_engine", "AUTO")
        set(v) = put("player_engine", v)

    var playerZoom: String
        get() = string("player_zoom", "FIT")
        set(v) = put("player_zoom", v)

    /**
     * Show adult (NSFW) extensions and titles, like the Android app's setting. Off by default,
     * per profile, never in kids profiles.
     */
    var showNsfw: Boolean
        get() = string("show_nsfw", "false") == "true"
        set(v) { put("show_nsfw", v); ContentFilter.syncAdult() }

    /** Where downloads go; blank = ~/Downloads/CloudStream. */
    var downloadFolder: String
        get() = string("download_folder", "")
        set(v) = put("download_folder", v)

    var lastHomeProvider: String?
        get() = string("last_home_provider", "").ifBlank { null }
        set(v) = put("last_home_provider", v ?: "")

    /** Extension languages to show (lowercase codes such as "en", "hi"); empty = all, like the official app. */
    var extensionLanguages: Set<String>
        get() = string("extension_languages", "").split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        set(v) = put("extension_languages", v.joinToString(","))

    /** Media types to show extensions for (TvType names); empty = all ("Preferred media" in the official app). */
    var mediaTypes: Set<String>
        get() = string("media_types", "").split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        set(v) = put("media_types", v.joinToString(","))

    /** Install every new extension of the added repositories by itself, at startup. */
    var autoInstallExtensions: Boolean
        get() = string("auto_install_extensions", "false").toBoolean()
        set(v) = put("auto_install_extensions", v)

    /** Downloads running at the same time (1–5). */
    /** Start finding an episode's sources when its title page opens, so Play starts sooner. */
    var prepareSources: Boolean
        get() = string("prepare_sources", "true").toBoolean()
        set(v) = put("prepare_sources", v)

    /** Connections per download (like IDM): pieces of a file, or stream segments, fetched at the same time. */
    var downloadConnections: Int
        get() = string("download_connections", "8").toIntOrNull()?.coerceIn(1, 16) ?: 8
        set(v) = put("download_connections", v.coerceIn(1, 16))

    /** Ask which source and quality to download (otherwise the best one is picked). */
    var downloadAsk: Boolean
        get() = string("download_ask", "true").toBoolean()
        set(v) = put("download_ask", v)

    var parallelDownloads: Int
        get() = string("parallel_downloads", "2").toIntOrNull()?.coerceIn(1, 5) ?: 2
        set(v) = put("parallel_downloads", v.coerceIn(1, 5))

    /** The short animated intro at startup (off: a plain splash while extensions load). */
    var startupAnimation: Boolean
        get() = string("startup_animation", "true").toBoolean()
        set(v) = put("startup_animation", v)

    /** Sharper lines for animation: OFF, AUTO (animated titles) or ON (everything). */
    var animeEnhance: String
        get() = string("anime_enhance", "AUTO")
        set(v) = put("anime_enhance", v)

    /** Colour correction for HDR video shown on an SDR picture: OFF, AUTO (sources marked HDR/Dolby Vision) or ON. */
    var hdrFix: String
        get() = string("hdr_fix", "AUTO")
        set(v) = put("hdr_fix", v)

    // ---------- YouTube and Music (as on Android) ----------

    /** Settings → YouTube: the highest quality videos start at (0 = automatic). */
    var ytQuality: Int
        get() = string("yt_quality", "0").toIntOrNull() ?: 0
        set(v) = put("yt_quality", v)
    /** Captions on when a video has them. */
    var ytCaptions: Boolean
        get() = string("yt_captions", "false").toBoolean()
        set(v) = put("yt_captions", v)
    /** The next video plays when one ends. */
    var ytAutoplay: Boolean
        get() = string("yt_autoplay", "true").toBoolean()
        set(v) = put("yt_autoplay", v)
    var ytSpeed: Float
        get() = string("yt_speed", "1").toFloatOrNull()?.coerceIn(0.25f, 4f) ?: 1f
        set(v) = put("yt_speed", v)
    /** The YouTube and Music tabs (off hides them). */
    var showYouTube: Boolean
        get() = string("show_youtube", "true").toBoolean()
        set(v) = put("show_youtube", v)
    var showMusic: Boolean
        get() = string("show_music", "true").toBoolean()
        set(v) = put("show_music", v)

    /** Settings → Music: the country and song languages of its charts ("" = this computer's country), and its first-time setup. */
    var musicCountry: String
        get() = string("music_country", "")
        set(v) = put("music_country", v)
    var musicLanguages: List<String>
        get() = string("music_languages", "").split(',').map { it.trim() }.filter { it.isNotBlank() }.distinct()
        set(v) = put("music_languages", v.joinToString(","))
    var musicSetupDone: Boolean
        get() = string("music_setup", "false").toBoolean()
        set(v) = put("music_setup", v)
    /** Songs keep playing on the app's other pages (off: they pause when you leave Music). */
    var musicBackground: Boolean
        get() = string("music_background", "true").toBoolean()
        set(v) = put("music_background", v)
    /** The best sound there is, or up to 160 kbps. */
    var musicHighQuality: Boolean
        get() = string("music_hq", "true").toBoolean()
        set(v) = put("music_hq", v)
    /** Songs like the last one go on when the queue ends. */
    var musicAutoplay: Boolean
        get() = string("music_autoplay", "true").toBoolean()
        set(v) = put("music_autoplay", v)
    /** Seconds each song fades in and out (0 = off). */
    var musicFade: Int
        get() = string("music_fade", "0").toIntOrNull()?.coerceIn(0, 20) ?: 0
        set(v) = put("music_fade", v)
    /** Music: how the lyrics' lines come to life as they're sung. */
    var lyricsMotion: LyricsMotion
        get() = LyricsMotion.of(string("music_lyrics_motion", ""))
        set(v) = put("music_lyrics_motion", v.name)
    var musicSpeed: Float
        get() = string("music_speed", "1").toFloatOrNull()?.coerceIn(0.25f, 4f) ?: 1f
        set(v) = put("music_speed", v)
    /** An equalizer preset's place in [EqPresets] (-1 = off). */
    var musicEq: Int
        get() = string("music_eq", "-1").toIntOrNull() ?: -1
        set(v) = put("music_eq", v)
    /** Percent (100-200). */
    var musicBoost: Int
        get() = string("music_boost", "100").toIntOrNull()?.coerceIn(100, 200) ?: 100
        set(v) = put("music_boost", v)
}
