package com.lagradost.cloudstream3.linux

import com.lagradost.cloudstream3.linux.ui.AppInfo
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdatesTest {
    /** V14.0.5 went out with 14.0.4 written here: the app offered it for ever and never found its small update. */
    @Test
    fun `the desktop app has the same version as the Android app`() {
        val gradle = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "android/app/build.gradle.kts") }.first { it.isFile }.readText()
        assertEquals(Regex("\\?: \"([0-9.]+)\"").find(gradle)!!.groupValues[1], AppInfo.VERSION)
    }

    @Test
    fun `versions compare by number`() {
        assertTrue(Updates.newer("V14.0.10", "14.0.9"))
        assertFalse(Updates.newer("14.0.6", "V14.0.6"))
        assertFalse(Updates.newer("14.0.4", "14.0.6"))
    }

    private val files = listOf("streamgoat-android-universal.apk", "streamgoat-linux-V14.0.6.tar", "streamgoat-linux.flatpak", "streamgoat-linux_14.0.6_amd64.deb", "streamgoat-macos-arm64-14.0.6.dmg",
        "streamgoat-macos-intel-14.0.6.dmg", "streamgoat-update-mac.zip", "streamgoat-windows-14.0.6-portable.zip", "streamgoat-windows-14.0.6.msi")
    private val mac = "/Applications/Stream Goat.app/Contents/MacOS/Stream Goat"
    private fun pick(os: String, path: String?, names: List<String> = files, version: String = "14.0.6", current: String = "14.0.4") = Updates.installerFor(names, os, path, version, current)

    @Test
    fun `each system gets its own file`() {
        assertEquals("streamgoat-windows-14.0.6.msi", pick("windows", "C:\\Users\\me\\AppData\\Local\\Stream Goat\\Stream Goat.exe"))
        assertEquals("streamgoat-macos-arm64-14.0.6.dmg", pick("mac", mac))
        assertEquals("streamgoat-macos-intel-14.0.6.dmg", pick("mac-intel", mac))
        assertEquals("streamgoat-linux_14.0.6_amd64.deb", pick("linux", "/opt/cloudstream-linux/lib/app.jar"))
        assertEquals("streamgoat-windows-14.0.6-portable.zip", pick("windows", "D:\\Portable\\Stream Goat\\Stream Goat.exe"))
        assertEquals("streamgoat-linux-V14.0.6.tar", pick("linux", "/home/me/streamgoat/lib/app.jar"))
        assertEquals("streamgoat-linux.flatpak", pick("linux", "/app/cloudstream-linux/lib/app/app.jar"))
        assertNull(pick("linux", null))
    }

    /** The test page had every version's files, 10.0.0 first: a Mac got that one. */
    @Test
    fun `a page with many versions gives the right one`() {
        val page = listOf("10.0.0", "11.0.0", "14.0.6", "14.0.7", "9.0.1").map { "streamgoat-macos-arm64-$it.dmg" }
        assertEquals("streamgoat-macos-arm64-14.0.7.dmg", pick("mac", mac, page, "14.0.7", "14.0.7"))
        // A release whose files carry another number (V14.0.5): the newest, never an older one than this copy.
        assertEquals("streamgoat-macos-arm64-14.0.7.dmg", pick("mac", mac, page, "14.0.8", "14.0.6"))
        assertNull(pick("mac", mac, page, "14.0.9", "14.0.8"))
    }
}
