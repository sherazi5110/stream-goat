package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.FontFit
import com.lagradost.cloudstream3.linux.Platform
import com.lagradost.cloudstream3.linux.TestScreen
import javafx.scene.Scene
import javafx.scene.text.Font
import javafx.scene.text.Text
import javafx.stage.Stage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

class FontTest {
    private fun <T> fx(b: () -> T): T { val f = FutureTask(b); javafx.application.Platform.runLater(f); return f.get(30, TimeUnit.SECONDS) }

    @Test fun `every font keeps the app's line height and is no wider, and one from a file is fitted the same way`() {
        Assumptions.assumeTrue(TestScreen.available); Platform.init(); javafx.application.Platform.setImplicitExit(false)
        fun size(family: String) = fx { Text(FontFit.SAMPLE).apply { font = Font.font(family, 20.0) }.layoutBounds.let { it.width to it.height } }
        fx { listOf("Inter-Regular", "Inter-SemiBold", "Inter-Bold", "InterDisplay-ExtraBold").forEach { f -> DesktopApp::class.java.getResourceAsStream("/ui/fonts/$f.otf")!!.use { Font.loadFont(it, 13.0) } } }
        val app = size("Inter")
        fun fits(family: String) { val s = size(family); assertTrue(s.first <= app.first * 1.01, "$family is wider: $s, the app's $app"); assertEquals(app.second, s.second, 1.5, "$family's line height") }
        AppFont.Choice.entries.filter { it != AppFont.Choice.DEFAULT && it != AppFont.Choice.OWN }.forEach { c -> fits(fx { AppFont.family(c)!! }) }

        // The same letters as a file of yours, in a tall and wide version.
        val dir = kotlin.io.path.createTempDirectory("font").toFile()
        val mine = java.io.File(dir, "My font.ttf"); val odd = java.io.File(dir, "odd.ttf")
        AppFont::class.java.getResourceAsStream("/ui/fonts/Vazirmatn-Regular.ttf")!!.use { i -> mine.outputStream().use { i.copyTo(it) } }
        odd.writeText("not a font, ".repeat(40))
        try {
            assertTrue(runCatching { fx { AppFont.add(odd) } }.isFailure)
            fx { AppFont.add(mine) }
            assertEquals(AppFont.Choice.OWN, AppFont.choice); assertEquals("My font", AppFont.ownName)
            fits(fx { AppFont.family(AppFont.Choice.OWN)!! })
            System.getenv("YT_PICTURES")?.let { look(java.io.File(it)) }
            fx { AppFont.removeOwn() }
            assertEquals(AppFont.Choice.DEFAULT, AppFont.choice); assertNull(AppFont.styleSheet())
        } finally { fx { AppFont.removeOwn() }; dir.deleteRecursively() }
        assertFalse(FontFit.isFont(ByteArray(500)))
    }

    /** Settings drawn in each font, for a look. */
    private fun look(to: java.io.File) {
        lateinit var w: AppWindow
        fx { val s = Stage(); w = AppWindow(s); s.scene = Scene(w, 1366.0, 820.0).apply { stylesheets += DesktopApp::class.java.getResource("/ui/theme.css")!!.toExternalForm() }; s.show(); w.hideSplash(); w.show(Tab.SETTINGS) }
        AppFont.Choice.entries.forEach { c ->
            fx { AppFont.choose(c); (w.lookup("#cat-appearance") as? javafx.scene.Node)?.let { n -> n.onMouseClicked?.handle(null) } }; Thread.sleep(700)
            fx { val i = w.scene.snapshot(null); val b = java.awt.image.BufferedImage(i.width.toInt(), i.height.toInt(), 1); for (y in 0 until b.height) for (x in 0 until b.width) b.setRGB(x, y, i.pixelReader.getArgb(x, y)); javax.imageio.ImageIO.write(b, "png", java.io.File(to, "font-${c.name}.png")) }
        }
        fx { w.stage.hide() }
    }
}
