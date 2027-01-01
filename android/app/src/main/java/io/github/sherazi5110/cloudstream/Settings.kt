// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream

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
 * "app_settings"; the look and player preferences belong to the current [Profiles] profile.
 */
object Settings {
    private val prefs: SharedPreferences get() = App.context.getSharedPreferences("app_settings", 0)

    /** The current profile's preferences (theme, player, home). */
    val profilePrefs: SharedPreferences get() = App.context.getSharedPreferences(Profiles.file("profile_settings"), 0)

    private val PROFILE_KEYS = setOf(
        "auto_play",
        "auto_play_next", "skip_buttons", "auto_skip", "subtitle_language", "subtitle_start", "preferred_quality", "player_volume", "hero_slider", "anti_spoiler",
        "player_equalizer", "audio_language", "subtitle_size", "subtitle_color", "subtitle_outline", "subtitle_background",
        "subtitle_font", "subtitle_bold", "subtitle_italic", "subtitle_outline_color", "subtitle_edge", "subtitle_bg_color",
        "subtitle_bg_opacity", "subtitle_height", "subtitle_scale", "subtitle_raise", "subtitle_align", "subtitle_no_captions", "subtitle_no_ads", "subtitle_upper",
        "player_zoom", "last_home_provider", "home_plugin_file", "show_nsfw",
        "theme_mode", "theme_accent", "theme_wallpaper", "theme_wallpaper_dim", "theme_wallpaper_blur",
    )

    private fun store(key: String) = if (key in PROFILE_KEYS) profilePrefs else prefs
    // A backup from another build can hold a value of another type: read as text, not a crash at every start.
    private fun string(key: String, def: String) =
        runCatching { store(key).getString(key, null) }.getOrElse { store(key).all[key]?.toString() } ?: def
    private fun put(key: String, value: Any) {
        store(key).edit().putString(key, value.toString()).apply()
    }

    /** Settings → Phone remote: the phone page that controls the app is on (while the app runs). */
    var phoneRemote: Boolean
        get() = string("phone_remote", "false").toBoolean()
        set(v) = put("phone_remote", v)

    /** The remote's pairing code (4 digits), kept so a phone can pair again with the same code. */
    var phoneRemoteCode: String
        get() = string("phone_remote_code", "")
        set(v) = put("phone_remote_code", v)

    /** Paired phones: a JSON array of {token, name, at}. */
    var phoneRemotePhones: String
        get() = string("phone_remote_phones", "[]")
        set(v) = put("phone_remote_phones", v)

    /** Phone remote over the internet: the relay room and the key the QR code carries (see RemoteRelay). */
    var remoteRelayRoom: String
        get() = string("remote_relay_room", "")
        set(v) = put("remote_relay_room", v)
    var remoteRelayKey: String
        get() = string("remote_relay_key", "")
        set(v) = put("remote_relay_key", v)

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

    /** Your MDBList API key (mdblist.com → Preferences), for your own lists on Home. Kept on this device only. */
    var mdblistKey: String
        get() = string("mdblist_key", "")
        set(v) = put("mdblist_key", v)
    /** Public MDBList lists shown on Home, by their links. */
    var mdblistLinks: List<String>
        get() = string("mdblist_links", "").lines().map { it.trim() }.filter { it.isNotBlank() }
        set(v) = put("mdblist_links", v.joinToString("\n"))

    /** The app's language ("" = the device's; see I18n). */
    var appLanguage: String
        get() = string("app_language", "")
        set(v) = put("app_language", v)


