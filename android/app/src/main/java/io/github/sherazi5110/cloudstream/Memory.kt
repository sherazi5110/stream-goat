package io.github.sherazi5110.cloudstream

import android.app.ActivityManager
import android.content.ComponentCallbacks2

/**
 * How much memory the app allows itself (Settings → General → Memory use). Automatic picks by the device's RAM: TV
 * sticks and phones with about 1 GB get Saver, 2–4 GB Balanced, more gets Performance. It sizes what the app keeps in
 * memory (pictures, titles, metadata, avatars, the video buffer), how many extensions load at once, and turns blur
 * off on Saver. When Android says memory is short, or the app nears its limit, those memory copies are emptied
 * (they're fetched again from the disk cache or the internet when needed).
 */
object Memory {
    enum class Level(val label: String) { SAVER("Saver"), BALANCED("Balanced"), PERFORMANCE("Performance") }

    /** The device's RAM in MB (0 when unknown). */
    val deviceMb: Long by lazy {
        runCatching {
            val am = App.context.getSystemService(ActivityManager::class.java)
            ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem / (1024 * 1024)
        }.getOrDefault(0L)
    }
    private val lowRamFlag: Boolean by lazy { runCatching { App.context.getSystemService(ActivityManager::class.java).isLowRamDevice }.getOrDefault(false) }

    /** What Automatic picks for this device. */
    val automatic: Level get() = when {
        // Saver only for 1 GB-class devices: on 2 GB TVs it was slower than Balanced (pictures kept being dropped
        // and decoded again, connections closed and opened again).
        lowRamFlag || (deviceMb in 1..1600) -> Level.SAVER
        deviceMb in 1..4600 -> Level.BALANCED
        else -> Level.PERFORMANCE
    }

    /** The level in use: the setting, else Automatic. */
    // Kept: it was read from the settings file at every card and every picture. Settings → Memory resets it.
    @Volatile private var cached: Level? = null
    val level: Level get() = cached ?: (Settings.memoryMode.takeIf { it.isNotBlank() }?.let { runCatching { Level.valueOf(it) }.getOrNull() } ?: automatic)
        .also { cached = it }
    fun settingChanged() { cached = null }

    val saver: Boolean get() = level == Level.SAVER

    /** Share of the app's memory for pictures on screen and recently seen. */
    val imageCachePercent: Double get() = when (level) { Level.SAVER -> 0.12; Level.BALANCED -> 0.15; Level.PERFORMANCE -> 0.22 }
    /** Video buffer cap (MB) when Settings → Player leaves it on Automatic. */
    val bufferMb: Int get() = when (level) { Level.SAVER -> 40; Level.BALANCED -> 96; Level.PERFORMANCE -> 200 }
    /** Title pages kept in memory, metadata answers kept, avatar pictures (bytes). */
    val titlesKept: Int get() = when (level) { Level.SAVER -> 15; Level.BALANCED -> 40; Level.PERFORMANCE -> 80 }
    val metadataKept: Int get() = when (level) { Level.SAVER -> 300; Level.BALANCED -> 1000; Level.PERFORMANCE -> 2000 }
    val avatarBytes: Int get() = when (level) { Level.SAVER -> 3; Level.BALANCED -> 8; Level.PERFORMANCE -> 16 } * 1024 * 1024
    /** Extensions loading at the same time at start. */
    val loadParallelism: Int get() = if (level == Level.SAVER) 2 else Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

    /** Empties what can be fetched again; [deep] also the found sources and title pages. */
    fun trim(deep: Boolean) {
        runCatching { coil3.SingletonImageLoader.get(App.context).memoryCache?.let { if (deep) it.clear() else it.trimToSize(it.size / 2) } }
        runCatching { io.github.sherazi5110.cloudstream.ui.AvatarPictures.clear() }
        runCatching { Metadata.trimMemory() }
        if (deep) { runCatching { Titles.trim() }; runCatching { Engine.trimSessions() } }
        android.util.Log.i("memory", "trimmed (${if (deep) "deep" else "light"}): ${usedMb()} MB of ${maxMb()} MB in use")
    }

    fun usedMb(): Long = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) / (1024 * 1024) }
    fun maxMb(): Long = Runtime.getRuntime().maxMemory() / (1024 * 1024)

    @Volatile private var installed = false

    /** Listens for Android's memory warnings, and checks every 30 seconds that the app stays under its limit. */
    fun install() {
        if (installed) return
        installed = true
        App.context.registerComponentCallbacks(object : ComponentCallbacks2 {
            @Suppress("DEPRECATION")
            override fun onTrimMemory(level: Int) {
                when {
                    level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> trim(deep = true)
                    level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> trim(deep = saver)
                    level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && saver -> trim(deep = false)
                }
            }
            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {}
            @Deprecated("Deprecated in Java") override fun onLowMemory() = trim(deep = true)
        })
        Thread({
            while (true) {
                runCatching { Thread.sleep(30_000) }
                val used = usedMb(); val max = maxMb()
                if (max > 0 && used > max * 0.80) trim(deep = used > max * 0.90)
            }
        }, "memory-watch").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }
}
