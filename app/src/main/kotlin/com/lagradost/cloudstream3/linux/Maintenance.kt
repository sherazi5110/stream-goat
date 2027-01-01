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
 * Updates from the project's GitHub releases (or its "test-build" pre-release, with Test builds on): the whole app is
 * downloaded, checked against GitHub's SHA-256 and its installer opened.
 */
object Updates {
    const val REPO = "sherazi5110/stream-goat"
    const val RELEASES = "https://github.com/$REPO/releases/latest"
    const val TEST_BUILDS = "https://github.com/$REPO/releases/tag/test-build"

    /** A newer version. [installer]: the whole app for this system, downloaded from here. */
    data class Release(val version: String, val url: String, val build: String? = null, val installer: Installer? = null)
    class Installer(val name: String, val url: String, val size: Long, val sha256: String?) {
        /** Installs by itself; the others (the portable folder, .tar, .flatpak) are saved to Downloads. */
        val opens: Boolean get() = name.endsWith(".msi") || name.endsWith(".dmg") || name.endsWith(".deb")
    }

    /** This build (the GitHub builds set it; "dev" for local builds). */
    val build: String by lazy {
        runCatching {
            java.util.Properties().apply { Updates::class.java.getResourceAsStream("/stream-goat-build.properties")!!.use { load(it) } }
                .getProperty("build")
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "dev"
    }

    // Intel Macs have their own build (its JavaFX and VLC differ), so their own files too.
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
        val names = (0 until assets.length()).map { assets.getJSONObject(it).optString("name") }
        val installer = installerFor(names, osKey, installedAt, release.version, current)?.let { asset(it) }?.let { a ->
            Installer(a.optString("name"), a.optString("browser_download_url"), a.optLong("size"), a.optString("digest").removePrefix("sha256:").takeIf { it.length == 64 })
        }
        release.copy(installer = installer)
    }

    /** Where this copy is installed (null: started from a development build). */
    private val installedAt: String? get() = System.getProperty("jpackage.app-path") ?: com.lagradost.cloudstream3.linux.Boot.installedAppJar()?.path

    private val FILE_VERSION = Regex("\\d+(\\.\\d+)+")

    /**
     * The file among a release's that replaces the copy at [path]: the .msi, the .dmg for this Mac's processor or the
     * .deb; the portable folder, .flatpak or .tar for a copy that is one. Always the one of [version]: the test page
     * once kept every version's files, and the first in the list was 10.0.0. Never one older than [current].
     */
    internal fun installerFor(names: List<String>, os: String, path: String?, version: String, current: String): String? {
        val at = path?.replace('\\', '/') ?: return null
        val fits: (String) -> Boolean = when (os) {
            "windows" -> if (at.contains("/AppData/Local/", true) || at.contains("/Program Files", true)) { n -> n.endsWith(".msi") } else { n -> n.endsWith("-portable.zip") }
            "mac" -> { n -> n.endsWith(".dmg") && "arm64" in n }
            "mac-intel" -> { n -> n.endsWith(".dmg") && "intel" in n }
            else -> when {
                at.startsWith("/app/") -> { n -> n.endsWith(".flatpak") }
                at.startsWith("/opt/") || at.startsWith("/usr/") -> { n -> n.endsWith("_amd64.deb") }
                else -> { n -> n.startsWith("streamgoat-linux") && n.endsWith(".tar") }
            }
        }
        fun of(n: String) = FILE_VERSION.find(n.removeSuffix("_amd64.deb"))?.value
        val mine = names.filter(fits)
        return mine.firstOrNull { of(it) == version.trimStart('v', 'V') }
            ?: mine.filter { n -> of(n)?.let { !newer(current, it) } ?: true }.maxWithOrNull { a, b -> if (newer(of(a) ?: "0", of(b) ?: "0")) 1 else if (newer(of(b) ?: "0", of(a) ?: "0")) -1 else 0 }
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

    /** Downloads the whole app, checks it and opens its installer (or shows it in Downloads, when it has none). */
    suspend fun openInstaller(installer: Installer, progress: (Double) -> Unit) = withContext(Dispatchers.IO) {
        val dir = if (installer.opens) java.io.File(AppDirs.data, "update-installer").apply { deleteRecursively(); mkdirs() } else Os.downloadsDir().apply { mkdirs() }
        val file = java.io.File(dir, java.io.File(installer.name).name)
        val part = java.io.File(dir, file.name + ".part")
        try {
            download(installer.url, part, installer.size, progress)
            if (installer.size > 0 && part.length() != installer.size) error("the download is incomplete")
            if (installer.sha256 != null && !com.lagradost.cloudstream3.linux.Boot.sha256(part).equals(installer.sha256, true)) error("the download is damaged")
            file.delete()
            if (!part.renameTo(file)) error("couldn't save ${file.name}")
        } finally { part.delete() }
        val show = if (installer.opens) file else dir
        ProcessBuilder(when {
            Os.isWindows -> if (installer.opens) listOf("msiexec", "/i", file.path) else listOf("explorer", dir.path)
            Os.isMac -> listOf("open", show.path)
            else -> listOf("xdg-open", show.path)
        }).start()
        Unit
    }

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
