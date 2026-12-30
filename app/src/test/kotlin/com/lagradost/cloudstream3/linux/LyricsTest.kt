package com.lagradost.cloudstream3.linux

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Your own lyrics: what files and pasted texts are read as, kept per song, shared and taken back. */
class LyricsTest {
    private val srt = """
        1
        00:00:20,000 --> 00:00:35,000
        حیدریَم قلندر مست
        [غیر واضح تلاوت]

        2
        00:00:49,000 --> 00:01:30,000
        جے پیدا نہ ہوندے علی کعبے اندر
        تے اللہ دے گھر وچ عبادت نہ ہوندی

        3
        00:01:32,500 --> 00:02:16,000
        [غیر واضح تلاوت]
    """.trimIndent()

    private val expected = listOf(
        Lyrics.Line(20_000, "حیدریَم قلندر مست\n[غیر واضح تلاوت]", 35_000),
        Lyrics.Line(35_000, ""),   // nobody sings for 14 s
        Lyrics.Line(49_000, "جے پیدا نہ ہوندے علی کعبے اندر\nتے اللہ دے گھر وچ عبادت نہ ہوندی", 90_000),
        Lyrics.Line(92_500, "[غیر واضح تلاوت]", 136_000))

    @BeforeTest fun setUp() { Platform.init(); Lyrics.clearForTests() }
    @AfterTest fun tearDown() { System.clearProperty("cs.lyrics.base"); Lyrics.clearForTests() }

    @Test fun `subtitles, however they were pasted`() {
        assertEquals(expected, Lyrics.read(srt))
        assertEquals("3 lines with times, 0:20 to 2:16", Lyrics.about(srt))
        // Windows line ends, a byte order mark, spaces after the rows, marks for the text's direction inside the times.
        assertEquals(expected, Lyrics.read("\uFEFF" + srt.replace("\n", "  \r\n").replace("00:00:20", "\u200F00:00:20\u202C")))
        // No empty rows between the lines; all of it in one row; every row doubled; the numbers left out.
        assertEquals(expected, Lyrics.read(srt.replace("\n\n", "\n")))
        assertEquals(expected.map { it.copy(text = it.text.replace("\n", " ")) }, Lyrics.read(srt.replace(Regex("\\s+"), " ")))
        assertEquals(expected, Lyrics.read(srt.replace("\n", "\n\n")))
        assertEquals(expected, Lyrics.read(srt.replace(Regex("(?m)^\\d\\n"), "")))
        // Words around it (a message with the subtitles in it), Urdu digits in the times, a web page's arrows.
        assertEquals(expected, Lyrics.read("Here they are: $srt"))
        assertEquals(expected, Lyrics.read(srt.map { if (it.isDigit()) '\u06F0' + (it - '0') else it }.joinToString("").replace("-->", "→")))
        assertEquals(expected, Lyrics.read(srt.replace("-->", "--&gt;")))
        // What the service gets, and gives back.
        assertEquals(expected, Lyrics.read(Lyrics.srt(Lyrics.read(srt))))
        assertEquals(srt, Lyrics.srt(Lyrics.read(srt)).trim())
    }

    @Test fun `numbers in the words stay`() {
        val l = Lyrics.read("1\n00:00:01,000 --> 00:00:02,000\nI've got 99\n\n2\n00:00:02,000 --> 00:00:03,000\n7\n\n3\n00:00:03,000 --> 00:00:04,000\nThe end")
        assertEquals(listOf("I've got 99", "7", "The end"), l.map { it.text })
    }

