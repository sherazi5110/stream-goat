package io.github.sherazi5110.cloudstream

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Looper
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * When Stream Goat closes because of an error, the next start shows what happened (and what was playing), with
 * Copy and Share, so it can be reported. An extension's own background thread failing doesn't close the app: that
 * extension's work stops and a message says so.
 */
object CrashReport {
    private const val TAG = "CrashReport"
    private val prefs get() = App.context.getSharedPreferences("crash", Context.MODE_PRIVATE)
    private val file get() = File(App.context.filesDir, "crash-report.txt")

    /** A report waiting to be shown (from the last run), or null. */
    @Volatile var pending: String? = null

    fun install() {
        pending = readPending()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val main = thread === Looper.getMainLooper().thread
            // On the main thread only an extension's coroutine error is let go: it arrives here from the coroutine
            // (the screen's loop keeps running), e.g. SimpCity showing a login window after its screen closed.
            val fromCoroutine = main && Thread.currentThread().stackTrace.any { it.className.startsWith("kotlinx.coroutines.") }
            val extension = runCatching { if (!main || fromCoroutine) extensionOf(error) ?: addedCodeOf(error) else null }.getOrNull()
            // The network's own threads: a request that fails inside the phone's TLS library (a TV out of memory for a
            // secure connection, #112) has already been reported to its caller as failed; only that request is lost.
            if (!main && thread.name.startsWith("OkHttp") && generateSequence(error) { it.cause }.any { it is javax.net.ssl.SSLException || it is OutOfMemoryError }) {
                Log.e(TAG, "A network request failed in ${thread.name}; the app keeps running", error)
                return@setDefaultUncaughtExceptionHandler
            }
            // Android's own clean-up watchdog: on a TV short of memory (or just woken) tidying one object took over 10 s.
            // Nothing in the app failed, and what's playing carries on.
            if (thread.name == "FinalizerWatchdogDaemon" && error is java.util.concurrent.TimeoutException) {
                Log.e(TAG, "Android's clean-up was slow; the app keeps running", error)
                return@setDefaultUncaughtExceptionHandler
            }
            if (extension != null) {
                Log.e(TAG, "$extension failed in a background thread (${thread.name}); the app keeps running", error)
                runCatching { App.toast("$extension had an error and stopped: ${error.message ?: error.javaClass.simpleName}") }
                return@setDefaultUncaughtExceptionHandler
            }
            runCatching { file.writeText(report("Stream Goat closed because of an error", thread, error) +
                PlaybackTrace.tail(30).takeIf { it.isNotBlank() }?.let { "\n\nPlayback (latest):\n$it" }.orEmpty()) }
            previous?.uncaughtException(thread, error)
        }
    }

    /**
     * The screen's thread, kept running through an error that isn't the app's own and leaves nothing broken: VLC's
     * layout sums dividing by a stream's zero size, and an extension's code run from a screen event (NordicBytes
     * looking for the official app's player). Any other error closes the app with a report, as before.
     */
    fun guardMainThread() {
        if (Build.FINGERPRINT == "robolectric") return
        android.os.Handler(Looper.getMainLooper()).post {
            while (true) {
                try { Looper.loop() } catch (e: Throwable) {
                    val what = survivable(e) ?: throw e
                    Log.e(TAG, "$what failed on the main thread; the app keeps running", e)
                    GlitchReport.step("Error kept from closing the app: $what: ${e.javaClass.simpleName}")
                    lastToast.let { if (System.currentTimeMillis() - it > 10_000) {
                        lastToast = System.currentTimeMillis()
                        runCatching { App.toast("$what had an error: ${e.message?.take(80) ?: e.javaClass.simpleName}") }
                    } }
                }
            }
        }
    }

    @Volatile private var lastToast = 0L

    /**
     * Open files and connections, counted every 30 s. Android closes an app with over 1024 open in some native code
     * ("FD_SET: file descriptor 1470 >= FD_SETSIZE 1024"): past 800, what they are is kept for the next crash report,
     * to find what leaks them.
     */
    fun watchOpenFiles() {
        if (Build.FINGERPRINT == "robolectric") return
        prefs.edit().remove("openFiles").apply()
        Thread({
            var worst = 0
            while (true) {
                runCatching {
                    val fds = File("/proc/self/fd").listFiles().orEmpty()
                    if (fds.size > 800 && fds.size > worst + 50) {
                        worst = fds.size
                        val kinds = fds.mapNotNull { f -> runCatching { android.system.Os.readlink(f.path) }.getOrNull() }
                            .groupingBy { openFileKind(it) }.eachCount().entries.sortedByDescending { it.value }
                        val playing = prefs.getString("playing", null)
                        prefs.edit().putString("openFiles", "${fds.size} open at ${date(System.currentTimeMillis())}: " +
                            kinds.joinToString(", ") { "${it.value} ${it.key}" } + (playing?.let { "; playing $it" } ?: "")).apply()
                    }
                }
                Thread.sleep(30_000)
            }
        }, "open-files").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    /** "socket", "pipe", "dmabuf (video)", or the folder of a file. */
    internal fun openFileKind(target: String): String = when {
        target.startsWith("socket:") -> "socket"
        target.startsWith("pipe:") -> "pipe"
        target.startsWith("anon_inode:") -> target.removePrefix("anon_inode:").trim('[', ']')
        target.startsWith("/dmabuf") || target.contains("dmabuf") -> "dmabuf (video)"
        target.startsWith("/dev/") -> target
        else -> target.substringBeforeLast('/').split('/').take(5).joinToString("/")
    }

    /** Whose error [e] is, when the app can carry on after it; null when it can't. */
    internal fun survivable(e: Throwable): String? {
        val frames = e.stackTrace
        if (frames.take(3).any { it.className.startsWith("org.videolan.libvlc.VideoHelper") }) return "VLC"
        // An audio device came or went (headphones, HDMI, Bluetooth) just after a VLC player was let go: libVLC's own
        // callback then finds its player gone ("can't get VLCObject instance"). Nothing is playing in it any more.
        if (e is IllegalStateException && frames.take(4).any { it.className == "org.videolan.libvlc.MediaPlayer" && it.methodName.contains("AudioOutputDevice") }) return "VLC"
        // Starting a screen that then failed can't be carried on from.
        if (frames.any { it.methodName == "performLaunchActivity" || it.methodName == "handleLaunchActivity" }) return null
        if (e is OutOfMemoryError || e is StackOverflowError) return null
        return runCatching { extensionOf(e) }.getOrNull()
    }

    /** What is playing, kept on disk so a crash of the video engine itself (no Java error) can still say it. */
    /**
     * GitHub's "new issue" page with the report filled in (the person reviews it and presses Submit; nothing is sent
     * by the app itself, so no GitHub key ships in it). [maxReport] keeps the link short enough for a QR code on TVs.
     */
    fun issueUrl(report: String?, maxReport: Int = 5500): String {
        val title = report?.lineSequence()?.firstOrNull()?.take(80) ?: "Problem report"
        val body = buildString {
            appendLine("**What happened** (what you were doing):")
            appendLine()
            appendLine()
            appendLine("**Report from the app**")
            appendLine("```")
            appendLine(report?.take(maxReport) ?: header())
            appendLine("```")
        }
        fun enc(v: String) = java.net.URLEncoder.encode(v, "UTF-8")
        return "https://github.com/sherazi5110/stream-goat/issues/new?title=${enc(title)}&body=${enc(body)}"
    }

    fun playing(what: String?, url: String? = null, engine: String? = null) {
        prefs.edit().apply {
            if (what == null) { remove("playing"); remove("playingUrl"); remove("playingEngine") }
            else { putString("playing", what); putString("playingUrl", url); putString("playingEngine", engine) }
        }.apply()
    }

    /**
     * The engine that crashed the app (inside its native code) on this source last time, if it did: the player
     * then opens that source with another engine instead of crashing again.
     */
    /** VLC closed the app on an HLS stream in the last 7 days. */
    fun vlcHlsCrashed(): Boolean = System.currentTimeMillis() - prefs.getLong("vlcHlsCrashAt", 0L) < 7 * 24 * 3600_000L

    fun crashedEngine(url: String): String? = prefs.getString("nativeCrashUrl", null)?.takeIf { it == url }?.let { prefs.getString("nativeCrashEngine", null) }

    fun dismiss() {
        pending = null
        file.delete()
    }

    private fun readPending(): String? {
        val java = file.takeIf { it.exists() }?.readText()
        val native = if (java == null) nativeExit() else null
        val playing = prefs.getString("playing", null)
        // A native crash while playing: remember the source and its engine, so it isn't played with that engine again.
        if (native != null && playing != null && native.contains("native code")) {
            prefs.edit().putString("nativeCrashUrl", prefs.getString("playingUrl", null)).putString("nativeCrashEngine", prefs.getString("playingEngine", null)).apply()
            // VLC's HLS reader stops the whole app on some streams' timestamps (an internal check, "FakeESOut …
            // ts >= VLC_TICK_INVALID"). Extension links change every time, so the link alone isn't recognised again:
            // HLS from extensions plays with ExoPlayer for a week ([vlcHlsCrashed]).
            if (prefs.getString("playingEngine", null) == "VLC" && ("[M3U8]" in playing || ".m3u8" in prefs.getString("playingUrl", null).orEmpty() ||
                    "adaptive::" in native))
                prefs.edit().putLong("vlcHlsCrashAt", System.currentTimeMillis()).apply()
        }
        prefs.edit().remove("playing").remove("playingUrl").remove("playingEngine").apply()
        return java ?: native?.let { it + (playing?.let { p -> "\nWas playing: $p\n" } ?: "") }
    }

    /** Android 11+: the system remembers why the app's last run ended, including crashes inside native code. */
    private fun nativeExit(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            val am = App.context.getSystemService(ActivityManager::class.java) ?: return null
            val last = am.getHistoricalProcessExitReasons(App.context.packageName, 0, 1).firstOrNull() ?: return null
            val seen = prefs.getLong("seenExit", 0)
            prefs.edit().putLong("seenExit", last.timestamp).apply()
            if (last.timestamp <= seen) return null
            val reason = when (last.reason) {
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "a crash inside native code (video engine or graphics)"
                ApplicationExitInfo.REASON_CRASH -> "an error"
                ApplicationExitInfo.REASON_ANR -> "not responding"
                // Android closing the app in the background to free memory is normal, not a fault: only report it
                // when it happened while the app was on screen.
                ApplicationExitInfo.REASON_LOW_MEMORY ->
                    if (last.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) "low memory (while on screen)" else return null
                else -> return null
            }
            buildString {
                appendLine("Stream Goat closed because of $reason")
                appendLine(header())
                appendLine("Exit: ${last.description ?: "-"} (reason ${last.reason}, status ${last.status})")
                appendLine("When: ${date(last.timestamp)}")
                // What the screen was waiting for: the main thread's stack from Android's report.
                if (last.reason == ApplicationExitInfo.REASON_ANR) mainThreadStack(last)?.let { appendLine(); appendLine(it) }
                // Which library crashed: the readable lines of Android's tombstone (abort message, libraries, functions).
                if (last.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) nativeStack(last)?.let { appendLine(); appendLine(it) }
                if (last.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) prefs.getString("openFiles", null)?.let { appendLine(); appendLine("Open files: $it") }
            }
        }.getOrNull()
    }

    /**
     * The "main" thread of an ANR trace (Android 11+): its first line, then its Java frames ("at …", "- waiting…")
     * before the native ones. Reports cut short for a TV's QR code kept only the thread's details and native frames
     * (#162), which don't say what the app was doing.
     */
    private fun mainThreadStack(info: ApplicationExitInfo): String? = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val text = info.traceInputStream?.use { it.readBytes().decodeToString() } ?: return null
        val start = text.indexOf("\n\"main\"").takeIf { it >= 0 } ?: return null
        val end = text.indexOf("\n\n", start + 1).takeIf { it > 0 } ?: text.length
        val lines = text.substring(start + 1, end).lines()
        val java = lines.filter { it.trimStart().let { l -> l.startsWith("at ") || l.startsWith("- ") } }
        val native = lines.filter { it.trimStart().startsWith("native:") }
        (listOf(lines.first()) + java.take(40) + native.take(8)).joinToString("\n")
    }.getOrNull()

    /**
     * A native crash's tombstone (Android 12+ gives it as protobuf): its readable strings in order, which are the
     * abort message, the crashing thread and its frames' libraries and functions. Build ids and short register
     * names are left out.
     */
    private fun nativeStack(info: ApplicationExitInfo): String? = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val bytes = info.traceInputStream?.use { it.readBytes() } ?: return null
        tombstoneLines(bytes).takeIf { it.isNotEmpty() }?.joinToString("\n", prefix = "Native details:\n")
    }.getOrNull()

    /** The text fields of a protobuf message, in order, found by walking it (a field that isn't text is tried as a message). */
    internal fun tombstoneLines(bytes: ByteArray, max: Int = 60): List<String> {
        val out = LinkedHashSet<String>()
        fun varint(at: IntArray, end: Int): Long? {
            var v = 0L; var shift = 0
            while (at[0] < end && shift < 64) {
                val b = bytes[at[0]++].toInt() and 0xff
                v = v or ((b and 0x7f).toLong() shl shift)
                if (b < 0x80) return v
                shift += 7
            }
            return null
        }
        // False when [from, end) isn't a well-formed message.
        fun walk(from: Int, end: Int, depth: Int): Boolean {
            val at = intArrayOf(from)
            val found = mutableListOf<IntRange>()
            while (at[0] < end) {
                val key = varint(at, end) ?: return false
                if (key shr 3 == 0L) return false
                when ((key and 7).toInt()) {
                    0 -> varint(at, end) ?: return false
                    1 -> at[0] += 8
                    5 -> at[0] += 4
                    2 -> {
                        val len = varint(at, end) ?: return false
                        if (len < 0 || at[0] + len > end) return false
                        found += at[0] until (at[0] + len).toInt()
                        at[0] += len.toInt()
                    }
                    else -> return false
                }
                if (at[0] > end) return false
            }
            for (r in found) {
                if (out.size >= max) break
                val text = r.all { val c = bytes[it].toInt() and 0xff; c in 0x20..0x7e || c == 0x0a || c == 0x09 }
                if (text && r.count() > 0) {
                    val t = String(bytes, r.first, r.count()).trim()
                    if (t.length >= 4 && !t.matches(Regex("[0-9a-fA-F]{16,}"))) out += t
                } else if (depth < 8 && r.count() > 1) walk(r.first, r.last + 1, depth + 1)
            }
            return true
        }
        walk(0, bytes.size, 0)
        return out.toList()
    }

    internal fun header(): String {
        val version = runCatching { App.context.packageManager.getPackageInfo(App.context.packageName, 0).versionName }.getOrNull()
        return "Stream Goat $version on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.SUPPORTED_ABIS.firstOrNull()}"
    }

    private fun date(ms: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))

    private fun report(title: String, thread: Thread, error: Throwable): String = buildString {
        appendLine(title)
        appendLine(header())
        appendLine("When: ${date(System.currentTimeMillis())}")
        prefs.getString("playing", null)?.let { appendLine("Was playing: $it") }
        appendLine("Thread: ${thread.name}")
        appendLine()
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        append(trace.take(16_000))
    }

    /**
     * The extension whose code is in [error]'s stack, if any: a class there was defined by an extension's class
     * loader. Only then is a background failure kept from closing the app.
     */
    /**
     * Code an extension added to the app's own class loader (AniyomiCompat puts its APK there) can't be told apart by
     * its loader; a native library it then can't find names the extension's folder in the app's files: that's it.
     */
    internal fun addedCodeOf(error: Throwable): String? {
        val files = runCatching { App.context.filesDir.absolutePath }.getOrNull() ?: return null
        val link = generateSequence(error) { it.cause }.take(8).firstOrNull { it is UnsatisfiedLinkError } ?: return null
        val message = link.message ?: return null
        if (!message.contains("$files/")) return null
        return Regex(Regex.escape(files) + "/([^/\\s\"]+)/").find(message)?.groupValues?.get(1) ?: "An extension"
    }

    private fun extensionOf(error: Throwable): String? {
        val names = generateSequence(error) { it.cause }.take(8)
            .flatMap { it.stackTrace.asSequence() }.map { it.className }.distinct().take(200).toList()
        for (plugin in PluginManager.loaded.values) {
            val loader = plugin.loader
            for (name in names) {
                if (name.startsWith("java.") || name.startsWith("android.") || name.startsWith("kotlin")) continue
                val cls = runCatching { Class.forName(name, false, loader) }.getOrNull() ?: continue
                if (cls.classLoader === loader) return plugin.data.name ?: plugin.data.internalName
            }
        }
        return null
    }
}
