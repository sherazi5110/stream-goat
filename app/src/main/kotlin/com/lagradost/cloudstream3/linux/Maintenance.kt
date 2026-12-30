package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Site addresses: streaming sites often move to a new domain before their extension is
 * updated. Overriding an extension's mainUrl lets it keep working meanwhile, like the
 * "clone site" option in the Android app.
 */
object SiteOverrides {
    private val prefs get() = Platform.context.getSharedPreferences("site_overrides", 0)
    /**
     * Each loaded extension's own address, remembered before any override is applied. Kept per
     * instance, so an updated (reloaded) extension's new address is picked up.
     */
    private val originals = java.util.Collections.synchronizedMap(java.util.WeakHashMap<MainAPI, String>())

    fun original(api: MainAPI): String = originals.getOrPut(api) { api.mainUrl }

    fun get(api: MainAPI): String? = prefs.getString(api.name, null)?.takeIf { it.isNotBlank() }

    fun set(api: MainAPI, url: String?) {
        original(api)
        val clean = url?.trim()?.trimEnd('/')?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        prefs.edit().putString(api.name, clean ?: "").apply()
        apply(api)
    }

    /** Applies the saved address (or restores the original) to a loaded extension. */
    fun apply(api: MainAPI) {
        val base = original(api)
        val wanted = get(api) ?: base
        if (api.mainUrl != wanted) runCatching { api.mainUrl = wanted }
    }
}

/**
 * Updates from the project's GitHub releases (or its "test-build" pre-release, with Test builds on).
 *
 * When only Stream Goat's own code changed, the GitHub builds attach a signed patch for each system
 * (streamgoat-update-<windows|mac|linux>.zip, a few MB): it's downloaded, checked and installed into the data
 * folder, and used from the next start (see Boot.java). Otherwise the full installer is offered, as before.
 */
object Updates {
    const val REPO = "sherazi5110/stream-goat"
    const val RELEASES = "https://github.com/$REPO/releases/latest"
    const val TEST_BUILDS = "https://github.com/$REPO/releases/tag/test-build"

    /**
     * A newer version. [patch]: the small update (only Stream Goat's own code), installed from inside the app;
     * [installer]: the whole app, downloaded and opened from here when the small one doesn't fit.
     */
    data class Release(val version: String, val url: String, val build: String? = null, val patch: Patch? = null, val installer: Installer? = null)
    class Patch(val url: String, val size: Long, val props: java.util.Properties)
    class Installer(val name: String, val url: String, val size: Long, val sha256: String?)

    /** The version installed from here that waits for a restart. */
    @Volatile var ready: String? = null
        private set

