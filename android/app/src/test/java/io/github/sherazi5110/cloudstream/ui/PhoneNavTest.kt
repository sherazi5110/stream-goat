package io.github.sherazi5110.cloudstream.ui

import android.os.Looper
import androidx.compose.ui.test.*
import io.github.sherazi5110.cloudstream.App
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** The phone's pages by touch: the five-button bar, the pairs inside Live and Listen, the picture's menu and Back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-port-xhdpi")
@ConscryptMode(ConscryptMode.Mode.OFF)
class PhoneNavTest {
    init { io.github.sherazi5110.cloudstream.Extras.openForTests(true) }
    @get:Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Before fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, rule.activity.applicationContext)
        io.reactivex.rxjava3.plugins.RxJavaPlugins.setErrorHandler { }
        // The Telegram invitation would open over the app.
        io.github.sherazi5110.cloudstream.Settings.telegramPromptDone = true
        FocusKeeper.reset(); tvForTests = false; ytOfflineForTests = true
        Nav.stack.clear(); Nav.tab = Tab.HOME; Nav.searchQuery = ""; Nav.searchSubmitted = ""
        rule.mainClock.autoAdvance = false
        rule.setContent { CloudStreamTheme { AppRoot() } }
        settle()
    }
    @After fun tearDown() { FocusKeeper.reset(); tvForTests = null; ytOfflineForTests = false; Nav.stack.clear(); Nav.tab = Tab.HOME }

    // Pages with a spinner never go idle: the clock is moved on by hand.
    private fun settle() = repeat(4) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); rule.mainClock.advanceTimeBy(400); shadowOf(Looper.getMainLooper()).idle() }
    private fun tap(text: String) {
        val desc = rule.onAllNodesWithContentDescription(text); val words = rule.onAllNodesWithText(text)
        when {
            desc.fetchSemanticsNodes().isNotEmpty() -> desc.onLast().performClick()
            words.fetchSemanticsNodes().isNotEmpty() -> words.onLast().performClick()
            else -> throw AssertionError("No “$text” on ${Nav.tab} ${Nav.stack.toList()}: " + rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { n -> n.config.filter { it.key.name in listOf("Text", "ContentDescription") }.map { it.value.toString() } })
        }
        settle()
    }
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle() }
    private fun shows(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun `each bar button opens its page, and Back goes Home`() {
        for ((name, tabs) in listOf("Live" to listOf(Tab.LIVE, Tab.SPORTS), "Listen" to listOf(Tab.PODCASTS, Tab.MUSIC), "YouTube" to listOf(Tab.YOUTUBE), "Library" to listOf(Tab.LIBRARY))) {
            tap(name); assertTrue("$name opened ${Nav.tab}", Nav.tab in tabs)
            back(); assertEquals("Back from $name", Tab.HOME, Nav.tab)
        }
    }

    @Test fun `Live and Listen switch between their two pages and reopen the last one`() {
        tap("Live"); tap("Sports"); assertEquals(Tab.SPORTS, Nav.tab)
        tap("Library"); tap("Live"); assertEquals(Tab.SPORTS, Nav.tab)
        tap("Live TV"); assertEquals(Tab.LIVE, Nav.tab)
        tap("Listen"); tap("Music"); assertEquals(Tab.MUSIC, Nav.tab)
        tap("Home"); tap("Listen"); assertEquals(Tab.MUSIC, Nav.tab)
        tap("Podcasts"); assertEquals(Tab.PODCASTS, Nav.tab)
    }

    @Test fun `the picture's menu has Settings, Extensions, Manage profiles and Report a glitch`() {
        tap("Library")
        rule.onAllNodesWithContentDescription("Profile and settings").onLast().performClick(); settle()
        for (s in listOf("Settings", "Extensions", "Manage profiles", "Report a glitch")) assertTrue("$s is missing", shows(s))
        tap("Settings"); assertEquals(Tab.MORE, Nav.tab)
        tap("Extensions"); assertEquals(Tab.EXTENSIONS, Nav.tab)
        back(); assertEquals(Tab.MORE, Nav.tab)
        back(); assertEquals(Tab.LIBRARY, Nav.tab)
    }

    @Test fun `a settings section opens and comes back to the list`() {
        rule.runOnUiThread { Nav.select(Tab.MORE) }; settle()
        tap("Player"); assertEquals(1, Nav.stack.size)
        back(); assertEquals(0, Nav.stack.size); assertEquals(Tab.MORE, Nav.tab)
        tap("Home"); assertEquals(Tab.HOME, Nav.tab); assertTrue(shows("Hello"))
    }

    @Test fun `search opens from Home and Library and comes back`() {
        tap("Search"); assertEquals(Tab.SEARCH, Nav.tab); back(); assertEquals(Tab.HOME, Nav.tab)
        tap("Library"); tap("Search"); assertEquals(Tab.SEARCH, Nav.tab); back(); assertEquals(Tab.LIBRARY, Nav.tab)
    }

    @Test fun `Downloads opens from Home, and the Library's pages switch`() {
        tap("Downloads"); assertEquals(Tab.LIBRARY, Nav.tab)
        tap("History"); tap("My list"); assertTrue(shows("New list"))
        back(); assertEquals(Tab.HOME, Nav.tab)
    }

    @Test fun `closing Sports' search with Back stays on Sports`() {
        tap("Live"); tap("Sports"); tap("Search leagues and teams"); assertEquals(Tab.SPORTS, Nav.tab)
        back(); assertEquals(Tab.SPORTS, Nav.tab); assertTrue(shows("TV"))
        back(); assertEquals(Tab.HOME, Nav.tab)
    }

    @Test fun `closing the podcast and YouTube searches with Back stays there`() {
        tap("Listen"); tap("Podcasts"); tap("Search podcasts"); back(); assertEquals(Tab.PODCASTS, Nav.tab)
        tap("YouTube"); tap("Search YouTube"); back(); assertEquals(Tab.YOUTUBE, Nav.tab); assertTrue(shows("Following"))
    }

    @Test fun `podcasts' lists, topics and Back`() {
        rule.runOnUiThread { Nav.select(Tab.PODCASTS) }; settle()
        tap("True Crime"); back(); assertEquals("Back leaves the topic first", Tab.PODCASTS, Nav.tab)
        tap("Following"); tap("History"); tap("Discover"); assertTrue(shows("Topics"))
        tap("Music"); assertEquals(Tab.MUSIC, Nav.tab); tap("Search songs"); back(); assertEquals(Tab.MUSIC, Nav.tab)
    }

    @Test fun `a YouTube video is saved to My list, opens from there as a video, and can be hidden`() {
        fun videos() = (0 until 3).map { io.github.sherazi5110.cloudstream.yt.Yt.videoItem("vid$it", "Video number $it", "Goat TV • 1K views", null, 246_000) }
        rule.runOnUiThread { Nav.select(Tab.YOUTUBE); ytSectionForTests("History", videos()) }; settle()
        assertTrue(shows("Watched recently")); assertTrue(shows("Video number 2"))
        tap("More"); tap("Save to My list")
        val kept = io.github.sherazi5110.cloudstream.Library.bookmarks().single { it.apiName == YT_LIST }
        assertEquals("https://youtu.be/vid2", kept.url)
        tap("More"); assertTrue(shows("Remove from My list")); tap("Hide this video")
        assertTrue("still there after Hide", !shows("Video number 2")); assertTrue(shows("Video number 1"))
        rule.runOnUiThread { io.github.sherazi5110.cloudstream.yt.YtHidden.showAgain() }; settle(); assertTrue(shows("Video number 2"))
        rule.runOnUiThread { Nav.open(Screen.Details(kept.apiName, kept.url, kept.name, kept.posterUrl)) }
        assertEquals("vid2", (Nav.stack.last() as Screen.YtWatch).item.videoId)
        rule.runOnUiThread { Nav.stack.clear(); io.github.sherazi5110.cloudstream.Library.toggleBookmark(kept) }
    }

    @Test fun `going round every page many times keeps working`() {
        repeat(5) { for (n in listOf("Live", "Listen", "YouTube", "Library", "Home")) tap(n) }
        assertEquals(Tab.HOME, Nav.tab); assertTrue(Nav.stack.isEmpty())
    }
}