    /** Music: your country for its charts (two letters; empty = the device's). */
    var musicCountry: String
        get() = string("music_country", "")
        set(v) = put("music_country", v)
    /** Music: song languages for its charts, in order. */
    var musicLanguages: List<String>
        get() = string("music_languages", "").split(',').map { it.trim() }.filter { it.isNotBlank() }.distinct()
        set(v) = put("music_languages", v.joinToString(","))
    /** Music asked for the country and languages already (its first-time setup). */
    var musicSetupDone: Boolean
        get() = string("music_setup", "false").toBoolean()
        set(v) = put("music_setup", v)
    /** Music keeps playing after leaving the Music tab (it always does with the screen off). */
    var musicBackground: Boolean
        get() = string("music_background", "false").toBoolean()
        set(v) = put("music_background", v)
    var musicHighQuality: Boolean
        get() = string("music_hq", "true").toBoolean()
        set(v) = put("music_hq", v)
    /** Music: when the queue ends, songs like the last one carry on (a radio mix). */
    var musicAutoplay: Boolean
        get() = string("music_autoplay", "true").toBoolean()
        set(v) = put("music_autoplay", v)
    /** Music: seconds each song fades in and out (0: straight from one to the next). */
    var musicFade: Int
        get() = string("music_fade", "0").toIntOrNull() ?: 0
        set(v) = put("music_fade", v)
    /** Music: how the lyrics' lines come to life as they're sung. */
    var lyricsMotion: LyricsMotion
        get() = LyricsMotion.of(string("music_lyrics_motion", ""))
        set(v) = put("music_lyrics_motion", v.name)
    /** Music: playback speed (1 = normal). */
    var musicSpeed: Float
        get() = string("music_speed", "1").toFloatOrNull() ?: 1f
        set(v) = put("music_speed", v)
    /** Music: libVLC equalizer preset (-1: off). */
    var musicEq: Int
        get() = string("music_eq", "-1").toIntOrNull() ?: -1
        set(v) = put("music_eq", v)
    /** Music: volume in percent, above 100 louder (libVLC goes up to 200). */
    var musicBoost: Int
        get() = string("music_boost", "100").toIntOrNull() ?: 100
        set(v) = put("music_boost", v)

    /** Subtitles in your languages from OpenSubtitles when the source has none (auto-load). */
    var subtitleOnline: Boolean
        get() = string("subtitle_online", "true").toBoolean()
        set(v) = put("subtitle_online", v)

    /** What Play does: CHOOSE (as it comes) opens the sources; LANGUAGE starts the best one in your language, and opens the sources when there's none; BEST always starts. */
    var playStart: String
        get() = when (string("auto_play", "false")) { "true" -> "BEST"; "language" -> "LANGUAGE"; else -> "CHOOSE" }
        set(v) = put("auto_play", when (v) { "BEST" -> "true"; "LANGUAGE" -> "language"; else -> "false" })

    /** Preferred maximum quality in pixels; higher sources are ranked below it. 0 = best available. */
    var preferredQuality: Int
        get() = string("preferred_quality", "1080").toIntOrNull() ?: 1080
        set(v) = put("preferred_quality", v)

    var dns: DnsProvider
        get() = runCatching { DnsProvider.valueOf(string("dns", "SYSTEM")) }.getOrDefault(DnsProvider.SYSTEM)
        set(v) = put("dns", v.name)

    /** Use system DNS for a while when the DNS-over-HTTPS resolver fails. */
    /** The remote and mouse guide was shown (TVs see it once, the first time Live TV opens). */
    var remoteHelpSeen: Boolean
        get() = string("remote_help_seen", "false").toBoolean()
        set(v) = put("remote_help_seen", v)
    /** TV: the keyboard opens only when OK is pressed on a text box (off: as soon as a text box is selected, as before 13.1). */
    var keyboardOnOk: Boolean
        get() = string("keyboard_on_ok", "true").toBoolean()
        set(v) = put("keyboard_on_ok", v)
    /** TV: an accent ▶ in the middle of the selected poster (as before 13.1). */
    var posterPlayIcon: Boolean
        get() = string("poster_play_icon", "false").toBoolean()
        set(v) = put("poster_play_icon", v)
    /** TVs and tablets: smaller episode cards, more per row (off: the larger ones from before 13.1). */
    var compactEpisodes: Boolean
        get() = string("compact_episodes", "true").toBoolean()
        set(v) = put("compact_episodes", v)

    /** Poster and card size: "small", "medium" or "large" (Settings → Appearance). */
    var posterSize: String
        get() = string("poster_size", "medium")
        set(v) = put("poster_size", v)
    val posterScale: Float get() = when (posterSize) { "small" -> 0.82f; "large" -> 1.18f; else -> 1f }

    /** [Unblock]: reach extension sites a network blocks by their name, automatically. On unless turned off. */
    var autoUnblock: Boolean
        get() = string("auto_unblock", "true").toBoolean()
        set(v) = put("auto_unblock", v)

    var dnsFallback: Boolean
        get() = string("dns_fallback", "true").toBoolean()
        set(v) = put("dns_fallback", v)

    /** Upper bound for one provider's loadLinks call; links found before it are kept. */
    var sourcesTimeoutSeconds: Int
        get() = string("sources_timeout", "60").toIntOrNull() ?: 60
        set(v) = put("sources_timeout", v)

    var autoUpdateExtensions: Boolean
        get() = string("auto_update_extensions", "true").toBoolean()
        set(v) = put("auto_update_extensions", v)


    /** Look for a newer release on GitHub once a day at startup. */
    var checkUpdates: Boolean
        get() = string("check_updates", "true") == "true"
        set(v) = put("check_updates", v)

