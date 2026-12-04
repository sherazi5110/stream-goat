package com.lagradost.cloudstream3.linux

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Every style's ready-made avatars draw with JSVG, with colour where the drawing has it (not a blank square). */
class AvatarMakerTest {
    @Test fun `avatars draw`() {
        val px = 128
        val sheet = java.awt.image.BufferedImage(px * 12, px * 4, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        val sg = sheet.createGraphics()
        sg.color = java.awt.Color(40, 44, 60); sg.fillRect(0, 0, sheet.width, sheet.height)
        AvatarMaker.styles.keys.forEachIndexed { row, style ->
            AvatarMaker.presets(style).forEachIndexed { i, r ->
                val doc = com.github.weisj.jsvg.parser.SVGLoader().load(java.io.ByteArrayInputStream(AvatarMaker.svg(r).toByteArray()))!!
                val img = java.awt.image.BufferedImage(px, px, java.awt.image.BufferedImage.TYPE_INT_ARGB)
                val g = img.createGraphics()
                g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
                doc.render(null, g, com.github.weisj.jsvg.attributes.ViewBox(0f, 0f, px.toFloat(), px.toFloat()))
                g.dispose()
                val painted = (0 until px step 4).sumOf { x -> (0 until px step 4).count { y -> (img.getRGB(x, y) ushr 24) > 0 } }
                assertTrue(painted > 100, "$style #$i drew almost nothing")
                sg.drawImage(img, i * px, row * px, null)
            }
        }
        sg.dispose()
        javax.imageio.ImageIO.write(sheet, "png", java.io.File("build/avatar-sheet.png"))
    }
}
