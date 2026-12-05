package io.github.sherazi5110.cloudstream

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** WeTrakr's Up next: the first aired episode after the last one watched; specials and unaired ones are skipped. */
class WeTrakrRowsTest {
    private val meta = JSONObject("""{"videos":[
        {"season":0,"episode":1,"released":"2020-01-01T00:00:00.000Z"},
        {"season":1,"episode":1,"released":"2022-01-01T00:00:00.000Z"},
        {"season":1,"episode":2,"released":"2022-01-08T00:00:00.000Z"},
        {"season":2,"episode":1,"released":"2024-01-01T00:00:00.000Z"},
        {"season":2,"episode":2,"released":"2099-01-01T00:00:00.000Z"}]}""")
    private val now = "2026-12-03T00:00:00Z"

    @Test fun next() {
        assertEquals(1 to 2, WeTrakrApi.nextEpisode(meta, 1, 1, now))
        assertEquals(2 to 1, WeTrakrApi.nextEpisode(meta, 1, 2, now))
        assertEquals(null, WeTrakrApi.nextEpisode(meta, 2, 1, now))
    }

    @Test fun `newest play per show`() {
        val o = JSONObject()
        WeTrakrSync.noteRecent(o, "tt1", null, "2026-01-02T00:00:00Z", "Show", 1, 3)
        WeTrakrSync.noteRecent(o, "tt1", null, "2026-01-01T00:00:00Z", "Show", 1, 5)
        assertEquals(3, o.getJSONObject("tt1").getInt("n"))
    }
}