    /** Text size across the app (issue #55): 0.85 small … 1.3 largest, on top of the phone's own font size. */
    var textScale: Float
        get() = string("text_scale", "1.0").toFloatOrNull() ?: 1f
        set(v) = put("text_scale", v.toString())

    /** Home: rotate the featured banner through the first catalog's top titles. */
    var heroSlider: Boolean
        get() = string("hero_slider", "true") == "true"
        set(v) = put("hero_slider", v)

    /** Hide thumbnails and descriptions of episodes not watched yet. */
    var antiSpoiler: Boolean
        get() = string("anti_spoiler", "false") == "true"
        set(v) = put("anti_spoiler", v)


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
    /** Font family: DEFAULT, SERIF, MONO, CONDENSED. */
    var subtitleFont: String
        get() = string("subtitle_font", "DEFAULT")
        set(v) = put("subtitle_font", v)
    var subtitleBold: Boolean
        get() = string("subtitle_bold", "false") == "true"
        set(v) = put("subtitle_bold", v)
    var subtitleItalic: Boolean
        get() = string("subtitle_italic", "false") == "true"
        set(v) = put("subtitle_italic", v)
    var subtitleOutlineColor: String
        get() = string("subtitle_outline_color", "#000000")
        set(v) = put("subtitle_outline_color", v)
    /** Edge around the letters: OUTLINE, SHADOW, BOTH, NONE. */
    var subtitleEdge: String
        get() = string("subtitle_edge", "OUTLINE")
        set(v) = put("subtitle_edge", v)
    var subtitleBackgroundColor: String
        get() = string("subtitle_bg_color", "#000000")
        set(v) = put("subtitle_bg_color", v)
    /** Background box opacity in percent (only with [subtitleBackground]). */
    var subtitleBackgroundOpacity: Int
        get() = string("subtitle_bg_opacity", "60").toIntOrNull()?.coerceIn(0, 100) ?: 60
        set(v) = put("subtitle_bg_opacity", v)
    /** Height above the bottom of the picture: 0 (bottom) … 3 (high). */
    var subtitleHeight: Int
        get() = string("subtitle_height", "0").toIntOrNull()?.coerceIn(0, 3) ?: 0
        set(v) = put("subtitle_height", v)
    /** Subtitle size in % of Normal (the player's −/+); before it existed, from the Tiny…Huge choice. */
    var subtitleScale: Int
        get() = string("subtitle_scale", "").toIntOrNull()?.coerceIn(io.github.sherazi5110.cloudstream.player.SubtitleStyle.SCALE_MIN, io.github.sherazi5110.cloudstream.player.SubtitleStyle.SCALE_MAX)
            ?: io.github.sherazi5110.cloudstream.player.SubtitleStyle.scaleOf(subtitleSize)
        set(v) = put("subtitle_scale", v)
    /** How far the subtitles sit above the bottom, in % of the picture's height (the player's −/+); before it existed, from Bottom…High. */
    var subtitleRaise: Int
        get() = string("subtitle_raise", "").toIntOrNull()?.coerceIn(io.github.sherazi5110.cloudstream.player.SubtitleStyle.RAISE_MIN, io.github.sherazi5110.cloudstream.player.SubtitleStyle.RAISE_MAX)
            ?: io.github.sherazi5110.cloudstream.player.SubtitleStyle.raiseOf(subtitleHeight)
        set(v) = put("subtitle_raise", v)
    /** Text alignment: CENTER, LEFT, RIGHT. */
    var subtitleAlign: String
        get() = string("subtitle_align", "CENTER")
        set(v) = put("subtitle_align", v)
    /** Removes [door knocks], (laughs), ♪ lyrics and SPEAKER: labels. */
    var subtitleNoCaptions: Boolean
        get() = string("subtitle_no_captions", "false") == "true"
        set(v) = put("subtitle_no_captions", v)
    /** Removes "Subtitles by…", "Downloaded from…" and website lines. */
    var subtitleNoAds: Boolean
        get() = string("subtitle_no_ads", "true") == "true"
        set(v) = put("subtitle_no_ads", v)
    /** Phones: shaking opens Report a glitch. */
    var shakeToReport: Boolean
        get() = string("shake_to_report", "true") == "true"
        set(v) = put("shake_to_report", v)
    var subtitleUppercase: Boolean
        get() = string("subtitle_upper", "false") == "true"
        set(v) = put("subtitle_upper", v)

    /** Player zoom mode, a [io.github.sherazi5110.cloudstream.player.Zoom] name. */
    var playerZoom: String
        get() = string("player_zoom", "FIT")
        set(v) = put("player_zoom", v)

