package com.lagradost.cloudstream3.linux

import com.googlecode.d2j.Method
import com.googlecode.d2j.dex.Dex2jar
import com.googlecode.d2j.dex.DexExceptionHandler
import com.googlecode.d2j.node.DexMethodNode
import org.objectweb.asm.MethodVisitor
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * A .cs3 is a zip of manifest.json + classes.dex (+ optional Android resources).
 * Android loads it with PathClassLoader; a desktop JVM cannot run Dalvik bytecode,
 * so we translate every classes*.dex to JVM .class files once and cache the jar,
 * keyed by the .cs3's sha256 so updates retranslate automatically.
 */
object DexTranslator {
    private val cacheDir get() = File(Platform.context.getCacheDir(), "translated")

    /** One translation of a file at a time (start-up and "Check installed extensions" can ask together). */
    private val locks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    fun translate(cs3: File): File {
        val hash = RepositoryManager.sha256(cs3).removePrefix("sha256-")
        // "-z": written straight into the jar. Older ones went through a folder, which broke extensions on Windows and Macs.
        val out = File(cacheDir, "$hash-z.jar")
        if (out.exists()) return out
        synchronized(locks.computeIfAbsent(hash) { Any() }) {
            // Translated by the other caller while this one waited.
            if (out.exists()) return out
            return translate(cs3, hash, out)
        }
    }

    private fun translate(cs3: File, hash: String, out: File): File {
        cacheDir.mkdirs()
        runCatching { File(cacheDir, "$hash.jar").delete() }

        // Its own temporary file: two translations of one extension wrote the same one, and one cut the other's short.
        val tmp = File.createTempFile("$hash-", ".jar.tmp", cacheDir)
        try {
            ZipOutputStream(tmp.outputStream().buffered()).use { jar ->
                val written = HashSet<String>()
                ZipFile(cs3).use { zip ->
                    // classes.dex, classes2.dex…, in Android's order.
                    val dexEntries = zip.entries().asSequence()
                        .filter { it.name.matches(Regex("classes\\d*\\.dex")) }
                        .sortedBy { it.name.removePrefix("classes").removeSuffix(".dex").toIntOrNull() ?: 1 }
                        .toList()
                    require(dexEntries.isNotEmpty()) { "${cs3.name} contains no classes.dex" }
                    for (entry in dexEntries) {
                        val bytes = zip.getInputStream(entry).use { it.readBytes() }
                        // Classes come back in memory, not as files in a folder: on Windows and Macs a folder can't hold
                        // both a.class and A.class (minified extensions such as MovieBox have both, and one overwrote the
                        // other), and Windows refuses names like aux.class or con.class.
                        val classes = java.io.ByteArrayOutputStream()
                        Dex2jar.from(bytes)
                            .reUseReg(false)
                            .topoLogicalSort()
                            .skipDebug(false)
                            .optimizeSynchronized()
                            // Kotlin uses JVM-legal names like `constructor-impl` (inline classes);
                            // dex2jar's default renaming would break linking against the stdlib.
                            .dontSanitizeNames(true)
                            .withExceptionHandler(LoggingHandler(cs3.name))
                            .doTranslate(classes)
                        // Records of [name length][name][class length][class bytes], as dex2jar writes them.
                        val data = java.nio.ByteBuffer.wrap(classes.toByteArray())
                        while (data.remaining() >= 8) {
                            val name = ByteArray(data.int).also { data.get(it) }.toString(Charsets.UTF_8)
                            val code = ByteArray(data.int).also { data.get(it) }
                            // The first classes.dex wins, as on Android, if two list the same class.
                            if (!written.add(name)) continue
                            jar.putNextEntry(ZipEntry("$name.class"))
                            jar.write(code)
                            jar.closeEntry()
                        }
                    }
                }
            }
            try {
                java.nio.file.Files.move(tmp.toPath(), out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            } catch (e: java.io.IOException) {
                // Windows: the jar is there already and in use (loaded): that one is the same translation.
                if (!out.exists()) throw e
            }
        } finally {
            tmp.delete()
        }
        return out
    }

    /** dex2jar's default would abort the whole plugin over one untranslatable method. */
    private class LoggingHandler(private val name: String) : DexExceptionHandler {
        override fun handleFileException(e: Exception) {
            System.err.println("dex2jar: $name: $e")
        }

        override fun handleMethodTranslateException(
            method: Method, methodNode: DexMethodNode, mv: MethodVisitor, e: Exception
        ) {
            System.err.println("dex2jar: $name: could not translate $method: $e")
        }
    }
}
