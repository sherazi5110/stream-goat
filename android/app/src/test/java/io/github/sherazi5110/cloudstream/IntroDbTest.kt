package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Test

class IntroDbTest {
    @Test fun readsIntroRecapAndCredits() {
        val json = """{"tmdb_id":1399,"type":"tv","season":1,"episode":1,
            "intro":[{"start_ms":62000,"end_ms":151000}],
            "recap":[{"start_ms":null,"end_ms":45000}],
            "credits":[{"start_ms":3300000,"end_ms":null}],
            "preview":[]}"""
        val s = SkipTimes.parseIntroDb(json, 3_400_000)
        assertEquals(listOf(SkipTimes.Kind.RECAP, SkipTimes.Kind.INTRO, SkipTimes.Kind.CREDITS), s.map { it.kind })
        assertEquals(0L to 45_000L, s[0].start to s[0].end)
        assertEquals(62_000L to 151_000L, s[1].start to s[1].end)
        assertEquals(3_300_000L to 3_400_000L, s[2].start to s[2].end)
    }

    @Test fun emptyAndBrokenSegmentsAreDropped() {
        val json = """{"intro":[{"start_ms":null,"end_ms":null}],"recap":[],"credits":[{"start_ms":500,"end_ms":100}]}"""
        assertEquals(emptyList<SkipTimes.Segment>(), SkipTimes.parseIntroDb(json, 0))
    }
}