    /** This build (the GitHub builds set it; "dev" for local builds). */
    val build: String by lazy {
        runCatching {
            java.util.Properties().apply { Updates::class.java.getResourceAsStream("/stream-goat-build.properties")!!.use { load(it) } }
                .getProperty("build")
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "dev"
    }

    // Intel Macs have their own build (its JavaFX and VLC differ), so their own small updates too.
    private val osKey get() = when {
        Os.isWindows -> "windows"
        Os.isMac -> if (System.getProperty("os.arch").orEmpty().let { it == "x86_64" || it == "amd64" }) "mac-intel" else "mac"
        else -> "linux"
    }

    /** The newest version if it's newer than [current] (with Test builds: a different, not older, test build). */
    suspend fun check(current: String): Release? = withContext(Dispatchers.IO) {
        val test = Settings.testBuilds
        val json = JSONObject(app.get("https://api.github.com/repos/$REPO/releases/" + if (test) "tags/test-build" else "latest", timeout = 15).text)
        val assets = json.optJSONArray("assets") ?: org.json.JSONArray()
        fun asset(name: String) = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name") == name }
        val props = asset("streamgoat-update-$osKey.properties")?.let { a ->
            runCatching { java.util.Properties().apply { load(java.io.StringReader(app.get(a.optString("browser_download_url"), timeout = 15).text)) } }.getOrNull()
        }
        val page = json.optString("html_url", if (test) TEST_BUILDS else RELEASES)
        val release = if (test) {
            val p = props ?: return@withContext null
            val version = p.getProperty("version").orEmpty()
            if (p.getProperty("build") == build || newer(current, version)) return@withContext null
            Release(version, page, p.getProperty("build"))
        } else {
            val tag = json.optString("tag_name").takeIf { it.isNotBlank() } ?: return@withContext null
            // Already this very build, whatever the release is called (V14.0.5's files said 14.0.4 inside: it was
            // offered again and again, and its small update never matched).
            if (!newer(tag, current) || props != null && props.getProperty("build") == build) return@withContext null
            Release(tag.trimStart('v', 'V'), page, props?.getProperty("build"))
        }
        val zip = asset("streamgoat-update-$osKey.zip")
        val patch = if (props != null && zip != null && patchFits(props)) Patch(zip.optString("browser_download_url"), zip.optLong("size"), props) else null
        val names = (0 until assets.length()).map { assets.getJSONObject(it).optString("name") }
        val installer = installerFor(names, osKey, installedAt)?.let { asset(it) }?.let { a ->
            Installer(a.optString("name"), a.optString("browser_download_url"), a.optLong("size"), a.optString("digest").removePrefix("sha256:").takeIf { it.length == 64 })
        }
        release.copy(patch = patch, installer = installer)
    }

    /** Where this copy is installed (null: started from a development build). */
    private val installedAt: String? get() = System.getProperty("jpackage.app-path") ?: com.lagradost.cloudstream3.linux.Boot.installedAppJar()?.path

    /**
     * The installer among a release's files that replaces the copy at [path]: the .msi, the .dmg for this Mac's
     * processor or the .deb. Null for copies no installer replaces (the portable Windows folder, Flatpak, the .tar).
     */
    internal fun installerFor(names: List<String>, os: String, path: String?): String? {
        val at = path?.replace('\\', '/') ?: return null
        return when (os) {
            "windows" -> if (at.contains("/AppData/Local/", true) || at.contains("/Program Files", true)) names.firstOrNull { it.endsWith(".msi") } else null
            "mac" -> names.firstOrNull { it.endsWith(".dmg") && "arm64" in it }
            "mac-intel" -> names.firstOrNull { it.endsWith(".dmg") && "intel" in it }
            else -> if (at.startsWith("/opt/") || at.startsWith("/usr/")) names.firstOrNull { it.endsWith("_amd64.deb") } else null
        }
    }

    /** A patch fits when every other jar it needs is exactly the one installed (only Stream Goat's own code changed). */
    private fun patchFits(props: java.util.Properties): Boolean {
        if (!com.lagradost.cloudstream3.linux.Boot.canVerify() || com.lagradost.cloudstream3.linux.Boot.installedAppJar() == null) return false
        val needed = props.stringPropertyNames().filter { it.startsWith("requires.") }.associate { it.removePrefix("requires.") to props.getProperty(it) }
        val installed = installedJars.filterKeys { it !in ours }
        return needed.isNotEmpty() && needed.keys == installed.keys && needed.all { (name, sha) -> installedJars[name].equals(sha, true) }
    }

    private val ours = setOf("app.jar", "cs-library-jvm.jar", "android-shim.jar")
    private val installedJars: Map<String, String> by lazy {
        System.getProperty("java.class.path").orEmpty().split(java.io.File.pathSeparator).map { java.io.File(it) }
            .filter { it.isFile && it.name.endsWith(".jar") && it.name !in ours }
            .associate { it.name to com.lagradost.cloudstream3.linux.Boot.sha256(it) }
    }

    /** Downloads [url] into [file]; [progress] gets 0..1. */
    private fun download(url: String, file: java.io.File, size: Long, progress: (Double) -> Unit) {
        val request = okhttp3.Request.Builder().url(url).build()
        app.baseClient.newCall(request).execute().use { r ->
            if (!r.isSuccessful) error("download failed (${r.code})")
            val total = r.body.contentLength().takeIf { it > 0 } ?: size
            file.outputStream().use { out ->
                val input = r.body.byteStream()
                val buf = ByteArray(1 shl 16)
                var done = 0L
                var told = 0L
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    if (total > 0 && done - told > total / 100) { told = done; progress((done.toDouble() / total).coerceAtMost(1.0)) }
                }
            }
        }
    }

    /** Downloads, checks and installs [patch]; it's used from the next start. */
    suspend fun install(patch: Patch, progress: (Double) -> Unit) = withContext(Dispatchers.IO) {
        val data = AppDirs.data
        val zip = java.io.File(data, "update-download.zip")
        val staged = java.io.File(data, "update.new")
        staged.deleteRecursively()
        try {
            download(patch.url, zip, patch.size, progress)
            staged.mkdirs()
            java.util.zip.ZipFile(zip).use { z ->
                for (e in z.entries()) {
                    val name = e.name
                    if (e.isDirectory || '/' in name || '\\' in name || name.startsWith(".")) continue
                    z.getInputStream(e).use { inp -> java.io.File(staged, name).outputStream().use { inp.copyTo(it) } }
                }
            }
            val text = java.io.File(staged, "patch.properties").readBytes()
            if (!com.lagradost.cloudstream3.linux.Boot.verify(text, java.io.File(staged, "patch.sig").readBytes())) error("the update's signature doesn't match")
            val props = java.util.Properties().apply { load(text.inputStream()) }
            // What's signed decides, not the separate file read before: for this system, these libraries and no older version.
            if (props.getProperty("os") != osKey || !patchFits(props)) error("the update is for another version")
            if (newer(com.lagradost.cloudstream3.linux.ui.AppInfo.VERSION, props.getProperty("version").orEmpty())) error("the update is older than this version")
            props.stringPropertyNames().filter { it.startsWith("jar.") }.forEach { k ->
                val jar = java.io.File(staged, k.removePrefix("jar."))
                if (!jar.isFile || !com.lagradost.cloudstream3.linux.Boot.sha256(jar).equals(props.getProperty(k), true)) error("the update is damaged")
            }
            java.io.File(staged, "installation.txt").writeText(com.lagradost.cloudstream3.linux.Boot.installation() ?: error("not an installed app"))
            // Swapped in by Boot at the next start (the jars of a running update can't be replaced on Windows).
            val target = com.lagradost.cloudstream3.linux.Boot.nextDir()
            target.deleteRecursively()
            if (!staged.renameTo(target)) error("couldn't install the update")
            ready = props.getProperty("version")
            android.util.Log.i("update", "installed ${props.getProperty("version")} (${props.getProperty("build")}), used from the next start")
        } finally {
            zip.delete()
            staged.deleteRecursively()
        }
    }

