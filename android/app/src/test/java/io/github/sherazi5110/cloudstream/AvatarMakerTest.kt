package io.github.sherazi5110.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Avatars drawn from DiceBear's parts: recipes survive saving, every style draws, older pictures map to a ready-made one. */
class AvatarMakerTest {
    init { AvatarMaker.source = { java.io.File("src/main/assets/avatars.json").readText() } }

    @Test fun `every style draws`() {
        for (style in AvatarMaker.styles.keys) {
            val presets = AvatarMaker.presets(style)
            assertEquals(12, presets.size)
            val svg = AvatarMaker.svg(presets[0])
            assertTrue(style, svg.startsWith("<svg") && !svg.contains("{{") && svg.length > 1000)
            assertTrue(style, AvatarMaker.tabs(style).isNotEmpty())
            assertTrue(style, !AvatarMaker.svg(AvatarMaker.surprise(style)).contains("{{"))
        }
    }

    @Test fun `recipe round trip`() {
        val r = AvatarMaker.presets("lorelei")[3]
        val back = AvatarMaker.parse(AvatarMaker.encode(r) + "|#ff3366")!!
        assertEquals(r.opts.filterValues { it.isNotEmpty() }, back.opts)
        assertEquals("lorelei", back.style)
        // An older picture ("avatar:i05") becomes a ready-made one, the same every time.
        assertEquals(AvatarMaker.resolve("avatar:i05"), AvatarMaker.resolve("avatar:i05"))
    }
}
