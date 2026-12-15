package com.lagradost.cloudstream3.linux

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Properties

/**
 * Developer logs for test builds (Windows, Mac, Linux): the last run's crash or freeze, this run's errors (every
 * 15 minutes and when the app closes) and glitch reports go to the developer's Sentry, so problems on every computer
 * can be looked at and fixed. Required in test builds; never in releases. Passwords, tokens, email addresses, the home
 * folder's name and the query part of web addresses are blanked first.
 */
object DevLog {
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

    private val config: Properties = Properties().apply {
        runCatching { DevLog::class.java.getResourceAsStream("/stream-goat-devlog.properties")?.use { load(it) } }
    }
    private val dsn = SentryEnvelope.parse(config.getProperty("dsn").orEmpty())
    val enabled: Boolean = config.getProperty("test") == "true" && dsn != null
    private val http by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build() }
    private val noticeFile get() = java.io.File(AppDirs.data, "devlog-notice")
    @Volatile private var sentLines = 0

    /** At start (after [Glitch.install]): the last run's crash or freeze, then this run's errors from time to time. */
    fun start() {
        if (!enabled) return
        Glitch.pending?.let { report ->
            val title = report.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
            val cause = report.lineSequence().firstOrNull { it.contains("Exception") || it.contains("Error") || it.contains("SIG") }?.trim().orEmpty()
            Thread({ send("$title${if (cause.isNotBlank()) ": $cause" else ""}", "fatal", listOf("crash", cause.take(120).ifBlank { title }),
                listOf(SentryEnvelope.Attachment("crash-report.txt", "text/plain", redact(report).toByteArray()))) }, "devlog").apply { isDaemon = true }.start()
        }
        Thread({ while (true) { Thread.sleep(15 * 60_000L); session() } }, "devlog-timer").apply { isDaemon = true }.start()
        Runtime.getRuntime().addShutdownHook(Thread { session() })
    }

    /** This run's log lines since the last time, when there was an error among them. */
    @Synchronized
    fun session() {
        if (!enabled) return
        val all = Logs.tail(4000)
        val start = all.indexOfLast { it.startsWith("---- cloudstream-linux started") }.coerceAtLeast(0)
        val run = all.drop(start)
        if (sentLines > run.size) sentLines = 0
        val fresh = run.drop(sentLines)
        sentLines = run.size
        val firstError = fresh.firstOrNull { (it.startsWith("E/") || it.contains("Exception")) && !isHarmless(it) } ?: return
        val log = fresh.takeLast(1500).joinToString("\n") { redact(it).take(600) }
        send("Errors in a session: ${redact(firstError).take(150)}", "error", listOf("session", firstError.substringBefore(':').take(80)),
            listOf(SentryEnvelope.Attachment("log.txt", "text/plain", log.toByteArray()),
                SentryEnvelope.Attachment("steps.txt", "text/plain", Glitch.steps().joinToString("\n") { redact(it) }.toByteArray())))
    }

    /** A glitch reported with the bug button: also to Sentry, with its screenshot when one was kept. */
    fun glitch(what: String, report: String, screenshot: java.io.File?) {
        if (!enabled) return
        val shot = screenshot?.takeIf { it.isFile && it.length() < 6_000_000 }?.let { SentryEnvelope.Attachment("screenshot.png", "image/png", it.readBytes()) }
        Thread({ send("Glitch: ${redact(what).take(150)}", "warning", null,
            listOfNotNull(SentryEnvelope.Attachment("report.txt", "text/plain", redact("$what\n\n$report").toByteArray()), shot)) }, "devlog").apply { isDaemon = true }.start()
    }

    /** Shown once per computer in a test build. */
    fun noticeShown(): Boolean = noticeFile.isFile.also { if (!it) runCatching { noticeFile.parentFile?.mkdirs(); noticeFile.writeText("shown") } }

    private fun send(message: String, level: String, fingerprint: List<String>?, attachments: List<SentryEnvelope.Attachment>) {
        val d = dsn ?: return
        runCatching {
            val version = com.lagradost.cloudstream3.linux.ui.AppInfo.VERSION
            val build = runCatching { DevLog::class.java.getResourceAsStream("/stream-goat-build.properties")?.use { s -> Properties().apply { load(s) }.getProperty("build") } }.getOrNull().orEmpty()
            val tags = mapOf("app_platform" to Os.name.lowercase(), "app_version" to version, "build" to build,
                "os" to "${Os.name} ${System.getProperty("os.version")}", "arch" to System.getProperty("os.arch").orEmpty(), "java" to System.getProperty("java.version").orEmpty())
            val event = SentryEnvelope.event(SentryEnvelope.newId(), message, level, "streamgoat@$version", "test-build", tags,
                mapOf("header" to Glitch.header()), fingerprint)
            val req = HttpRequest.newBuilder(URI(d.endpoint)).timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/x-sentry-envelope")
                .header("X-Sentry-Auth", SentryEnvelope.authHeader(d, "streamgoat-desktop/$version"))
                .POST(HttpRequest.BodyPublishers.ofByteArray(SentryEnvelope.envelope(d, event, attachments))).build()
            http.send(req, HttpResponse.BodyHandlers.discarding())
        }.onFailure { System.err.println("W/DevLog: couldn't send: ${it.message}") }
    }

    internal fun redact(text: String): String =
        Glitch.redact(text).replace(Regex("""(https?://[^\s?#"']+)\?[^\s"']*"""), "$1?…")
}
