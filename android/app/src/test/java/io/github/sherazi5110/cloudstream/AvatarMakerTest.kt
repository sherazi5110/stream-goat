package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-your-own avatars: the recipe survives saving (with a background colour), and "None" parts are switched off. */
class AvatarMakerTest {
    @Test fun `recipe round trip and address`() {
        val r = AvatarMaker.start("avataaars", "woman")
        val saved = AvatarMaker.encode(r) + "|#ff3366"
        val back = AvatarMaker.parse(saved)!!
        assertEquals(r.style, back.style)
        assertEquals(r.opts.filterValues { it.isNotEmpty() }, back.opts.filterValues { it.isNotEmpty() })
        val url = AvatarMaker.url(back)
        assertTrue(url, url.startsWith("https://api.dicebear.com/9.x/avataaars/png?"))
        assertTrue(url, "accessoriesProbability=0" in url && "facialHairProbability=0" in url && "top=longButNotTooLong" in url)
        assertEquals(null, AvatarMaker.parse("avatar:i05"))
        assertEquals(null, AvatarMaker.parse("dicebear:unknown?top=x"))
    }
}