    /** Downloads the whole app and opens its installer. */
    suspend fun openInstaller(installer: Installer, progress: (Double) -> Unit) = withContext(Dispatchers.IO) {
        val dir = java.io.File(AppDirs.data, "update-installer").apply { deleteRecursively(); mkdirs() }
        val file = java.io.File(dir, java.io.File(installer.name).name)
        download(installer.url, file, installer.size, progress)
        if (installer.size > 0 && file.length() != installer.size) error("the download is incomplete")
        if (installer.sha256 != null && !com.lagradost.cloudstream3.linux.Boot.sha256(file).equals(installer.sha256, true)) error("the download is damaged")
        ProcessBuilder(when {
            Os.isWindows -> listOf("msiexec", "/i", file.path)
            Os.isMac -> listOf("open", file.path)
            else -> listOf("xdg-open", file.path)
        }).start()
        Unit
    }

    /** Whether [restart] can open the app again by itself (a Flatpak's sandbox ends with the app). */
    val canRestart: Boolean get() = System.getenv("FLATPAK_ID") == null

    /** Opens the app again (with the update) and closes this one. */
    fun restart() {
        val launcher = System.getProperty("jpackage.app-path")?.takeIf { java.io.File(it).isFile }
        val command: List<String>? = when {
            !canRestart -> null
            // A moment's wait (ping: timeout needs a console), so this copy has closed when the new one opens.
            launcher != null && Os.isWindows -> {
                val script = java.io.File(AppDirs.data, "restart.cmd")
                script.writeText("@echo off\r\nping -n 3 127.0.0.1 >nul\r\nstart \"\" \"$launcher\"\r\n")
                listOf("cmd", "/c", script.path)
            }
            launcher != null && Os.isMac -> {
                val bundle = generateSequence(java.io.File(launcher)) { it.parentFile }.firstOrNull { it.name.endsWith(".app") }
                if (bundle != null) listOf("/bin/sh", "-c", "(sleep 2; open -n \"\$0\") >/dev/null 2>&1 &", bundle.path)
                else listOf("/bin/sh", "-c", "(sleep 2; exec \"\$0\") >/dev/null 2>&1 &", launcher)
            }
            launcher != null -> listOf("/bin/sh", "-c", "(sleep 2; exec \"\$0\") >/dev/null 2>&1 &", launcher)
            // Linux packages start Java from a script: the same command again (from /proc: ProcessHandle leaves out
            // commands as long as this one, with every jar in it).
            !Os.isWindows && !Os.isMac -> runCatching { java.io.File("/proc/self/cmdline").readText().split('\u0000').dropLast(1) }.getOrNull()?.takeIf { it.isNotEmpty() }
                ?.let { listOf("/bin/sh", "-c", "(sleep 2; exec \"\$0\" \"\$@\") >/dev/null 2>&1 &") + it }
            else -> null
        }
        if (command != null) runCatching { ProcessBuilder(command).start() }
        javafx.application.Platform.exit()
        kotlin.system.exitProcess(0)
    }

    /** The patch this run started with, if any (Boot sets it): "<version> <build>". */
    val runningPatch: String? get() = System.getProperty("streamgoat.patch")

    /** Compares dotted versions, ignoring a leading v/V: "V4.0.2" > "4.0.1". */
    fun newer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.trimStart('v', 'V').split('.', '-').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    var lastCheck: Long
        get() = Platform.context.getSharedPreferences("linux_settings", 0).getString("update_last_check", null)?.toLongOrNull() ?: 0
        set(v) { Platform.context.getSharedPreferences("linux_settings", 0).edit().putString("update_last_check", v.toString()).apply() }
}