    @Test fun `WebVTT, LRC, ASS and plain words`() {
        val vtt = "WEBVTT\n\nNOTE made by hand\n\nintro\n00:20.000 --> 00:35.000 align:start position:10%\n<i>First</i> &amp; second\n\nchorus\n00:36.000 --> 00:40.000\nThird\n\nNOTE the end"
        assertEquals(listOf(Lyrics.Line(20_000, "First & second", 35_000), Lyrics.Line(36_000, "Third", 40_000)), Lyrics.read(vtt))
        assertEquals(listOf(Lyrics.Line(12_500, "One"), Lyrics.Line(20_000, "Again"), Lyrics.Line(65_250, "Again")), Lyrics.read("[ar:Someone]\n[00:12.50] One\n[01:05.25][00:20.00]Again"))
        assertEquals(listOf(Lyrics.Line(11_500, "One")), Lyrics.read("[offset:+1000]\n[00:12.50]One"))
        val ass = "[Script Info]\nTitle: x\n\n[Events]\nFormat: Layer, Start, End\nDialogue: 0,0:00:20.00,0:00:35.50,Default,,0,0,0,,{\\an8}First, then\\Nsecond\nDialogue: 0,0:00:36.00,0:00:37.00,Default,,0,0,0,,Third"
        assertEquals(listOf(Lyrics.Line(20_000, "First, then\nsecond", 35_500), Lyrics.Line(36_000, "Third", 37_000)), Lyrics.read(ass))
        val words = Lyrics.read("\nFirst verse\nSecond row\n\nChorus\n")
        assertEquals(listOf("First verse", "Second row", "", "Chorus"), words.map { it.text })
        assertFalse(Lyrics.timed(words))
        assertEquals("3 lines without times: they show, but can't follow the song", Lyrics.about("First verse\nSecond row\n\nChorus"))
        assertNull(Lyrics.about("")); assertNull(Lyrics.about("12345\n--")); assertNull(Lyrics.about("ID3\u0000\u0001abc"))
        // LRCLIB's stay as they were.
        assertEquals(listOf(Lyrics.Line(1_000, "a"), Lyrics.Line(2_340, "")), Lyrics.parse("[00:01.00] a\n[00:02.34] "))
    }

    @Test fun `kept for the song, on every address it has`() {
        Lyrics.putForTests("https://www.youtube.com/watch?v=abcdefghijk", listOf(Lyrics.Line(0, "found by itself")))
        assertNull(Lyrics.own("https://www.youtube.com/watch?v=abcdefghijk"))
        Lyrics.saveOwn("https://www.youtube.com/watch?v=abcdefghijk", srt)
        assertEquals(expected, Lyrics.cached("https://www.youtube.com/watch?v=abcdefghijk"))
        assertEquals(srt, Lyrics.own("https://music.youtube.com/watch?v=abcdefghijk&list=x"))
        assertNull(Lyrics.own("https://www.youtube.com/watch?v=abcdefghijz"))
        assertTrue("music_lyrics" in Backup.export())
        Lyrics.removeOwn("https://www.youtube.com/watch?v=abcdefghijk")
        assertEquals("found by itself", Lyrics.cached("https://www.youtube.com/watch?v=abcdefghijk")!!.single().text)
        // A chart song has no video yet.
        Lyrics.saveOwn("ytsearch:Song Someone", srt); assertNotNull(Lyrics.own("ytsearch:Song Someone"))
    }

