package io.github.sherazi5110.cloudstream

import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Developer logs for test builds: crashes and "not responding" closes (from the last run), this run's errors (when the
 * app is put away) and glitch reports go to the developer's Sentry, so problems on every device can be looked at and
 * fixed. Required in test builds (testing is what they're for); never in releases. Passwords, tokens, email addresses
 * and the addresses' query parts are blanked first; nothing about what you watch is sent beyond the log lines.
 */
object DevLog {
    val enabled: Boolean get() = BuildConfig.TEST_BUILD && BuildConfig.SENTRY_DSN.isNotBlank()
    private val dsn by lazy { SentryEnvelope.parse(BuildConfig.SENTRY_DSN) }
    private val prefs get() = App.context.getSharedPreferences("devlog", 0)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var lastSession = 0L
    private val started = System.currentTimeMillis()

    /** At start: the last run's crash or freeze, once. */
    fun start() {
        if (!enabled) return
        val report = CrashReport.pending ?: return
        val key = report.hashCode().toString()
        if (prefs.getString("sentCrash", null) == key) return
        prefs.edit().putString("sentCrash", key).apply()
        val title = report.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val cause = report.lineSequence().firstOrNull { it.contains("Exception") || it.contains("Error:") || it.startsWith("Exit:") }?.trim().orEmpty()
        send("$title: $cause".trim(), "fatal", listOf("crash", cause.substringBefore(':').ifBlank { title }),
            listOf(SentryEnvelope.Attachment("crash-report.txt", "text/plain", redact(report).toByteArray())))
    }

    /**
     * Log lines that look like errors but aren't problems (Sentry issues showed them): requests cancelled on purpose
     * when a page closes, a stream a server refused (the next source is tried), YouTube's engine while signed out,
     * Android after an update over the running app, and system dialogs' own messages.
     */
    private val harmless = Regex(listOf(
        "Canceled", "CancellationException", "StandaloneCoroutine was cancelled", "Access token is null",
        "Unable to resolve path '/data/app/", "superDismiss", "reCalcLayout", "OvfBaseDialog", "libvlc", "/VLC",
        "ImeTracker", "unspecified game",
    ).joinToString("|") { Regex.escape(it) })
    internal fun isHarmless(line: String) = harmless.containsMatchIn(line)

    /**
     * The app's own log tags. A session is reported only for an error from one of them, from the app's code (its
     * package in a stack trace) or a crash: Sentry filled with the phone's own messages (vibrator, graphics drivers,
     * the keyboard, WebView's start-up, TV firmware), extensions' logging and ExoPlayer's errors the player already
     * handles by trying the next engine or source, none of which the app can fix.
     */
    private val appTags = setOf("StreamGoat", "player", "music", "wetrakr", "trackers", "plugins", "livetv", "yt", "site", "repos",
        "remux", "downloads", "vlc", "update", "translate", "stremio", "metadata", "logos", "dns", "cookies", "StreamProxy",
        "MainActivity", "CrashReport", "DevLog", "AndroidRuntime")
    internal fun isAppError(line: String): Boolean {
        if (!Regex(""" [EF]/""").containsMatchIn(line) || isHarmless(line)) return false
        val tag = Regex(""" [EF]/([^(:]+)""").find(line)?.groupValues?.get(1)?.trim().orEmpty()
        return tag in appTags || "io.github.sherazi5110" in line || "FATAL EXCEPTION" in line
    }

    /** The app was put away: this run's warnings and errors since the last time, when there was an error. */
    fun session() {
        if (!enabled) return
        val now = System.currentTimeMillis()
        if (now - lastSession < 10 * 60_000L) return
        val since = if (lastSession == 0L) started else lastSession
        lastSession = now
        scope.launch {
            val lines = runCatching {
                val t = java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.US).format(java.util.Date(since))
                val p = ProcessBuilder("logcat", "-d", "-v", "time", "-T", t, "--pid=${android.os.Process.myPid()}", "*:W").redirectErrorStream(true).start()
                // Only the last lines are sent: keep just those while reading (a long session's log is big).
                val keep = ArrayDeque<String>()
                p.inputStream.bufferedReader().useLines { all -> all.forEach { l -> keep.addLast(l.take(600)); if (keep.size > 2000) keep.removeFirst() } }
                p.waitFor(); keep.toList()
            }.getOrDefault(emptyList()).filter { it.isNotBlank() && !it.startsWith("-----") }
            val firstError = lines.firstOrNull { isAppError(it) } ?: return@launch
            val tag = Regex(""" [EF]/([^(:]+)""").find(firstError)?.groupValues?.get(1)?.trim().orEmpty()
            val log = lines.takeLast(1500).joinToString("\n") { redact(it).take(600) }
            val steps = GlitchReport.steps().joinToString("\n") { redact(it) }
            sendNow("Errors in a session: ${redact(firstError.substringAfter("): ").take(150))}", "error", listOf("session", tag),
                listOf(SentryEnvelope.Attachment("log.txt", "text/plain", log.toByteArray()),
                    SentryEnvelope.Attachment("steps.txt", "text/plain", steps.toByteArray()),
                    SentryEnvelope.Attachment("playback.txt", "text/plain", PlaybackTrace.tail().toByteArray())))
        }
    }

    /** A glitch reported with the bug button: also to Sentry, with its screenshot. */
    fun glitch(what: String, report: String, screenshot: android.graphics.Bitmap?) {
        if (!enabled) return
        val shot = screenshot?.let { b -> runCatching {
            val out = java.io.ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out)
            SentryEnvelope.Attachment("screenshot.jpg", "image/jpeg", out.toByteArray())
        }.getOrNull() }
        send("Glitch: ${redact(what).take(150)}", "warning", null,
            listOfNotNull(SentryEnvelope.Attachment("report.txt", "text/plain", redact("$what\n\n$report").toByteArray()), shot,
                SentryEnvelope.Attachment("playback.txt", "text/plain", PlaybackTrace.tail().toByteArray())))
    }

    private fun send(message: String, level: String, fingerprint: List<String>?, attachments: List<SentryEnvelope.Attachment>) =
        scope.launch { sendNow(message, level, fingerprint, attachments) }

    private fun sendNow(message: String, level: String, fingerprint: List<String>?, attachments: List<SentryEnvelope.Attachment>) {
        val d = dsn ?: return
        runCatching {
            val version = runCatching { App.context.packageManager.getPackageInfo(App.context.packageName, 0).versionName }.getOrNull().orEmpty()
            val tags = mapOf("app_platform" to if (App.isTv) "android-tv" else "android", "app_version" to version, "build" to BuildConfig.BUILD_ID,
                "device" to "${Build.MANUFACTURER} ${Build.MODEL}", "android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                "abi" to (Build.SUPPORTED_ABIS.firstOrNull() ?: "?"))
            val event = SentryEnvelope.event(SentryEnvelope.newId(), message, level, "streamgoat@$version", "test-build", tags,
                mapOf("header" to CrashReport.header()), fingerprint)
            val body = SentryEnvelope.envelope(d, event, attachments)
            val req = Request.Builder().url(d.endpoint).header("X-Sentry-Auth", SentryEnvelope.authHeader(d, "streamgoat-android/$version"))
                .post(body.toRequestBody("application/x-sentry-envelope".toMediaType())).build()
            com.lagradost.cloudstream3.app.baseClient.newCall(req).execute().close()
        }.onFailure { android.util.Log.w("DevLog", "couldn't send: ${it.message}") }
    }

    /** As glitch reports, plus the query part of web addresses (where streaming sites put their keys). */
    internal fun redact(text: String): String =
        GlitchReport.redact(text).replace(Regex("""(https?://[^\s?#"']+)\?[^\s"']*"""), "$1?…")

    /** Shown once in a test build: what's sent and why. */
    fun noticeShown(): Boolean = prefs.getBoolean("notice", false).also { if (!it) prefs.edit().putBoolean("notice", true).apply() }
}
