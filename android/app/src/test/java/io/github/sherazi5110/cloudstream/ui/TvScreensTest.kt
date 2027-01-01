package io.github.sherazi5110.cloudstream.ui

import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import io.github.sherazi5110.cloudstream.App
import io.github.sherazi5110.cloudstream.LyricsMotion
import io.github.sherazi5110.cloudstream.Music
import io.github.sherazi5110.cloudstream.PhoneLink
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import io.github.sherazi5110.cloudstream.PodcastPlayer
import io.github.sherazi5110.cloudstream.Podcasts
import kotlinx.coroutines.launch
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
    init { io.github.sherazi5110.cloudstream.Extras.openForTests(true) }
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
        // Buttons, and what can be selected without being one (a player's timeline).
        val all = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes() +
            rule.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)).fetchSemanticsNodes()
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

    @Test fun `podcasts - the remote reaches the filters and the pill, and in the open player its tabs and every control`() {
        setState(PodcastPlayer, "show", Podcasts.Show(1, "Casefile True Crime", "Casefile Presents", null, null, "True Crime"))
        setState(PodcastPlayer, "episode", Podcasts.Episode("g", "Case 360", "Notes", 0, 4843, "https://example.invalid/a.mp3", null, null))
        try {
            show { PodcastsScreen() }
assertReached(reach(), listOf("Discover", "Following", "History", "Search podcasts", "Case 360", "−15", "+30", "Play", "1×", "Close", "True Crime", "Show all"))
            podcastForTests(open = true); settle()
            focusNode(-1, "Close player")   // the selection moves from the page into the player
            assertReached(reach(startAt = "Close player"), listOf("Close player", "Full-screen subtitles", "Subtitles", "Show notes", "Queue",
                "−15s", "Play", "+30s", "Speed", "Trim silence", "Sleep", "CC", "Turn on"))
        } finally { podcastForTests(open = false); setState(PodcastPlayer, "episode", null) }
    }

    @Test fun `the sources after Play - the remote starts on the last one played and reaches the sources, the other places and their sources`() {
        var picked: String? = null; val looked = mutableListOf<List<String>>(); var again = 0; var back = 0
        show { SourceScreen(io.github.sherazi5110.cloudstream.SampleSources.state(), { looked += it.map { p -> p.name } }, { again++ }, { picked = it.name }, { back++ }) }
        rule.mainClock.advanceTimeBy(300); settle()
        assertTrue("starts on the last one: ${focused()}", focused()?.contains("Last played") == true)
        press(Key.DirectionCenter); assertTrue("$picked", picked == "MovieBox 1080p English")
        assertReached(reach(maxNodes = 90), listOf("Back", "Look again", "All", "CloudStreams", "Filter", "MovieBox 4K", "Show all 12", "Search all extensions", "Eclipsia", "ToonBox", "Search all add-ons", "OpenAddon", "Nuvio plugins", "CloudStreams 4K"))
        fun ok(label: String) { assertTrue("no $label", focusNode(-1, focusable(label))); press(Key.DirectionCenter) }
        ok("Search all extensions"); assertTrue("$looked", looked.last().size == 5)
        ok("AnimePark"); assertTrue("$looked", looked.last() == listOf("AnimePark"))
        ok("Look again"); assertTrue(again == 1)
    }

    @Test fun `the sources after Play - the remote waits on Look again and goes to the first source when it comes`() {
        var s by androidx.compose.runtime.mutableStateOf(io.github.sherazi5110.cloudstream.SampleSources.state(searching = true, others = false).let {
            SourceState(it.response, it.playable, true, it.from, emptyList(), it.extensionOf, true, null, it.places, emptyMap(), null) })
        show { SourceScreen(s, {}, {}, {}, {}) }
        rule.mainClock.advanceTimeBy(300); settle()
        assertTrue("waits: ${focused()}", focused()?.contains("Look again") == true)
        s = io.github.sherazi5110.cloudstream.SampleSources.state(others = false).let { SourceState(it.response, it.playable, true, it.from, it.links, it.extensionOf, false, null, it.places, emptyMap(), null) }
        settle(); rule.mainClock.advanceTimeBy(300); settle()
        assertTrue("goes to the first: ${focused()}", focused()?.contains("MovieBox 4K") == true)
    }

    @Test fun `languages in Settings - first and second choice are picked, and change places`() {
        var v by androidx.compose.runtime.mutableStateOf("")
        show { androidx.compose.foundation.layout.Column { PreferredLanguages("Language", v, "Any") { v = it } } }
        fun ok(label: String, nth: Int = 0) { rule.onAllNodes(androidx.compose.ui.test.hasText(label))[nth].performClick(); settle() }
        ok("Hindi"); assertTrue(v, v == "hi")
        ok("English", 1); assertTrue(v, v == "hi,en")
        ok("English"); assertTrue("they change places: $v", v == "en,hi")
        ok("None"); assertTrue(v, v == "en")
        assertReached(reach(maxNodes = 60), listOf("Any", "English", "Hindi", "None"))
        ok("Any"); assertTrue(v, v == "")
    }

    /** A made-up extension with these sources, and Play pressed on its film. */
    private fun pressPlay(start: String, vararg names: String): () -> String {
        val S = io.github.sherazi5110.cloudstream.Settings
        S.playStart = start; S.audioLanguage = "hi,en"; S.preferredQuality = 1080
        val api = object : com.lagradost.cloudstream3.MainAPI() {
            override var name = "Made up ${start} ${names.size}"; override var mainUrl = "https://example.com"
            override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (com.lagradost.cloudstream3.SubtitleFile) -> Unit, callback: (com.lagradost.cloudstream3.utils.ExtractorLink) -> Unit): Boolean {
                names.forEach { n -> callback(com.lagradost.cloudstream3.utils.newExtractorLink(n, n, "https://127.0.0.1:9/$n.mp4") { quality = 1080 }) }
                return true
            }
        }
        val film = kotlinx.coroutines.runBlocking { with(api) { newMovieLoadResponse("Film", "https://example.com/f$start", com.lagradost.cloudstream3.TvType.Movie, "f$start${names.size}") } }
        rule.runOnUiThread { Nav.stack.clear(); Playback.play(api, film, io.github.sherazi5110.cloudstream.Engine.playables(film).first()) }
        val screen = Nav.stack.last() as Screen.Player
        show { PlayerScreen(screen) }
        repeat(25) { Thread.sleep(40); settle() }
        return { rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { n -> n.config.filter { it.key.name in listOf("Text", "ContentDescription") }.map { it.value.toString() } }.joinToString() }
    }

    @Test fun `Play opens the sources, your language on top`() {
        val seen = pressPlay("CHOOSE", "Server Tamil", "Server English", "Server Hindi")()
        assertTrue(seen, "Look again" in seen && seen.indexOf("Server Hindi") in 0 until seen.indexOf("Server English") && seen.indexOf("Server English") < seen.indexOf("Server Tamil"))
    }

    @Test fun `Start in my language - nothing in it, and the sources open`() {
        val seen = pressPlay("LANGUAGE", "Server Tamil", "Server Telugu")()
        assertTrue(seen, "Look again" in seen && "Server Tamil" in seen)
    }

    @Test fun `Start in my language - one in it starts by itself`() {
        val seen = pressPlay("LANGUAGE", "Server Tamil", "Server Hindi")()
        assertTrue(seen, "Look again" !in seen)
    }

    @Test fun `a locked extra asks for the key, a wrong one is told, and Not now changes nothing`() {
        val X = io.github.sherazi5110.cloudstream.Extras
        X.openForTests(false); var used = 0
        try {
            show { Chip("Font", false) { ExtrasUi.use { used++ } }; ExtrasDialog() }
            rule.onNode(androidx.compose.ui.test.hasText("Font")).performClick(); settle(); rule.mainClock.advanceTimeBy(300); settle()
            assertTrue("asks", ExtrasUi.show && used == 0)
            rule.onNode(androidx.compose.ui.test.hasText("Unlock")).performClick(); settle()
            assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasText("isn't right", substring = true)).fetchSemanticsNodes().isNotEmpty() && ExtrasUi.show)
            rule.onNode(androidx.compose.ui.test.hasText("Not now")).performClick(); settle()
            assertTrue("closed", !ExtrasUi.show && used == 0)
            X.openForTests(true)
            rule.onNode(androidx.compose.ui.test.hasText("Font")).performClick(); settle()
            assertTrue("used at once", used == 1 && !ExtrasUi.show)
        } finally { X.openForTests(true) }
    }

    @Test fun `a locked tab shows its lock, its Unlock button takes the remote, and the key opens the page`() {
        val X = io.github.sherazi5110.cloudstream.Extras
        X.openForTests(false)
        try {
            show { LockedTab(Tab.SPORTS) { Chip("Scores", false) {} }; ExtrasDialog() }
            assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasText("Sports is locked")).fetchSemanticsNodes().isNotEmpty())
            assertTrue("the page isn't there", rule.onAllNodes(androidx.compose.ui.test.hasText("Scores")).fetchSemanticsNodes().isEmpty())
            rule.onNode(androidx.compose.ui.test.hasText("Unlock")).performClick(); settle(); assertTrue("asks", ExtrasUi.show)
            X.openForTests(true); ExtrasUi.close(true); settle()
            assertTrue("open", rule.onAllNodes(androidx.compose.ui.test.hasText("Scores")).fetchSemanticsNodes().isNotEmpty())
        } finally { X.openForTests(true) }
    }

    @Test fun `a profile's picture - the remote reaches the people, the colours and the patterns, and each press changes it`() {
        var avatar by androidx.compose.runtime.mutableStateOf("person:p01")
        show { androidx.compose.foundation.layout.Column(Modifier.androidxVerticalScroll()) { AvatarChooser(avatar) { avatar = it } } }
        assertReached(reach(maxNodes = 90), listOf("Person", "Colour", "Pattern", "Surprise me", "Person 1", "Person 35", "Person 70"))
        fun ok(label: String) { assertTrue("no $label", focusNode(-1, label)); press(Key.DirectionCenter) }
        ok("Person 35"); assertTrue(avatar, avatar == "person:p35")
        ok("Colour"); assertReached(reach(startAt = "Colour"), listOf("None", "Colour #ffffff", "Custom…")); ok("Colour #ffffff"); assertTrue(avatar, avatar == "person:p35|#ffffff")
        ok("Pattern"); assertReached(reach(startAt = "Pattern"), listOf("None", "Ajrak", "Kente", "Tulips")); ok("Kente"); assertTrue(avatar, avatar == "person:p35|pattern:kente")
        ok("None"); assertTrue(avatar, avatar == "person:p35")
    }

    @Test fun `podcasts with nothing playing - the filters and the topics`() {
        show { PodcastsScreen() }
assertReached(reach(), listOf("Discover", "Following", "History", "Search podcasts", "All topics", "True Crime", "Comedy", "Show all"))
    }

    @Test fun `podcasts - the remote reaches every list, chooses a topic, saves an episode, and Back leaves the search and the topic first`() {
        val show = Podcasts.Show(1, "Casefile True Crime", "Casefile Presents", null, null, "True Crime"); val other = Podcasts.Show(2, "The Rest Is History", "Goalhanger", null, null, "History")
        val eps = (1..4).map { show to Podcasts.Episode("n$it", "Case 36$it", "Notes", 0, 4843, "https://example.invalid/$it.mp3", null, null) }
        try {
            Podcasts.clearHistory(); eps.take(3).forEach { (s, e) -> Podcasts.saveProgress(s, e, 900_000, 4_843_000) }
            podcastPageForTests(listOf(show, other), eps)
            show { PodcastsScreen() }
            val all = reach()
            for (w in listOf("Resume", "Casefile True Crime", "Follow", "Case 361", "Comedy")) assertTrue("the remote can't reach $w: $all", all.any { it.contains(w) })
            podcastPageForTests(listOf(show, other), eps, topic = "1488"); settle()
            focusNode(-1, "Search podcasts")
            assertReached(reach(startAt = "Search podcasts"), listOf("Discover", "Casefile True Crime", "Follow", "True Crime", "Show all"))
            press(Key.Back); settle()
            podcastPageForTests(listOf(show, other), eps, page = "history"); settle()
            focusNode(-1, "Search podcasts")
            val h = reach(startAt = "Search podcasts")
            for (w in listOf("Clear history", "Case 361", "Save", "Play")) assertTrue("the remote can't reach $w: $h", h.any { it.contains(w) })
            podcastPageForTests(listOf(show, other), eps, query = "case"); settle()
            focusNode(-1, "Close the search")
            val r = reach(startAt = "Close the search")
            for (w in listOf("Casefile True Crime", "Case 362", "Case 364")) assertTrue("the remote can't reach $w: $r", r.any { it.contains(w) })
        } finally { podcastPageForTests(null, null); Podcasts.clearHistory() }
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
        // With the remote: the list of sections is longer than the screen.
        waitFor { focused() != null }   // the screen selects its open section itself, a moment after it opens
        repeat(20) { if (focused() != "General") { focusNode(-1, "General"); Thread.sleep(50) } }
        assertTrue("the list of sections is selected: ${focused()}", focused() == "General")
        val way = mutableListOf(focused())
        while (focused() != "YouTube" && way.size < 30) { press(Key.DirectionDown); way += focused() }
        assertTrue("▼ reaches the YouTube section: $way", focused() == "YouTube")
        press(Key.DirectionCenter)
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

    @Test fun `youtube - the remote reaches the sections, chips, channels and videos, and search opens and closes`() {
        ytOfflineForTests = true
        try {
            fun v(i: Int) = io.github.sherazi5110.cloudstream.yt.Yt.videoItem("vid$i", "Video number $i", "A channel • 1M views", null, 212_000)
            ytHomeForTests(listOf(io.github.sherazi5110.cloudstream.yt.Yt.Row("Live now", (0..5).map(::v), null), io.github.sherazi5110.cloudstream.yt.Yt.Row("Top music", (10..15).map(::v), null),
                io.github.sherazi5110.cloudstream.yt.Yt.Row("", (20..27).map(::v), null)))
            show { YouTubeScreen() }
            val all = reach(startAt = "For you")
            for (w in listOf("Search YouTube", "Following", "History", "Playlists", "All", "Majid Goraya", "Refresh", "Sign in", "Video number 0", "Video number 10", "Video number 20")) assertTrue("the remote can't reach $w: $all", all.any { it.contains(w) })
            for (i in 0 until 12) { if (nodes("For you")) break; press(Key.DirectionUp); settle() }
            focusNode(-1, focusable("Search YouTube")); press(Key.DirectionCenter); settle()
            assertTrue("the search box opens with the selection in it: ${focused()}", fieldFocused())
            press(Key.DirectionRight); assertTrue("▶ reaches the cross: ${focused()}", focused()?.contains("Close the search") == true)
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle()
            assertTrue("Back closes the search", nodes("Following"))
        } finally { ytOfflineForTests = false }
    }

    @Test fun `sports - the tab`() {
        sportsForTests(sportsSample()); show { SportsScreen() }
        reach()
    }

    private fun sportsSample(): List<io.github.sherazi5110.cloudstream.Sports.Match> = (0 until 12).map { i ->
        val now = System.currentTimeMillis(); val st = if (i < 3) "in" else "post"
        io.github.sherazi5110.cloudstream.Sports.Match("$i", "Football", "League ${i / 4}", "Away $i at Home $i", st, if (st == "in") "3$i'" else "FT", now - 100_000L + 1000L * i, null, null,
            listOf(io.github.sherazi5110.cloudstream.Sports.Side("Home $i", "H$i", null, "1", false), io.github.sherazi5110.cloudstream.Sports.Side("Away $i", "A$i", null, "0", false)), emptyList(), sportPath = "soccer", leagueId = "l${i / 4}")
    }

    @Test fun `sports - up and down pick the match beside the list, right goes to Watch, left comes back`() {
        sportsForTests(sportsSample()); show { SportsScreen() }
        focusNode(-1, focusable("3").let { rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().map(::name).first { n -> n.contains("30'") } }); settle()
        assertTrue("the first live match: ${sportsPickedForTests?.id}", sportsPickedForTests?.id == "0")
        press(Key.DirectionDown); assertTrue("↓ picks the next: ${sportsPickedForTests?.id}", sportsPickedForTests?.id == "1")
        press(Key.DirectionRight); assertTrue("→ goes to Watch live: ${focused()}", focused()?.contains("Watch live") == true)
        press(Key.DirectionLeft); assertTrue("← comes back to the match: ${focused()}", focused()?.contains("31'") == true && sportsPickedForTests?.id == "1")
        press(Key.DirectionDown); press(Key.DirectionDown); assertTrue("a finished one: ${sportsPickedForTests?.id}", sportsPickedForTests?.finished == true)
        val was = sportsPickedForTests?.id
        press(Key.DirectionCenter); assertTrue("OK goes to its highlights: ${focused()}", focused()?.contains("Watch highlights") == true)
        press(Key.DirectionLeft); assertTrue("still the same match", sportsPickedForTests?.id == was)
    }

    @Test fun `sports - teams, tables and highlights`() {
        val m = sportsSample()
        SportsFavourites.setForTests(setOf("l1"), setOf("Home 1"))
        sportsForTests(m, page = SportsPage.TEAMS); show { SportsScreen() }; reach()
        rule.runOnUiThread { sportsForTests(m, page = SportsPage.TABLES, table = listOf(io.github.sherazi5110.cloudstream.Sports.Table("", listOf("P", "Pts"), (1..20).map { io.github.sherazi5110.cloudstream.Sports.TableRow(it, io.github.sherazi5110.cloudstream.Sports.Side("Team $it", "T$it", null, null, false), listOf("1", "3")) }))) }; settle(); reach()
        clipsForTests = listOf(io.github.sherazi5110.cloudstream.SportsHighlights.Clip(ytItem(), true, 9))
        try {
            rule.runOnUiThread { sportsForTests(m, page = SportsPage.CLIPS) }; settle(); reach()
            rule.runOnUiThread { sportsForTests(m, page = SportsPage.CLIPS, clip = m[5]) }; settle(); reach()
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle()
            assertTrue("Back: the highlights page", nodes("My teams"))
        } finally { clipsForTests = null; SportsFavourites.setForTests(emptySet(), emptySet()) }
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
            // (Up next has a Retry too, and shows it sooner.)
            fun failed() = rule.onAllNodes(androidx.compose.ui.test.hasText("Report")).fetchSemanticsNodes().isNotEmpty()
            while (System.currentTimeMillis() < until && !failed()) { Thread.sleep(500); settle() }
            if (failed())
                assertReached(reach(), listOf("Retry", "Report", "Quality"))
        } finally { YtSession.close() }
    }

    @Test fun `youtube watch page - comments open - their buttons, each comment and the Up next row, then closed again`() {
        var open by mutableStateOf(false)
        val side = io.github.sherazi5110.cloudstream.testYtSide
        val comments = io.github.sherazi5110.cloudstream.testYtComments()
        show {
            YtWatchLayout(true, Modifier, { m -> Box(m.fillMaxWidth().heightIn(max = 200.dp)) { androidx.compose.material3.Text("video") } }, { Chip("Like", false) {} }, side, comments, open, { open = it }, {})
        }
        assertReached(reach(), listOf("Like", "Comments", "All", "New to you", "Second video"))
        rule.onAllNodes(androidx.compose.ui.test.hasText("26K", substring = true).and(hasClickAction())).onFirst().performClick(); settle()
        assertTrue("the comments are open", open)
        assertReached(reach(), listOf("Like", "Top", "Newest", "Close comments", "@longwriter", "Hide replies", "1 reply", "New to you", "Second video"))
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Close comments")).onFirst().performClick(); settle()
        assertTrue("closed", !open)
        assertTrue("the selection isn't lost with them", selected() != null)
    }

    @Test fun `youtube comments with the remote alone - replies, a long one read to its end, and on through all of them`() {
        var open by mutableStateOf(false)
        val comments = io.github.sherazi5110.cloudstream.manyYtComments()
        kotlinx.coroutines.MainScope().launch { comments.load("part0") }; waitFor { comments.list.size == 20 }
        show { Box(Modifier.heightIn(max = 460.dp)) {
            YtWatchLayout(true, Modifier, { m -> Box(m.fillMaxWidth().heightIn(max = 200.dp)) { androidx.compose.material3.Text("video") } }, { Chip("Like", false) {} },
                io.github.sherazi5110.cloudstream.testYtSide, comments, open, { open = it }, {})
        } }
        assertTrue("the card under the video can be selected", focusNode(-1, focusable("26K")))
        press(Key.DirectionCenter)
        waitFor { focused()?.contains("@user0 ") == true }
        assertTrue("the first comment is selected: ${focused()}", focused()?.contains("@user0 ") == true)
        // OK opens its replies; they come right under it, and the rest of them on asking.
        press(Key.DirectionCenter); waitFor { nodes("Answer number 3") }
        val way = mutableListOf(focused())
        fun down(times: Int = 1) = repeat(times) { press(Key.DirectionDown); rule.mainClock.advanceTimeBy(400); settle(); way += focused() }
        for (i in 0 until 12) { if (focused()?.contains("More replies") == true) break; down() }
        for (w in listOf("Hide replies", "Answer number 0", "Answer number 3", "More replies")) assertTrue("▼ reaches $w: $way", way.any { it?.contains(w) == true })
        press(Key.DirectionCenter); waitFor { comments.replies.values.single().size == 7 }
        assertTrue("all of the thread", comments.replies.values.single().size == 7)
        assertTrue("the selection isn't lost with the button: ${focused()}", selected() != null)
        // A thread whose size YouTube doesn't say opens too.
        way.clear(); for (i in 0 until 20) { if (focused()?.contains("@user3 ") == true) break; down() }
        assertTrue("▼ reaches the fourth comment: $way", focused()?.contains("@user3 ") == true)
        press(Key.DirectionCenter); waitFor { comments.replies.size == 2 && comments.replies.values.none { it.isEmpty() } }
        assertTrue("its replies: ${comments.replies.keys}", comments.replies.size == 2)
        // One that's taller than the panel: ▼ scrolls through it before it moves on.
        way.clear(); for (i in 0 until 10) { if (focused()?.contains("@user4 ") == true) break; down() }
        var steps = 0
        while (focused()?.contains("@user4 ") == true && steps < 40) { down(); steps++ }
        assertTrue("▼ went through the tall comment in $steps steps", steps in 3..12)
        assertTrue("and on to the next: ${focused()}", focused()?.contains("@user5 ") == true)
        steps = 0
        while (focused()?.contains("@user5 ") == true || focused()?.contains("@user4 ") == true) { press(Key.DirectionUp); rule.mainClock.advanceTimeBy(400); settle(); if (++steps > 40) break }
        assertTrue("▲ goes back over it: $steps", steps in 2..14)
        // All the way down: the next parts load by themselves.
        way.clear(); for (i in 0 until 120) { if (focused()?.contains("@user59 ") == true) break; down() }
        assertTrue("▼ reaches the last of the 60: ${way.takeLast(4)}", focused()?.contains("@user59 ") == true)
        assertTrue("each comment once: ${comments.list.size}", comments.list.size == 60)
    }
    @Test fun `youtube comments opened before they've arrived - the selection waits on the close button, then goes to the first one`() {
        var open by mutableStateOf(false)
        val comments = io.github.sherazi5110.cloudstream.manyYtComments()
        show {
            YtWatchLayout(true, Modifier, { m -> Box(m.fillMaxWidth().heightIn(max = 200.dp)) { androidx.compose.material3.Text("video") } }, { Chip("Like", false) {} },
                io.github.sherazi5110.cloudstream.testYtSide, comments, open, { open = it }, {})
        }
        assertTrue("the card under the video can be selected", focusNode(-1, focusable("26K")))
        press(Key.DirectionCenter); settle()
        assertTrue("on the close button while they load: ${focused()}", focused()?.contains("Close comments") == true)
        kotlinx.coroutines.MainScope().launch { comments.load("part0") }; waitFor { comments.list.size == 20 }
        waitFor { focused()?.contains("@user0 ") == true }
        assertTrue("then the first comment: ${focused()}", focused()?.contains("@user0 ") == true)
        // The order changes: the selection stays on the button that did it.
        assertTrue(focusNode(-1, focusable("Newest"))); press(Key.DirectionCenter); settle()
        kotlinx.coroutines.MainScope().launch { comments.load("part0") }; waitFor { comments.list.size == 20 }; settle()
        assertTrue("still on Newest: ${focused()}", focused()?.contains("Newest") == true)
        // OK on the close button puts Up next back.
        assertTrue(focusNode(-1, focusable("Close comments"))); press(Key.DirectionCenter); settle()
        assertTrue("closed", !open && selected() != null)
    }
    @Test fun `the slow internet message goes away by itself, but not from under the remote`() {
        var shown by androidx.compose.runtime.mutableStateOf(true); var opened = ""
        rule.mainClock.autoAdvance = false
        fun later(ms: Long) { rule.mainClock.advanceTimeBy(ms); shadowOf(Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeByFrame() }
        fun on(button: String) = rule.onNode(SemanticsMatcher(button) { name(it) == button } and hasClickAction())
        fun select(button: String) { on(button).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus) }
        try {
            rule.setContent { CloudStreamTheme { androidx.compose.foundation.layout.Column {
                PillButton("Play", null) { }
                SlowNotice(shown, androidx.compose.ui.Modifier, onHide = { shown = false }, onQuality = { opened = "quality" }, onSources = { opened = "sources" })
            } } }
            later(7_000); assertTrue("it shows long enough to read", shown && nodes("too slow for this video"))
            later(2_000); assertTrue("gone by itself", !shown && !nodes("too slow for this video"))
            // The remote on one of its buttons: it stays, and the button works.
            shown = true; later(1_000)
            select("Sources"); later(20_000)
            assertTrue("it stays while the remote is on it: ${focused()}", shown && focused() == "Sources")
            select("Play"); later(7_000); assertTrue("not at once after leaving it", shown)
            later(2_000); assertTrue("gone after leaving it", !shown && !nodes("too slow for this video"))
            // Hidden by its own button, it goes away by itself the next time too.
            shown = true; later(1_000)
            select("Sources"); on("Sources").performKeyInput { pressKey(Key.DirectionCenter) }; later(1_000)
            assertTrue("Sources opens: $opened", opened == "sources" && !shown)
            shown = true; later(1_000); assertTrue("it shows again", nodes("too slow for this video")); later(9_000); assertTrue("gone by itself again", !shown)
        } finally { rule.mainClock.autoAdvance = true }
    }

    @Test fun `the record player's arm - onto the record on play, along with the song, off it on pause`() {
        val song = Music.Track("song", "A song", "Someone", null, 200)
        fun music(at: Long, on: Boolean) { Music.showForTests(song, emptyList(), at, emptyList(), emptyList(), on = on); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        // The record turns as long as it plays: the clock is moved by hand.
        rule.mainClock.autoAdvance = false
        fun later(ms: Long) { rule.mainClock.advanceTimeBy(ms); shadowOf(Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeByFrame() }
        try {
            music(0, false)
            val arm = Tonearm(false, 0f)
            rule.setContent { CloudStreamTheme { Turntable(null, androidx.compose.ui.Modifier, arm) } }
            later(500); assertTrue("on its rest: ${arm.angle.value}", arm.angle.value == 0f)
            music(0, true); later(400)
            assertTrue("lifted and on its way: ${arm.angle.value}, ${arm.lift.value}", arm.lift.value > 0.9f && arm.angle.value < Deck.FIRST)
            later(1500); assertTrue("down at the record's edge: ${arm.angle.value}, ${arm.lift.value}", kotlin.math.abs(arm.angle.value - Deck.FIRST) < 0.1f && arm.lift.value == 0f)
            music(3_000, true); later(300); assertTrue("it creeps on: ${arm.angle.value}, ${arm.lift.value}", arm.angle.value > Deck.FIRST + 0.2f && arm.lift.value == 0f)
            music(150_000, true); later(1500); assertTrue("a jump in the song: ${arm.angle.value}", kotlin.math.abs(arm.angle.value - Deck.angle(0.75f)) < 0.1f)
            music(150_000, false); later(1800); assertTrue("back on its rest: ${arm.angle.value}, ${arm.lift.value}", arm.angle.value == 0f && arm.lift.value == 0f)
            // Pressed again before it's back: it turns round.
            music(150_000, true); later(600); music(150_000, false); later(500); music(150_000, true); later(2000)
            assertTrue("on the record after quick presses: ${arm.angle.value}, ${arm.lift.value}", kotlin.math.abs(arm.angle.value - Deck.angle(0.75f)) < 0.1f && arm.lift.value == 0f)
        } finally { rule.mainClock.autoAdvance = true; Music.showForTests(null, emptyList(), 0, emptyList(), emptyList()) }
    }

    @Test fun `a song without lyrics - added with the remote and a phone, shown, changed and removed`() {
        val song = Music.Track("https://www.youtube.com/watch?v=lyricssong1", "A song", "Someone", null, 1776)
        val lyrics = "1\n00:00:20,000 --> 00:00:35,000\nحیدریَم قلندر مست\n\n2\n00:00:49,000 --> 00:01:30,000\nجے پیدا نہ ہوندے علی کعبے اندر\nتے اللہ دے گھر وچ عبادت نہ ہوندی"
        io.github.sherazi5110.cloudstream.Lyrics.clearForTests()
        io.github.sherazi5110.cloudstream.Lyrics.putForTests(song.url, emptyList())
        PhoneLink.testAddress = java.net.InetAddress.getByName("127.0.0.1"); PhoneLink.fixedCode = "4821"
        io.github.sherazi5110.cloudstream.Settings.musicSetupDone = true
        // Sharing is tested on its own (LyricsTest): here nothing is sent.
        io.github.sherazi5110.cloudstream.Lyrics.sharing = false
        fun send(text: String): Pair<Int, String> {
            var out: Pair<Int, String>? = null
            val base = PhoneLink.address!!
            Thread {
                val c = java.net.URL("$base/send").openConnection() as java.net.HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.outputStream.use { it.write(org.json.JSONObject().put("code", "4821").put("text", text).toString().toByteArray()) }
                out = c.responseCode to (if (c.responseCode < 400) c.inputStream else c.errorStream).use { it.readBytes().decodeToString() }
            }.start()
            val end = System.currentTimeMillis() + 5_000
            while (out == null && System.currentTimeMillis() < end) { Thread.sleep(30); settle() }
            settle(); return out ?: error("the TV didn't answer")
        }
        fun until(what: String, test: () -> Boolean) { val end = System.currentTimeMillis() + 5_000; while (!test()) { if (System.currentTimeMillis() > end) error("never: $what (on ${focused()})"); Thread.sleep(50); rule.mainClock.advanceTimeBy(300); settle() } }
        /** In the pop-up: presses [keys] until [name] is selected. */
        fun go(name: String, key: Key) { repeat(12) { if (selected()?.let(::name)?.contains(name) == true) return; press(key, selected()?.id) }; error("the remote can't get to $name (on ${selected()?.let(::name)})") }
        try {
            Music.showForTests(song, listOf(song), 60_000, emptyList(), emptyList(), on = false)
            MusicUi.playerOpen = true; MusicUi.playerTab = "lyrics"
            show { MusicScreen() }
            assertTrue(nodes("No synced lyrics found for this song"))
            // Along the tabs to the pencil, and down to the button. (Not up to the timeline: seeking needs a real player.)
            focusNode(-1, focusable("LYRICS"))
            for (w in listOf("UP NEXT", "INFO", "Add or change lyrics")) { press(Key.DirectionRight); assertTrue("▶ to $w: ${focused()}", focused() == w) }
            press(Key.DirectionDown); assertTrue("▼ to the button: ${focused()}", focused() == "Add lyrics")
            press(Key.DirectionCenter)
            assertTrue("the window with the QR code", nodes("Scan the code with your phone") && nodes("4821") && PhoneLink.running)
            // Not lyrics: the phone is told so.
            assertTrue(send("12345").let { it.first == 400 && "No lyrics" in it.second })
            assertTrue(send(lyrics).let { it.first == 200 && "2 lines with times" in it.second })
            until("the lyrics that came") { nodes("2 lines with times, 0:20 to 1:30") }
            go("Share with other listeners", Key.DirectionDown); press(Key.DirectionDown, selected()?.id); go("Save", Key.DirectionRight)
            press(Key.DirectionCenter, selected()?.id)
            until("the song's lyrics") { nodes("حیدریَم قلندر مست") && nodes("تے اللہ دے گھر") && !nodes("No synced lyrics") }
            assertTrue("it stopped listening", !PhoneLink.running)
            assertTrue(io.github.sherazi5110.cloudstream.Lyrics.own(song.url) == lyrics)
            focusNode(-1, focusable("LYRICS")); press(Key.DirectionDown); assertTrue("▼ to the lines: ${focused()}", focused()?.contains("حیدریَم") == true)
            repeat(2) { press(Key.DirectionDown) }; assertTrue("▼ along the lines: ${focused()}", focused()?.contains("تے اللہ") == true)
            repeat(3) { press(Key.DirectionUp) }; assertTrue("▲ back to the tabs: ${focused()}", focused() in listOf("LYRICS", "UP NEXT", "INFO", "Add or change lyrics"))
            // Removed again.
            focusNode(-1, focusable("Add or change lyrics")); press(Key.DirectionCenter)
            assertTrue(nodes("Your lyrics"))
            go("Cancel", Key.DirectionDown); go("Remove", Key.DirectionLeft); press(Key.DirectionCenter, selected()?.id)
            until("none again") { nodes("No synced lyrics found for this song") }
        } finally {
            MusicUi.lyricsFor = null; MusicUi.playerOpen = false; Music.showForTests(null, emptyList(), 0, emptyList(), emptyList())
            PhoneLink.stop(); PhoneLink.testAddress = null; PhoneLink.fixedCode = null; io.github.sherazi5110.cloudstream.Lyrics.clearForTests()
        }
    }

    @Test fun `the lyrics animation is chosen with the remote in the music settings`() {
        val settings = io.github.sherazi5110.cloudstream.Settings
        settings.lyricsMotion = LyricsMotion.FILL
        Music.presetsForTests = listOf("Flat", "Rock")
        try {
            show { SettingsPageScreen(Screen.SettingsPage("MUSIC")) }
            // Only up and down on the rows beside it: changing those needs a real player.
            focusNode(-1, focusable("Track transition"))
            for ((k, w) in listOf(Key.DirectionDown to "Lyrics animation", Key.DirectionDown to "Playback speed", Key.DirectionUp to "Lyrics animation")) {
                press(k); assertTrue("$w (on ${focused()})", focused()?.contains(w) == true)
            }
            assertTrue(nodes("گیت کے بول") && nodes("This is how the words light up"))
            for (m in LyricsMotion.entries.drop(1)) {
                press(Key.DirectionRight)
                assertTrue("▶ to ${m.title} (is ${settings.lyricsMotion})", settings.lyricsMotion == m && nodes(m.about))
            }
            repeat(2) { press(Key.DirectionLeft) }
            assertTrue(settings.lyricsMotion == LyricsMotion.SLIDE && focused()?.contains("Lyrics animation") == true)
        } finally { settings.lyricsMotion = LyricsMotion.FILL; Music.presetsForTests = null }
    }

    @Test fun `a youtube channel's page with the remote alone - its tabs, videos, Shorts, posts, search and Back`() {
        ytOfflineForTests = true
        try {
            val page = io.github.sherazi5110.cloudstream.testYtChannel()
            ytChannelForTests(page)
            show { YouTubeScreen() }
            assertTrue("not \"Nothing here\"", nodes("666K subscribers") && !nodes("Nothing here"))
            val all = reach(startAt = "Subscribe")
            for (w in listOf("Search this channel", "Posts", "Sort", "Subscribe", "Shorts", "Podcast season 2", "Politics")) assertTrue("the remote can't reach $w: $all", all.any { it.contains(w) })
            // Down from Subscribe: the tabs, then the videos, to the last of them.
            fun top() { for (i in 0 until 40) { if (nodes("666K subscribers")) break; press(Key.DirectionUp); rule.mainClock.advanceTimeBy(400); settle() }; assertTrue("▲ comes back up: ${focused()}", nodes("666K subscribers")) }
            top()
            focusNode(-1, focusable("Subscribe"))
            press(Key.DirectionDown); assertTrue("▼ goes to the tabs: ${focused()}", focused() in listOf("Videos", "Shorts", "Podcast season 2", "Politics"))
            press(Key.DirectionDown); assertTrue("▼ goes to the videos: ${focused()}", focused()?.contains("Video number") == true || focused()?.contains(":") == true)
            val seen = HashSet<String?>()
            repeat(14) { press(Key.DirectionDown); rule.mainClock.advanceTimeBy(400); settle(); assertTrue("the selection is lost", selected() != null); seen += focused() }
            assertTrue("▼ scrolls through the videos: $seen", nodes("Video number 29 "))
            top()
            // Its Shorts, by OK on their tab; the selection stays on the tab.
            focusNode(-1, focusable("Shorts")); press(Key.DirectionCenter); settle()
            assertTrue("the Shorts show", nodes("Short number 0") && !nodes("Video number 0 "))
            assertTrue("the selection stays: ${focused()}", focused()?.contains("Shorts") == true)
            press(Key.DirectionDown); assertTrue("▼ goes to a Short: ${focused()}", selected() != null && focused()?.contains("Shorts") != true)
            top()
            focusNode(-1, focusable("Posts")); press(Key.DirectionCenter); settle()
            assertTrue("the posts show", nodes("Post number 1"))
            for (i in 0 until 8) { if (focused()?.contains("3 days ago") == true) break; press(Key.DirectionDown); rule.mainClock.advanceTimeBy(400); settle() }
            assertTrue("▼ reaches the last post: ${focused()}", focused()?.contains("3 days ago") == true)
            // Search opens a box of its own; Back closes it, and the next Back the page.
            focusNode(-1, focusable("Search this channel")); press(Key.DirectionCenter); settle()
            assertTrue("the search box", nodes("Search TDP Fyp"))
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle()
        } finally { ytOfflineForTests = false }
    }

    private fun nodes(text: String) = rule.onAllNodes(androidx.compose.ui.test.hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun focusable(part: String) = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().map(::name).first { it.contains(part) }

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
        podcastForTests(open = true)
        try {
            show { PodcastsScreen() }
            assertReached(reach(startAt = "Queue"), listOf("Queue", "Case 361", "Remove Case 361"))
        } finally { podcastForTests(open = false); PodcastPlayer.dequeue(e2); setState(ui, "dockTab", "subtitles"); setState(PodcastPlayer, "episode", null) }
    }

    @Test fun `extensions - the buttons at the top`() {
        show { ExtensionsScreen() }
        assertReached(reach(), listOf("Add repository", "Add from phone"))
    }

    @Test fun `stremio add-ons - everything is reached with the remote`() {
        val prefs = rule.activity.applicationContext.getSharedPreferences("stremio_addons", 0)
        prefs.edit().putString("addons", """[{"url":"https://a.example/manifest.json","manifest":{"id":"a","name":"Addon A","types":["movie"],"resources":["stream"],"catalogs":[]}}]""").commit()
        try {
            show { ExtensionsScreen() }
            val tab = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().first { name(it) == "Stremio add-ons" }
            focusNode(tab.id, name(tab)); press(Key.DirectionCenter)
            assertReached(reach(), listOf("CloudStream extensions", "Nuvio plugins", "Import from my Stremio account", "Add from phone", "https", "Install", "Remove"))
        } finally { prefs.edit().clear().commit() }
    }

    @Test fun `nuvio plugins with the remote - the box, a repository opened and closed, each plugin's switch`() {
        val prefs = rule.activity.applicationContext.getSharedPreferences("nuvio_plugins", 0)
        fun repo(n: Int) = """{"url":"https://r$n.example/manifest.json","name":"Repo $n","plugins":[{"id":"a","name":"Alpha $n","version":"1","filename":"a.js"},
            {"id":"b","name":"Beta $n","version":"1","filename":"b.js","enabled":false}]}"""
        prefs.edit().putString("repos", "[${repo(1)},${repo(2)}]").commit()
        try {
            show { ExtensionsScreen() }
            val tab = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().first { name(it) == "Nuvio plugins" }
            focusNode(tab.id, name(tab)); press(Key.DirectionCenter)
            fun repos() = io.github.sherazi5110.cloudstream.NuvioPlugins.repos()
            fun select(part: String) { val n = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().first { name(it).contains(part) }; assertTrue(part, focusNode(n.id, name(n))) }
            assertReached(reach(), listOf("Add", "Add from phone", "Repo 1", "Repo 2", "Update", "Remove", "All plugins of Repo 1", "All plugins of Repo 2"))
            assertTrue("closed while there are two", !nodes("Beta 2"))
            select("Repo 2"); press(Key.DirectionCenter)
            assertTrue("opened", nodes("Beta 2") && !nodes("Beta 1"))
            assertReached(reach(), listOf("Alpha 2", "Beta 2"))
            select("Beta 2"); press(Key.DirectionCenter)
            org.junit.Assert.assertEquals(listOf(true, true), repos()[1].plugins.map { it.enabled })
            assertTrue("the selection stays on the switch: ${focused()}", focused()?.contains("Beta 2") == true)
            select("All plugins of Repo 2"); press(Key.DirectionCenter)
            assertTrue("switched off, and its plugins put away", !repos()[1].enabled && !nodes("Beta 2"))
            assertTrue("the selection stays: ${focused()}", focused()?.contains("All plugins of Repo 2") == true)
        } finally { prefs.edit().clear().commit() }
    }

    // ---------------------------------------------------------------- a title page's cast

    private val trail = mutableListOf<String>()
    private fun go(key: Key): String? { press(key); return focused().also { trail += "$key→$it" } }
    private fun shown(text: String) = rule.onAllNodes(androidx.compose.ui.test.hasText(text, substring = true)).fetchSemanticsNodes()
        .any { n -> n.boundsInRoot.height > 0f && n.boundsInRoot.top < rule.onRoot().fetchSemanticsNode().boundsInRoot.bottom && n.boundsInRoot.bottom > 0f }

    /** A title page for a fake extension's title, as an extension answers it (cast with and without photos). */
    private fun showTitle(series: Boolean): String {
        val api = object : com.lagradost.cloudstream3.MainAPI() { override var name = "FakeExt"; override var mainUrl = "https://fake.example" }
        com.lagradost.cloudstream3.APIHolder.allProviders.removeAll { it.name == api.name }
        com.lagradost.cloudstream3.APIHolder.allProviders.add(api)
        val url = "https://fake.example/title"
        val cast = listOf(
            com.lagradost.cloudstream3.ActorData(com.lagradost.cloudstream3.Actor("Ana Photo", "https://fake.example/ana.jpg"), roleString = "Lead"),
            com.lagradost.cloudstream3.ActorData(com.lagradost.cloudstream3.Actor("Bo Nophoto", null)),
            com.lagradost.cloudstream3.ActorData(com.lagradost.cloudstream3.Actor("Cy Blank", "null")),
        )
        val recs = listOf(api.newMovieSearchResponse("Rec One", "https://fake.example/r1", com.lagradost.cloudstream3.TvType.Movie),
            api.newMovieSearchResponse("Rec Two", "https://fake.example/r2", com.lagradost.cloudstream3.TvType.Movie))
        val r: com.lagradost.cloudstream3.LoadResponse = kotlinx.coroutines.runBlocking {
            if (series) api.newTvSeriesLoadResponse("Fake Show", url, com.lagradost.cloudstream3.TvType.TvSeries,
                (1..3).map { n -> api.newEpisode("ep$n") { this.season = 1; this.episode = n; this.name = "Episode $n" } }) { this.actors = cast; this.recommendations = recs }
            else api.newMovieLoadResponse("Fake Movie", url, com.lagradost.cloudstream3.TvType.Movie, "m") { this.actors = cast; this.recommendations = recs }
        }
        @Suppress("UNCHECKED_CAST")
        (io.github.sherazi5110.cloudstream.Titles::class.java.getDeclaredField("cache").apply { isAccessible = true }
            .get(io.github.sherazi5110.cloudstream.Titles) as MutableMap<String, com.lagradost.cloudstream3.LoadResponse>)["${api.name}|$url"] = r
        show { DetailsScreen(Screen.Details(api.name, url, r.name, null)) }
        return api.name
    }
    private fun dropFake(name: String) { com.lagradost.cloudstream3.APIHolder.allProviders.removeAll { it.name == name } }
    private val castNames = listOf("Ana Photo", "Bo Nophoto", "Cy Blank")
    private fun inCast(n: String?) = n != null && castNames.any { n.contains(it) }

    /**
     * The cast is only to look at: ▼ from the buttons goes past it (through the section chips) straight to [below],
     * the page showing the cast on the way; ▲ comes back up past it. Never selected, never a dead end.
     */
    private fun pastCast(below: String) {
        trail.clear()
        // (Robolectric's window may not take the page's own first selection: select Play as the page does.)
        if (focused() == null) rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().firstOrNull { name(it).contains("Play") }
            ?.let { focusNode(it.id, name(it)) }
        assertTrue("Play is selected first: ${focused()}\n${clickable()}", focused()?.contains("Play") == true)
        assertTrue("the cast cards aren't buttons: ${clickable()}", clickable().none(::inCast))
        var f: String? = null
        var castSeen = false
        for (i in 0 until 5) {
            f = go(Key.DirectionDown)
            // On the way (and once on the row below it) the cast shows: the page scrolled over it, not past it unseen.
            castSeen = castSeen || shown("Ana Photo") && i > 0
            assertTrue("the cast got the selection: $trail", !inCast(f))
            if (f?.contains(below) == true) break
        }
        assertTrue("▼ never reached $below: $trail", f?.contains(below) == true)
        assertTrue("the page scrolled the cast into view on the way down: $trail", castSeen && shown("Ana Photo"))
        var up: String? = null
        for (i in 0 until 5) {
            up = go(Key.DirectionUp)
            assertTrue("the cast got the selection: $trail", !inCast(up))
            if (up?.contains("Play") == true || up?.contains("Sources") == true) break
        }
        assertTrue("▲ goes back up past the cast to the buttons: $trail", up?.contains("Play") == true || up?.contains("Sources") == true)
    }

    @Test fun `title page - the remote goes past the cast (movie)`() {
        val n = showTitle(series = false)
        try { pastCast("Rec One") } finally { dropFake(n) }
    }

    @Test fun `title page - the remote goes past the cast (series)`() {
        val n = showTitle(series = true)
        try { pastCast("Episode 1") } finally { dropFake(n) }
    }

    // ---------------------------------------------------------------- the Search tab's box

    private fun field(): SemanticsNode? = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).fetchSemanticsNodes().firstOrNull()
    private fun fieldFocused(): Boolean = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText).and(isFocused())).fetchSemanticsNodes().isNotEmpty()
    private fun inTopBar(n: String?) = n != null && (n in Tab.entries.map { it.label })
    private fun waitFor(what: () -> Boolean) { val until = System.currentTimeMillis() + 10_000; while (!what() && System.currentTimeMillis() < until) { Thread.sleep(50); settle() } }

    /** The Search tab as the app draws it on a TV: the top bar over the page, Back going Home from the tab. */
    private fun showSearch(results: List<String> = emptyList()): String {
        val api = object : com.lagradost.cloudstream3.MainAPI() {
            override var name = "FakeFind"; override var mainUrl = "https://fake.example"
            override suspend fun search(query: String): List<com.lagradost.cloudstream3.SearchResponse> =
                results.map { newMovieSearchResponse(it, "https://fake.example/${it.hashCode()}", com.lagradost.cloudstream3.TvType.Movie) }
        }
        com.lagradost.cloudstream3.APIHolder.allProviders.removeAll { it.name == api.name }
        com.lagradost.cloudstream3.APIHolder.allProviders.add(api)
        Nav.select(Tab.SEARCH); Nav.searchQuery = ""; Nav.searchSubmitted = ""; SearchMemory.forget()
        show {
            androidx.activity.compose.BackHandler(enabled = Nav.tab != Tab.HOME) { Nav.back() }
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().padding(top = TopNavHeight)) { if (Nav.tab == Tab.SEARCH) SearchScreen() }
                TopNav(Modifier.align(androidx.compose.ui.Alignment.TopCenter))
            }
        }
        return api.name
    }
    private val realSuggestions = searchSuggestions
    private fun endSearch(name: String) {
        dropFake(name); Nav.searchQuery = ""; Nav.searchSubmitted = ""; Nav.tab = Tab.HOME; searchSuggestions = realSuggestions
        io.github.sherazi5110.cloudstream.SearchHistory.clear()
    }
    private fun selectTopBar() {
        val n = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().first { name(it) == "Home" }
        assertTrue("the top bar's Home tab can be selected", focusNode(n.id, "Home"))
    }

    @Test fun `search - down from the top bar reaches the box, down and up leave it and come back`() {
        io.github.sherazi5110.cloudstream.SearchHistory.clear()
        io.github.sherazi5110.cloudstream.SearchHistory.add("Frieren")
        val n = showSearch()
        try {
            trail.clear()
            selectTopBar()
            go(Key.DirectionDown)
            assertTrue("▼ from the top bar selects the search box: $trail", fieldFocused())
            // OK: the keyboard opens; the box keeps the selection.
            press(Key.DirectionCenter)
            assertTrue("OK keeps the box selected", fieldFocused())
            val imm = rule.activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            assertTrue("OK opens the keyboard", shadowOf(imm).isSoftInputVisible)
            val below = go(Key.DirectionDown)
            assertTrue("▼ leaves the box for the \"Search in\" button under it: $trail", !fieldFocused() && below == "All extensions")
            var f: String? = below
            for (i in 0 until 3) { if (f?.contains("Frieren") == true) break; f = go(Key.DirectionDown) }
            assertTrue("▼ reaches the recent search: $trail", f?.contains("Frieren") == true)
            for (i in 0 until 4) { if (fieldFocused()) break; go(Key.DirectionUp) }
            assertTrue("▲ comes back to the box: $trail", fieldFocused())
            go(Key.DirectionUp)
            assertTrue("▲ from the box goes to the top bar: $trail", inTopBar(focused()))
        } finally { endSearch(n) }
    }

    @Test fun `search - back from the list below goes to the box, then leaves Search`() {
        io.github.sherazi5110.cloudstream.SearchHistory.clear()
        io.github.sherazi5110.cloudstream.SearchHistory.add("Frieren")
        val n = showSearch()
        try {
            val recent = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().first { name(it).contains("Frieren") && !name(it).startsWith("Remove") }
            assertTrue(focusNode(recent.id, name(recent)))
            press(Key.Back)
            assertTrue("Back from the list selects the box: ${focused()}", fieldFocused())
            assertTrue("still on Search", Nav.tab == Tab.SEARCH)
            press(Key.Back)
            assertTrue("Back again leaves Search: ${Nav.tab}", Nav.tab == Tab.HOME)
        } finally { endSearch(n) }
    }

    @Test fun `search - the keyboard's Search shows the results and selects the first`() {
        val n = showSearch(listOf("Found One", "Found Two"))
        try {
            selectTopBar(); go(Key.DirectionDown)
            assertTrue("the box is selected: $trail", fieldFocused())
            rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).onFirst().performTextReplacement("found")
            settle()
            rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).onFirst().performImeAction()
            settle()
            waitFor { focused()?.contains("Found One") == true || rule.onAllNodes(androidx.compose.ui.test.hasText("Found One")).fetchSemanticsNodes().isNotEmpty() && focused() != null && !fieldFocused() }
            waitFor { focused()?.contains("Found One") == true }
            assertTrue("the search ran", Nav.searchSubmitted == "found")
            assertTrue("the first result is selected (not the box, not the top bar): ${focused()}", focused()?.contains("Found One") == true)
            press(Key.Back)
            assertTrue("Back from the results selects the box: ${focused()}", fieldFocused())
        } finally { endSearch(n) }
    }

    @Test fun `search - suggestions are reached with the remote and OK searches`() {
        searchSuggestions = { q -> listOf("$q: Beyond Journey", "$q Season 2") }
        val n = showSearch(listOf("Found One"))
        try {
            selectTopBar(); go(Key.DirectionDown)
            assertTrue("the box is selected: $trail", fieldFocused())
            rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).onFirst().performTextReplacement("Frieren")
            waitFor { rule.onAllNodes(androidx.compose.ui.test.hasText("Frieren: Beyond Journey")).fetchSemanticsNodes().isNotEmpty() }
            var f: String? = null
            for (i in 0 until 3) { f = go(Key.DirectionDown); if (f?.contains("Beyond Journey") == true) break }
            assertTrue("▼ reaches the first suggestion: $trail", f?.contains("Beyond Journey") == true)
            assertTrue("▼ to the next one: $trail", go(Key.DirectionDown)?.contains("Season 2") == true)
            press(Key.DirectionCenter)
            assertTrue("OK searches the suggestion: ${Nav.searchSubmitted}", Nav.searchSubmitted == "Frieren Season 2")
            waitFor { focused()?.contains("Found One") == true }
            assertTrue("then the first result is selected: ${focused()}", focused()?.contains("Found One") == true)
        } finally { endSearch(n) }
    }
    @Test fun `home banner - left and right turn the ring, OK opens the title in front`() {
        val api = object : com.lagradost.cloudstream3.MainAPI() { override var name = "FakeBanner"; override var mainUrl = "https://fake.example" }
        val titles = (1..7).map { api.newMovieSearchResponse("Banner $it", "https://fake.example/b$it", com.lagradost.cloudstream3.TvType.Movie) }
        val ring = CarouselState()
        val start = androidx.compose.ui.focus.FocusRequester()
        Nav.stack.clear()
        show {
            CarouselBanner(titles, ring, landscape = true, firstFocus = start)
        }
        rule.runOnIdle { start.requestFocus() }
        settle()
        assertTrue("banner not selected", focused() != null)
        assertTrue(ring.front(titles.size) == 0)
        press(Key.DirectionRight); settle()
        assertTrue("right didn't turn: ${ring.front(titles.size)}", ring.front(titles.size) == 1)
        press(Key.DirectionLeft); press(Key.DirectionLeft); settle()
        assertTrue("left didn't turn back past the first: ${ring.front(titles.size)}", ring.front(titles.size) == 6)
        assertTrue("the selection left the banner", focused() != null)
        press(Key.DirectionCenter); settle()
        val top = Nav.top
        assertTrue("OK didn't open the front title: $top", top is Screen.Details && top.url == "https://fake.example/b7")
        Nav.stack.clear()
    }

}
