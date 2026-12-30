package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Library parses its saved data once, and still sees every change, including ones written behind its back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
@org.robolectric.annotation.ConscryptMode(org.robolectric.annotation.ConscryptMode.Mode.OFF)
@org.robolectric.annotation.SQLiteMode(org.robolectric.annotation.SQLiteMode.Mode.LEGACY)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.LEGACY)
class LibraryCacheTest {
    @Before fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, RuntimeEnvironment.getApplication())
    }

    private fun entry(pos: Double) = WatchEntry("Ext", "u1", "Show", null, "ep1", "E1", pos, 100.0, System.currentTimeMillis())

    @Test fun readsSeeTheAppsOwnWrites() {
        Library.record(entry(10.0))
        assertEquals(10.0, Library.progress("Ext", "ep1")!!.position, 0.0)
        Library.record(entry(50.0))
        assertEquals(50.0, Library.progress("Ext", "ep1")!!.position, 0.0)
        Library.markWatched("Ext", "u1", "Show", null, listOf("ep1" to "E1"))
        assertTrue(Library.isWatched("Ext", "ep1"))
        Library.markUnwatched("Ext", "u1", listOf("ep1"))
        assertEquals(null, Library.progress("Ext", "ep1"))
    }

    /** Half a minute into a film is enough (2% of two hours was 2½ minutes); a glance isn't; from 80% it's watched and gone. */
    @Test fun continueWatchingFromHalfAMinute() {
        fun film(pos: Double) = WatchEntry("Ext", "film", "A film", null, "film", null, pos, 7200.0, System.currentTimeMillis())
        fun there(pos: Double): Boolean { Library.record(film(pos)); return Library.continueWatching().any { it.url == "film" } }
        assertEquals(listOf(false, true, true, false), listOf(12.0, 31.0, 3000.0, 5800.0).map(::there))
        // Something short still counts from 2%.
        assertTrue(Library.begun(8.0, 300.0))
        Library.removeHistory("Ext", "film")
    }

    @Test fun readsSeeChangesMadeElsewhere() {
        Library.record(entry(10.0))
        Library.progress("Ext", "ep1")   // now parsed and kept
        // A backup restore writes the file directly.
        val prefs = App.context.getSharedPreferences(Profiles.file("library"), 0)
        prefs.edit().putString("progress", """{"Ext|ep1":{"position":77.0,"duration":100.0}}""").commit()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(77.0, Library.progress("Ext", "ep1")!!.position, 0.0)
    }
}