    /** The player's rotation on phones and tablets: LANDSCAPE (either way round), PORTRAIT or AUTO (as the device is held). */
    var playerOrientation: String
        get() = string("player_orientation", "VIDEO")
        set(v) = put("player_orientation", v)

    /** The Telegram invite (14.0.6): "Don't show again" ticked or joined; else when it last showed (ms). */
    var telegramPromptDone: Boolean
        get() = string("telegram_prompt_done", "false") == "true"
        set(v) = put("telegram_prompt_done", v)
    var telegramPromptAt: Long
        get() = string("telegram_prompt_at", "0").toLongOrNull() ?: 0L
        set(v) = put("telegram_prompt_at", v)

    /** Downloads go to another app (a download manager) instead of Stream Goat's own downloader. */
    var externalDownloader: Boolean
        get() = string("external_downloader", "false") == "true"
        set(v) = put("external_downloader", v)

    /** When the weekly donation reminder last showed (ms); 0 = never (it waits a week from the first start). */
    var donatePromptAt: Long
        get() = string("donate_prompt_at", "0").toLongOrNull() ?: 0L
        set(v) = put("donate_prompt_at", v)

    /** Memory use: "" = Automatic (by the device's RAM), or SAVER / BALANCED / PERFORMANCE. Applies fully after a restart. */
    var memoryMode: String
        get() = string("memory_mode", "")
        set(v) { put("memory_mode", v); Memory.settingChanged() }

    /** Lower-resolution posters and pictures (null = automatic: on for old or low-memory devices). */
    var lowResImages: Boolean?
        get() = string("low_res_images", "").toBooleanStrictOrNull()
        set(v) = put("low_res_images", v?.toString() ?: "")

    /** How much storage the picture cache may use, in MB (0 = no cache on storage). Applies after a restart. */
    var imageCacheMb: Int
        get() = string("image_cache_mb", "250").toIntOrNull() ?: 250
        set(v) = put("image_cache_mb", v.toString())

    /** How far ahead the player loads, in seconds (HLS streams). More = fewer pauses on slow internet, more memory. */
    var bufferAheadSec: Int
        get() = string("buffer_ahead_s", "60").toIntOrNull()?.coerceIn(10, 600) ?: 60
        set(v) = put("buffer_ahead_s", v.toString())

    /** Most memory the player's download buffer may use, in MB (single-file videos). 0 = automatic. */
    var bufferMemoryMb: Int
        get() = string("buffer_memory_mb", "0").toIntOrNull()?.coerceIn(0, 1024) ?: 0
        set(v) = put("buffer_memory_mb", v.toString())

    /** How much to load before a video starts or resumes after a jump, in milliseconds. */
    var startBufferMs: Int
        get() = string("start_buffer_ms", "1500").toIntOrNull()?.coerceIn(300, 20_000) ?: 1500
        set(v) = put("start_buffer_ms", v.toString())


    /** The engine for one kind of source ([PlayerSource]): "EXO" or "VLC". */
    fun engineFor(kind: String): String = string("player_engine_$kind", when (kind) { "extension", "stremio" -> "EXO"; else -> "VLC" })
    fun setEngineFor(kind: String, engine: String) = put("player_engine_$kind", engine)

    /** Ask which engine to play with every time a video starts. */
    /** Live TV's country filter as last picked: null = never picked (your country), "ALL" = all countries. */
    /** Live TV on TVs and tablets: "list" (categories · channels · preview) or "cards". */
    var liveLayout: String
        get() = string("live_layout", "list")
        set(v) = put("live_layout", v)

    var liveCountry: String?
        get() = string("live_country", "").ifBlank { null }
        set(v) = put("live_country", v ?: "")
    /** Live TV's source as last picked ("All sources ▾"): null = all of them. Kept when playing a channel and coming back. */
    var liveSource: String?
        get() = string("live_source", "").ifBlank { null }
        set(v) = put("live_source", v ?: "")

    /** Settings → YouTube: the highest quality to start at on Wi-Fi and on mobile data (0 = automatic). */
    var ytQualityWifi: Int
        get() = string("yt_q_wifi", "0").toIntOrNull() ?: 0
        set(v) = put("yt_q_wifi", v.toString())
    var ytQualityData: Int
        get() = string("yt_q_data", "480").toIntOrNull() ?: 480
        set(v) = put("yt_q_data", v.toString())
    /** Captions on when a video has them. */
    var ytCaptions: Boolean
        get() = string("yt_captions", "false").toBoolean()
        set(v) = put("yt_captions", v.toString())
    /** The next video plays when one ends. */
    var ytAutoplay: Boolean
        get() = string("yt_autoplay", "true").toBoolean()
        set(v) = put("yt_autoplay", v.toString())
    var ytSpeed: Float
        get() = string("yt_speed", "1").toFloatOrNull() ?: 1f
        set(v) = put("yt_speed", v.toString())

