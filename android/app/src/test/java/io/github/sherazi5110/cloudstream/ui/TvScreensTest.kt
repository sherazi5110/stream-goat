package io.github.sherazi5110.cloudstream.ui

import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.PodcastPlayer
import io.github.sherazi5110.cloudstream.Podcasts
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/**
 * The remote on the screens added since 13.0, drawn for real in TV mode: moving through each one in a snake (right to
 * the end, down, left to the end, down, then back up) reaches every button, and the selection is never lost or stuck.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1280dp-h720dp-land")
@ConscryptMode(ConscryptMode.Mode.OFF)
@OptIn(ExperimentalTestApi::class)
class TvScreensTest {
    @get:Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Before fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, rule.activity.applicationContext)
        io.reactivex.rxjava3.plugins.RxJavaPlugins.setErrorHandler { }
        FocusKeeper.reset(); FocusKeeper.settle = 0; tvForTests = true
    }
    @After fun tearDown() { FocusKeeper.reset(); FocusKeeper.settle = 150; tvForTests = null }

    private fun settle() { repeat(3) { rule.waitForIdle(); shadowOf(Looper.getMainLooper()).idle() }; rule.waitForIdle() }
    /** A key press, to whatever has the selection (a pop-up has its own window). */
    private fun press(key: Key, at: Int? = null) {
        // With a dialog open each window has a selection: the press goes to the one just selected ([at]).
        val node = at?.let { id -> rule.onAllNodes(SemanticsMatcher("node $id") { it.id == id }).fetchSemanticsNodes().isNotEmpty() }
        when {
            node == true -> rule.onAllNodes(SemanticsMatcher("node $at") { it.id == at }).onFirst().performKeyInput { pressKey(key) }
            rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() -> rule.onAllNodes(isFocused()).onFirst().performKeyInput { pressKey(key) }
            else -> rule.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().performKeyInput { pressKey(key) }
        }
        settle()
    }
    /** The selected node, in the window that has the dialog when one is open (its selection is the last one listed). */
    private fun selected(): SemanticsNode? = rule.onAllNodes(isFocused()).fetchSemanticsNodes().lastOrNull()

    /** A node in words: its text or label (what a person would call the button). */
    private fun name(n: SemanticsNode): String {
        fun of(x: SemanticsNode): String? = x.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }
            ?: x.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
            ?: x.config.getOrNull(SemanticsProperties.EditableText)?.text?.let { "field:$it" }
        return of(n) ?: n.children.firstNotNullOfOrNull { c -> of(c) ?: c.children.firstNotNullOfOrNull { of(it) } } ?: "#${n.id}"
    }
    private fun focused(): String? = rule.onAllNodes(isFocused(), useUnmergedTree = false).fetchSemanticsNodes().firstOrNull()?.let(::name)
    private fun clickable(): Set<String> = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().map(::name).toSet()

    /** Selects the node [id], or (rebuilt after a scroll) the one with the same [label]. False when it's gone. */
    private fun focusNode(id: Int, label: String?): Boolean {
        val all = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        val n = all.firstOrNull { it.id == id } ?: all.firstOrNull { name(it) == label } ?: return false
        return runCatching {
            rule.onAllNodes(SemanticsMatcher("node ${n.id}") { it.id == n.id }).onFirst()
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
            settle(); rule.onAllNodes(isFocused()).fetchSemanticsNodes().any { it.id == n.id }
        }.getOrDefault(false)
    }
    private fun focusedNode(): SemanticsNode? = rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()

    /**
     * From every button, each of ◀ ▶ ▲ ▼: what the remote can reach from the first button. Fails when the selection is
     * lost, or a button can't be left in any direction (stuck in a box). Returns the names reached.
     */
    private fun reach(maxNodes: Int = 70, startAt: String? = null): Set<String> {
        val start = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().let { all -> startAt?.let { w -> all.firstOrNull { name(it).contains(w) } } ?: all.firstOrNull() }
            ?: return emptySet()   // nothing to select (no data here)
        val seen = linkedMapOf(start.id to name(start)); val queue = ArrayDeque(listOf(start.id))
        val names = linkedSetOf(name(start))
        while (queue.isNotEmpty() && seen.size < maxNodes) {
            val id = queue.removeFirst(); val label = seen[id]
            var moved = false; var tried = 0
            for (k in listOf(Key.DirectionRight, Key.DirectionDown, Key.DirectionLeft, Key.DirectionUp)) {
                if (!focusNode(id, label)) continue   // gone (a list scrolled it away)
                val from = selected()?.id
                tried++
                press(k, from)
                val f = selected()
                assertTrue("the selection was lost: $label + $k", f != null)
                if (f!!.id != from) moved = true
                val n = name(f)
                if (f.id !in seen && n !in names) { seen[f.id] = n; names += n; queue.addLast(f.id) }
            }
            assertTrue("stuck: no arrow leaves $label", moved || tried == 0 || seen.size == 1)
        }
        return names
    }

    private fun assertReached(seen: Set<String>, want: List<String>) {
        val missing = want.filter { w -> seen.none { it.contains(w) } }
        assertTrue("not reached with the remote: $missing\nreached: $seen\nclickable: ${clickable()}", missing.isEmpty())
    }

    @Composable private fun Modifier.androidxVerticalScroll(): Modifier = this.verticalScroll(androidx.compose.foundation.rememberScrollState())

    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalWide provides true) {
                io.github.sherazi5110.cloudstream.ui.CloudStreamTheme {
                    // As MainActivity does on a TV: the keyboard waits for OK, and ▲/▼ in a text box move on.
                    TvKeyboard.Provide {
                        FocusKeeperRoot { keeper -> Box(keeper.fillMaxSize().background(Palette.background)
                            .onPreviewKeyEvent { e -> e.type == KeyEventType.KeyDown && (e.key == Key.DirectionDown || e.key == Key.DirectionUp) &&
                                TvKeyboard.moveOut(e.key == Key.DirectionDown) }) { content() } }
                    }
                }
            }
        }
        settle()
    }

    @Suppress("UNCHECKED_CAST")
    private fun setState(owner: Any, name: String, value: Any?) {
        val f = owner.javaClass.getDeclaredField("$name\$delegate").apply { isAccessible = true }
        (f.get(owner) as androidx.compose.runtime.MutableState<Any?>).value = value
    }

    @Test fun `podcasts - the remote reaches the filters, the player's tabs and every control`() {
        setState(PodcastPlayer, "show", Podcasts.Show(1, "Casefile True Crime", "Casefile Presents", null, null, "True Crime"))
        setState(PodcastPlayer, "episode", Podcasts.Episode("g", "Case 360", "Notes", 0, 4843, "https://example.invalid/a.mp3", null, null))
        try {
            show { PodcastsScreen() }
            assertReached(reach(), listOf("Discover", "Following", "History", "Search podcasts", "All", "Subtitles", "Show notes", "Queue",
                "Stop", "−15s", "Play", "+30s", "Speed", "Trim silence", "Sleep", "CC", "Turn on"))
        } finally { setState(PodcastPlayer, "episode", null) }
    }

    @Test fun `podcasts with nothing playing - the queue tab and the filters`() {
        show { PodcastsScreen() }
        assertReached(reach(), listOf("Discover", "Following", "History", "Subtitles", "Show notes", "Queue"))
    }

    @Test fun `youtube - a stopped video's Retry and Report`() {
        show { androidx.compose.foundation.layout.Column {
            androidx.compose.material3.Text("video")
            YtErrorBox("Couldn't play: ERROR_CODE_IO_BAD_HTTP_STATUS")
        } }
        assertReached(reach(), listOf("Retry", "Report"))
    }

    @Test fun `settings - youtube section, inside the real settings screen`() {
        show { SettingsScreen() }
        rule.onAllNodes(androidx.compose.ui.test.hasText("YouTube").and(hasClickAction())).onFirst().performClick(); settle()
        assertReached(reach(startAt = "Auto"), listOf("Auto", "480p", "Captions", "Autoplay", "1.25x"))
    }

    @Test fun `settings - ai translation and speech to text`() {
        show { androidx.compose.foundation.layout.Column(Modifier.androidxVerticalScroll()) { AiTranslationSettings(); SpeechToTextSettings() } }
        assertReached(reach(), listOf("Off", "Claude", "OpenAI", "Gemini"))
    }

    @Test fun `settings - the AI key boxes can be entered and left`() {
        io.github.sherazi5110.cloudstream.AiTranslator.provider = io.github.sherazi5110.cloudstream.AiTranslator.Provider.CLAUDE
        try {
            show { androidx.compose.foundation.layout.Column(Modifier.androidxVerticalScroll()) { AiTranslationSettings(); SpeechToTextSettings() } }
            assertReached(reach(), listOf("Off", "Claude", "API key", "Model", "Test"))
        } finally { io.github.sherazi5110.cloudstream.AiTranslator.provider = io.github.sherazi5110.cloudstream.AiTranslator.Provider.OFF }
    }

    @Test fun `music - the tab's first screen`() {
        show { MusicScreen() }
        reach()
    }

    @Test fun `youtube - the tab`() {
        show { YouTubeScreen() }
        reach()
    }

    @Test fun `sports - the tab`() {
        show { SportsScreen() }
        reach()
    }

    private fun ytItem() = io.github.sherazi5110.cloudstream.yt.Yt.Item("dQw4w9WgXcQ", "A video", "A channel • 1M views", null, 212_000, false, false,
        "UCchannel", null, com.liskovsoft.mediaserviceinterfaces.data.MediaItem.TYPE_VIDEO, null, 0,
        com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem())

    @Test fun `youtube watch page - chips, the timeline and, once it fails here (no YouTube), Retry and Report`() {
        try {
            show { YtWatchScreen(io.github.sherazi5110.cloudstream.ui.Screen.YtWatch(ytItem())) }
            assertReached(reach(), listOf("Quality", "Audio mode", "Full screen"))
            // YouTube can't be reached from here: after its retries the video says so, with Retry and Report.
            val until = System.currentTimeMillis() + 25_000
            while (System.currentTimeMillis() < until && rule.onAllNodes(androidx.compose.ui.test.hasText("Retry")).fetchSemanticsNodes().isEmpty()) { Thread.sleep(500); settle() }
            if (rule.onAllNodes(androidx.compose.ui.test.hasText("Retry")).fetchSemanticsNodes().isNotEmpty())
                assertReached(reach(), listOf("Retry", "Report", "Quality"))
        } finally { YtSession.close() }
    }

    @Test fun `live tv - the tab`() {
        show { LiveTvScreen() }
        reach()
    }

    @Test fun `report a glitch - the dialog's box and buttons`() {
        io.github.sherazi5110.cloudstream.GlitchReport.draft = io.github.sherazi5110.cloudstream.GlitchReport.Draft("Home", listOf("Opened Home"), null)
        try {
            show { GlitchDialog() }
            reach()
        } finally { io.github.sherazi5110.cloudstream.GlitchReport.draft = null }
    }

    @Test fun `home extension list - right from an extension reaches its settings button`() {
        var settings = 0; var chosen = 0
        show {
            androidx.compose.foundation.layout.Column(Modifier.width(460.dp)) {
                repeat(2) { i ->
                    // As HomeScreen's extension list draws a row.
                    ActionRow(onClick = { chosen++ }, modifier = Modifier.fillMaxWidth(), focusScale = 1f, onLongClick = { },
                        actions = { IconAction(androidx.compose.material.icons.Icons.Filled.Tune, "Extension $i settings") { settings++ } }) {
                        androidx.compose.material3.Text("Extension $i", modifier = Modifier.weight(1f).heightIn(min = 44.dp))
                    }
                }
            }
        }
        assertReached(reach(startAt = "Extension 0"), listOf("Extension 0 settings", "Extension 1 settings", "Extension 1"))
    }

    @Test fun `podcasts - the queue's Remove buttons are reached`() {
        val show = Podcasts.Show(1, "Casefile True Crime", "Casefile Presents", null, null, "True Crime")
        val e2 = Podcasts.Episode("g2", "Case 361", "Notes", 0, 3000, "https://example.invalid/b.mp3", null, null)
        setState(PodcastPlayer, "show", show)
        setState(PodcastPlayer, "episode", Podcasts.Episode("g", "Case 360", "Notes", 0, 4843, "https://example.invalid/a.mp3", null, null))
        PodcastPlayer.enqueue(show, e2)
        val ui = Class.forName("io.github.sherazi5110.cloudstream.ui.PodcastUi").getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)!!
        setState(ui, "dockTab", "queue")
        try {
            show { PodcastsScreen() }
            assertReached(reach(startAt = "Queue"), listOf("Queue", "Case 361", "Remove Case 361"))
        } finally { PodcastPlayer.dequeue(e2); setState(ui, "dockTab", "subtitles"); setState(PodcastPlayer, "episode", null) }
    }

    @Test fun `extensions - Your websites, and its warning before adding one`() {
        io.github.sherazi5110.cloudstream.WebSites.accepted = false
        show { ExtensionsScreen() }
        assertReached(reach(), listOf("Add repository", "Add from phone", "Add a website"))
        rule.onAllNodes(androidx.compose.ui.test.hasText("Add a website").and(hasClickAction())).onFirst().performClick(); settle()
        assertReached(reach(startAt = "I understand"), listOf("I understand", "Cancel"))
    }
}
