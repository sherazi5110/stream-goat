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
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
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

    @Test fun `extensions - the buttons at the top`() {
        show { ExtensionsScreen() }
        assertReached(reach(), listOf("Add repository", "Add from phone"))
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
    private fun inTopBar(n: String?) = n != null && (n in Tab.entries.map { it.label } || n == "Search")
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
    private fun selectTopSearch() {
        val n = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().first { name(it) == "Search" }
        assertTrue("the top bar's Search button can be selected", focusNode(n.id, "Search"))
    }

    @Test fun `search - down from the top bar reaches the box, down and up leave it and come back`() {
        io.github.sherazi5110.cloudstream.SearchHistory.clear()
        io.github.sherazi5110.cloudstream.SearchHistory.add("Frieren")
        val n = showSearch()
        try {
            trail.clear()
            selectTopSearch()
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
            selectTopSearch(); go(Key.DirectionDown)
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
            selectTopSearch(); go(Key.DirectionDown)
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
