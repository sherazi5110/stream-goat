package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Profile pictures: every person and pattern has its file, the text in a profile is read back, older pictures become a person. */
class AvatarSetTest {
    private val dir = java.io.File("src/main/assets/avatars")

    @Test fun everyPictureIsThere() {
        for (p in AvatarSet.people) assertTrue(p, java.io.File(dir, p.removePrefix("person:") + ".webp").isFile)
        for (p in AvatarSet.patterns.keys) assertTrue(p, java.io.File(dir, "$p.webp").isFile)
        assertEquals(AvatarSet.people.size + AvatarSet.patterns.size, dir.list()!!.size)
    }

    @Test fun readsBack() {
        val a = AvatarSet.withBack("person:p07", "pattern:kente")
        assertEquals("person:p07", AvatarSet.personOf(a)); assertEquals("kente", AvatarSet.patternOf(a)); assertEquals(null, AvatarSet.colourOf(a))
        val b = AvatarSet.withBack(a, "#ff3366")
        assertEquals("#ff3366", AvatarSet.colourOf(b)); assertEquals(null, AvatarSet.patternOf(b)); assertEquals("person:p07", AvatarSet.withBack(b, null))
        assertEquals(null, AvatarSet.backOf("person:p07|pattern:unknown")); assertEquals(null, AvatarSet.backOf("person:p07|kente"))
    }

    @Test fun olderPicturesBecomeAPerson() {
        for (old in listOf("art:goat-blue", "smile:blue", "avatar:i05", "dicebear:lorelei?hair=variant37|#ff3366", "")) assertTrue(AvatarSet.personOf(old) in AvatarSet.people)
        assertEquals(AvatarSet.personOf("art:goat-blue"), AvatarSet.personOf("art:goat-blue|#ffffff"))
        assertEquals("#ff3366", AvatarSet.colourOf("dicebear:lorelei?hair=variant37|#ff3366"))
    }
}
