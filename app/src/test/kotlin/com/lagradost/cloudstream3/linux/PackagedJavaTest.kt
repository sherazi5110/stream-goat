package com.lagradost.cloudstream3.linux

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.spi.ToolProvider
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The installed app brings its own Java with only the parts listed in build.gradle.kts. Code that uses another part works
 * here and ends the installed app at start (com.sun.management did), also after a small update, which keeps the old Java.
 */
class PackagedJavaTest {
    @Test
    fun `the app only uses parts of Java that the installed app has`() {
        val jdeps = ToolProvider.findFirst("jdeps").orElse(null)
        assumeTrue(jdeps != null, "no jdeps in this Java")
        val classes = File(com.lagradost.cloudstream3.linux.ui.AppInfo::class.java.protectionDomain.codeSource.location.toURI())
        val out = StringWriter()
        jdeps!!.run(PrintWriter(out), PrintWriter(StringWriter()), "--multi-release", "21", "--ignore-missing-deps", "-s", "-cp", System.getProperty("java.class.path"), classes.path)
        val used = Regex("-> ((?:java|jdk)\\.[a-z.]+)$", RegexOption.MULTILINE).findAll(out.toString()).map { it.groupValues[1] }.toSet()
        assertTrue("java.base" in used, out.toString())

        val build = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "app/build.gradle.kts") }.first { it.isFile }.readText()
        val lists = Regex("\"--add-modules\", listOf\\((.*?)\\)\\.joinToString", RegexOption.DOT_MATCHES_ALL).findAll(build)
            .map { m -> Regex("\"([a-z.]+)\"").findAll(m.groupValues[1]).map { it.groupValues[1] }.toSet() }.toList()
        assertEquals(3, lists.size, "the Linux, Windows and Mac packages")
        // jdk.dynalink came with 14.0.6: apps installed before don't have it.
        lists.forEach { assertEquals(emptySet(), used - (it - "jdk.dynalink")) }
    }
}