    /** Whether the YouTube tab is shown (Settings → Appearance → Tabs). */
    var showYouTube: Boolean
        get() = string("show_youtube", "true").toBoolean()
        set(v) = put("show_youtube", v.toString())
    /** Settings → Appearance → Tabs: the Live TV and Music tabs (off hides them, like YouTube). */
    var showLiveTv: Boolean
        get() = string("show_livetv", "true").toBoolean()
        set(v) = put("show_livetv", v.toString())
    var showMusic: Boolean
        get() = string("show_music", "true").toBoolean()
        set(v) = put("show_music", v.toString())
    var showPodcasts: Boolean
        get() = string("show_podcasts", "true").toBoolean()
        set(v) = put("show_podcasts", v.toString())

    var showSports: Boolean
        get() = string("show_sports", "true").toBoolean()
        set(v) = put("show_sports", v.toString())

    var askEngine: Boolean
        get() = string("ask_engine", "false").toBoolean()
        set(v) = put("ask_engine", v.toString())

    /** Volume boost in percent (100 = normal, up to 200): for quiet streams and weak speakers. */
    var volumeBoost: Int
        get() = string("volume_boost", "100").toIntOrNull()?.coerceIn(100, 200) ?: 100
        set(v) = put("volume_boost", v.coerceIn(100, 200).toString())

    /** Send Dolby/DTS 5.1 and 7.1 sound as is to an AV receiver or soundbar (HDMI/optical passthrough). */
    /** ExoPlayer's FFmpeg video decoder: AUTO (when the device can't decode a video itself), ON (always), OFF. */
    var ffmpegVideo: String
        get() = string("ffmpeg_video", "AUTO")
        set(v) = put("ffmpeg_video", v)

    /** Anime-style subtitles (ASS/SSA) drawn by libass in ExoPlayer: AUTO (lighter on 4K and low-memory devices), ON, OFF. */
    var assSubtitles: String
        get() = string("ass_subtitles", "AUTO")
        set(v) = put("ass_subtitles", v)

    var passthrough: Boolean
        get() = string("audio_passthrough", "false").toBoolean()
        set(v) = put("audio_passthrough", v.toString())

    /** Even out loud and quiet sounds (libVLC's compressor): quieter explosions and music, clearer voices. */
    var levelAudio: Boolean
        get() = string("level_audio", "false").toBoolean()
        set(v) = put("level_audio", v.toString())

    /** How strongly loud and quiet sounds are evened out: 1 light, 2 medium, 3 strong. */
    var levelStrength: Int
        get() = string("level_strength", "2").toIntOrNull()?.coerceIn(1, 3) ?: 2
        set(v) = put("level_strength", v.coerceIn(1, 3).toString())

    /**
     * Show adult (NSFW) extensions and titles, like the Android app's setting. Off by default,
     * per profile, never in kids profiles.
     */
    var showNsfw: Boolean
        get() = string("show_nsfw", "false") == "true"
        set(v) { put("show_nsfw", v); ContentFilter.syncAdult() }

    /** "auto" (detect Android TV), "phone" or "tv": for TV boxes that report themselves wrongly. App-wide. */
    var layout: String
        get() = string("layout", "auto")
        set(v) = put("layout", v)

    /** Extensions pinned to the top of Home's extension picker (hold one to pin it), in pin order. */
    var pinnedProviders: List<String>
        get() = string("pinned_providers", "").split('\n').filter { it.isNotBlank() }
        set(v) = put("pinned_providers", v.joinToString("\n"))

    var lastHomeProvider: String?
        get() = string("last_home_provider", "").ifBlank { null }
        set(v) = put("last_home_provider", v ?: "")

    /** The extension file Home's provider comes from: loaded first at start, like the official app. */
    var homePluginFile: String?
        get() = string("home_plugin_file", "").ifBlank { null }
        set(v) = put("home_plugin_file", v ?: "")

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

    /** The short animated intro when the app opens. */
    var startupAnimation: Boolean
        get() = string("startup_animation", "true").toBoolean()
        set(v) = put("startup_animation", v)

    /** HDR video on HDR screens: AUTO (HDR sources), ON (always the HDR-capable surface), OFF. */
    var hdrOutput: String
        get() = string("hdr_output", "AUTO")
        set(v) = put("hdr_output", v)
}
