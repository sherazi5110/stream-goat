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

    private val files = listOf("streamgoat-android-universal.apk", "streamgoat-linux_14.0.6_amd64.deb", "streamgoat-macos-arm64-14.0.6.dmg",
        "streamgoat-macos-intel-14.0.6.dmg", "streamgoat-windows-14.0.6-portable.zip", "streamgoat-windows-14.0.6.msi")

    @Test
    fun `each system gets its own installer`() {
        assertEquals("streamgoat-windows-14.0.6.msi", Updates.installerFor(files, "windows", "C:\\Users\\me\\AppData\\Local\\Stream Goat\\Stream Goat.exe"))
        assertEquals("streamgoat-macos-arm64-14.0.6.dmg", Updates.installerFor(files, "mac", "/Applications/Stream Goat.app/Contents/MacOS/Stream Goat"))
        assertEquals("streamgoat-macos-intel-14.0.6.dmg", Updates.installerFor(files, "mac-intel", "/Applications/Stream Goat.app/Contents/MacOS/Stream Goat"))
        assertEquals("streamgoat-linux_14.0.6_amd64.deb", Updates.installerFor(files, "linux", "/opt/cloudstream-linux/lib/app.jar"))
    }

    @Test
    fun `copies no installer replaces get the download page`() {
        assertNull(Updates.installerFor(files, "windows", "D:\\Portable\\Stream Goat\\Stream Goat.exe"))
        assertNull(Updates.installerFor(files, "linux", "/home/me/streamgoat/lib/app.jar"))
        assertNull(Updates.installerFor(files, "linux", null))
    }
}
