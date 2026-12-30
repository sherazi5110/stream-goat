// The engine's file, reading its scripts from the app and keeping its cache in plain files.
package com.liskovsoft.youtubeapi.app.nsigsolver.common

import com.eclipsesource.v8.V8
import com.liskovsoft.sharedutils.helpers.FileHelpers
import com.liskovsoft.youtubeapi.app.AppService
import java.io.File
import java.io.IOException

internal class ScriptLoaderError(message: String, cause: Exception? = null): Exception(message, cause)

private const val MAX_CACHE_ENTRY_BYTES = 16 * 1024 * 1024

internal fun loadScript(filename: String, errorMsg: String? = null): String {
    try {
        return (V8::class.java.getResourceAsStream("/assets/$filename") ?: throw IOException("not in the app")).bufferedReader()
            .use { it.readText() }
    } catch (e: Exception) {
        throw ScriptLoaderError(formatError(errorMsg, "Error reading file: $filename"), e)
    }
}

internal fun loadScript(filenames: List<String>, errorMsg: String? = null): String {
    return buildString {
        for (filename in filenames) {
            append(loadScript(filename, errorMsg))
        }
    }
}

private fun cacheFile(name: String) = File(FileHelpers.getCacheDir(AppService.instance().context), name)

internal fun loadFromCache(fileName: String?): String? {
    if (fileName == null || fileName.length > 50) return null
    return runCatching { cacheFile(fileName).takeIf { it.isFile && it.length() <= MAX_CACHE_ENTRY_BYTES }?.readText() }.getOrNull()
}

internal fun persistToCache(fileName: String, content: String) {
    if (fileName.length > 50 || content.length > MAX_CACHE_ENTRY_BYTES) return
    // Written beside it first, so a half-written one is never read.
    runCatching {
        val f = cacheFile(fileName).apply { parentFile.mkdirs() }
        val part = File(f.path + ".part").apply { writeText(content) }
        java.nio.file.Files.move(part.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }
}

internal fun clearCacheFile(fileName: String) { if (fileName.length <= 50) runCatching { cacheFile(fileName).delete() } }

internal fun formatError(firstMsg: String?, secondMsg: String) = firstMsg?.let { "$it: $secondMsg" } ?: secondMsg

internal inline fun <T> V8.withLock(block: (V8) -> T): T {
    locker.acquire()
    try {
        return block(this)
    } finally {
        locker.release()
    }
}
