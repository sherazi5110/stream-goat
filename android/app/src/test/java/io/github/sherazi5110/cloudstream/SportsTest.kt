package io.github.sherazi5110.cloudstream

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Sports: the match clock and the goals for the timeline, from ESPN's feeds. */
class SportsTest {
    @Test fun `the match minute`() {
        assertEquals(67, Sports.minuteOf("67'"))
        assertEquals(45, Sports.minuteOf("45'+2'"))
        assertEquals(12, Sports.minuteOf("720"))
        assertEquals(null, Sports.minuteOf(""))
    }

    @Test fun `goals and red cards for the timeline, on the right side`() {
        val json = JSONObject("""{"keyEvents":[
            {"type":{"text":"Goal"},"scoringPlay":true,"clock":{"displayValue":"23'"},"team":{"displayName":"Barcelona"},
             "participants":[{"athlete":{"displayName":"Lewandowski"}}]},
            {"type":{"text":"Yellow Card"},"clock":{"displayValue":"30'"},"team":{"displayName":"Real Madrid"}},
            {"type":{"text":"Red Card"},"clock":{"displayValue":"71'"},"team":{"displayName":"Real Madrid"}}
        ]}""")
        val e = Sports.parseEvents(json, listOf("Real Madrid", "Barcelona"))
        assertEquals(2, e.size)
        assertEquals(Sports.Event(23, 1, "Lewandowski · Barcelona", true), e[0])
        assertEquals(71, e[1].minute); assertEquals(0, e[1].side); assertEquals(false, e[1].goal)
    }
}