    /** The service, as `lyrics-service/_worker.js` answers (that one has its own test). */
    private class Service : AutoCloseable {
        val rows = LinkedHashMap<Long, Triple<String, String, String>>()   // id → song, key, text
        val reports = ArrayList<Long>()
        val seen = ArrayList<String>()
        var refuse: String? = null
        private var next = 1L
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { x ->
                val body = x.requestBody.readBytes().decodeToString(); val key = x.requestHeaders.getFirst("X-Lyrics-Key").orEmpty()
                val path = x.requestURI.path.split('/').drop(2)
                seen += "${x.requestMethod} ${x.requestURI.path} $body"
                val (code, answer) = when {
                    refuse != null && x.requestMethod == "PUT" -> 422 to JSONObject().put("error", refuse)
                    path[0] == "lyrics" -> { reports += path[1].toLong(); 200 to JSONObject().put("ok", true) }
                    x.requestMethod == "PUT" -> { rows.entries.removeIf { it.value.first == path[1] && it.value.second == key }
                        rows[next] = Triple(path[1], key, JSONObject(body).getString("text")); 200 to JSONObject().put("id", next++) }
                    x.requestMethod == "DELETE" -> 200 to JSONObject().put("removed", rows.entries.removeIf { it.value.first == path[1] && it.value.second == key })
                    else -> 200 to JSONObject().put("items", JSONArray(rows.filter { it.value.first == path[1] }.map { (id, r) -> JSONObject().put("id", id).put("text", r.third) }))
                }
                val b = answer.toString().toByteArray(); x.sendResponseHeaders(code, b.size.toLong()); x.responseBody.use { it.write(b) }
            }
            start()
        }
        val base = "http://127.0.0.1:${server.address.port}"
        override fun close() = server.stop(0)
    }

    @Test fun `shared, found by others, taken back`() = runBlocking {
        val t = Music.Track("https://www.youtube.com/watch?v=abcdefghijk", "Manqabat", "Someone", null, 1776)
        Service().use { s ->
            System.setProperty("cs.lyrics.base", s.base)
            assertEquals("Only lyrics with times can be shared", run { Lyrics.saveOwn(t.url, "only words"); Lyrics.share(t) })
            Lyrics.saveOwn(t.url, srt)
            assertNull(Lyrics.share(t)); assertTrue(Lyrics.isShared(t.url))
            assertEquals(srt, s.rows.values.single().third.trim())
            // Sent: the lyrics, the song and a random key of its own; nothing about the device or the person.
            assertEquals(setOf("text", "title", "artist", "seconds"), JSONObject(s.seen.last { it.startsWith("PUT") }.substringAfter(" ").substringAfter(" ")).keySet())
            // Changed: the same copy, not one more.
            Lyrics.saveOwn(t.url, srt.replace("قلندر", "قلندرم")); assertNull(Lyrics.share(t)); assertEquals(1, s.rows.size)

            // Another listener (nothing of their own) gets them, and can say they're wrong: then the next ones.
            val kept = s.rows.toMap()
            Lyrics.clearForTests()
            s.rows[50] = Triple("abcdefghijk", "someone else", srt)
            assertEquals(3, Lyrics.find(t).count { it.text.isNotBlank() }); assertTrue(Lyrics.isFromListener(t.url)); assertFalse(Lyrics.isShared(t.url))
            assertTrue("قلندرم" in Lyrics.cached(t.url)!!.first().text)
            Lyrics.report(Lyrics.wrong(t.url)!!)
            assertEquals(listOf(kept.keys.single()), s.reports)
            assertFalse("قلندرم" in Lyrics.find(t).first().text)

            // Yours again: refused with the service's reason, then shared and taken back.
            Lyrics.saveOwn(t.url, srt); assertFalse(Lyrics.isFromListener(t.url))
            s.refuse = "Too short to share"; assertEquals("Too short to share", Lyrics.share(t)); assertFalse(Lyrics.isShared(t.url))
            s.refuse = null; assertNull(Lyrics.share(t)); assertEquals(3, s.rows.size)
            assertTrue(Lyrics.takeBack(t.url)); assertEquals(2, s.rows.size); assertFalse(Lyrics.isShared(t.url)); assertNotNull(Lyrics.own(t.url))
            assertNull(Lyrics.share(t))
            // Removed while the service can't be reached: taken back the next time.
            System.setProperty("cs.lyrics.base", "http://127.0.0.1:9")
            Lyrics.removeOwn(t.url); assertFalse(Lyrics.takeBack(t.url)); assertNull(Lyrics.own(t.url)); assertEquals(3, s.rows.size)
            assertTrue("reached" in Lyrics.share(t.copy(url = "https://www.youtube.com/watch?v=zzzzzzzzzzz").also { Lyrics.saveOwn(it.url, srt) })!!)
            System.setProperty("cs.lyrics.base", s.base)
            Lyrics.wrong(t.url)
            Lyrics.find(t); assertEquals(2, s.rows.size)
        }
    }

    @Test fun `every animation starts, moves and ends with the whole line in colour`() {
        val text = "علی علی مولا\nعلی Ali"
        val words = LyricsMotion.words(text)
        assertEquals(listOf("علی", "علی", "مولا", "علی", "Ali"), words.map { text.substring(it.start, it.end) })
        assertEquals(0f, words.first().from); assertEquals(1f, words.last().to, 0.001f)
        words.zipWithNext { a, b -> assertEquals(a.to, b.from, 0.001f) }
        assertTrue(LyricsMotion.words(" ").isEmpty())
        assertEquals(LyricsMotion.FILL, LyricsMotion.of("something newer"))
        for (length in listOf(0L, 900L, 5_000L, 41_000L)) LyricsMotion.entries.forEach { m ->
            words.forEach { w ->
                val end = m.look(w, maxOf(length, 1_500L) + 600, length)
                assertTrue(end.part == 1f && end.lit == 1f && end.lift == 0f && end.scale == 1f && end.shift == 0f && end.glow == 0f, "${m.name} $length")
            }
        }
        // Word after word: half way, the first has its colour and the last hasn't.
        listOf(LyricsMotion.FILL, LyricsMotion.WORDS, LyricsMotion.WRITE, LyricsMotion.BOUNCE, LyricsMotion.POP, LyricsMotion.GLOW).forEach { m ->
            fun colour(w: LyricsMotion.Word) = m.look(w, 2_500, 5_000).let { it.part * it.lit }
            assertEquals(1f, colour(words.first()), m.name); assertEquals(0f, colour(words.last()), m.name)
        }
        assertTrue(LyricsMotion.SLIDE.look(words.last(), 100, 5_000).shift > 0)
    }
}
