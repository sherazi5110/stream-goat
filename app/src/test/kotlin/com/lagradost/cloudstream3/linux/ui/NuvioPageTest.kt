package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.NuvioPlugins
import com.lagradost.cloudstream3.linux.Platform
import com.lagradost.cloudstream3.linux.TestScreen
import javafx.scene.Scene
import javafx.scene.control.Label
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** Extensions → Nuvio plugins: what it lists. Needs a screen; with YT_PICTURES set to a folder it saves a picture. */
class NuvioPageTest {
    @AfterTest fun tearDown() { NuvioPlugins.forTests = null; NuvioPlugins.lastRuns.clear() }

    @Test fun `repositories and their plugins`() {
        if (!TestScreen.available) { println("no screen; skipping"); return }
        Platform.init()
        fun plugin(n: String, on: Boolean, about: String, vararg types: String) = NuvioPlugins.Plugin("https://r.example/manifest.json#$n", n, "1.2.0", about, "$n.js", types.toList(), listOf("en"), null, true, on)
        val list = listOf(plugin("Alpha", true, "Films in up to 4K", "movie"), plugin("Beta", true, "Films and series", "movie", "tv"), plugin("Gamma", false, "Series", "tv"))
        NuvioPlugins.forTests = listOf(NuvioPlugins.Repo("https://r.example/manifest.json", "Example plugins", "A few plugins to try", true, list),
            NuvioPlugins.Repo("https://q.example/manifest.json", "Another", "", false, list))
        NuvioPlugins.lastRuns[list[0].id] = NuvioPlugins.LastRun(3, 2140, null)
        NuvioPlugins.lastRuns[list[1].id] = NuvioPlugins.LastRun(0, 900, "HTTP 503")
        val done = CountDownLatch(1); var texts = emptyList<String>()
        javafx.application.Platform.runLater {
            try {
                val pane = NuvioPane().apply { render(); style = "-fx-background-color: #0d0f14; -fx-padding: 24;" }
                val scene = Scene(pane, 1100.0, 720.0).apply { stylesheets += NuvioPageTest::class.java.getResource("/ui/theme.css")!!.toExternalForm() }
                pane.styleClass += "root"
                val img = scene.snapshot(null)
                texts = pane.lookupAll(".label").filterIsInstance<Label>().map { it.text }
                System.getenv("YT_PICTURES")?.takeIf { it.isNotBlank() }?.let { dir ->
                    val w = img.width.toInt(); val h = img.height.toInt(); val px = IntArray(w * h)
                    img.pixelReader.getPixels(0, 0, w, h, javafx.scene.image.PixelFormat.getIntArgbInstance(), px, 0, w)
                    ImageIO.write(BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).apply { setRGB(0, 0, w, h, px, 0, w) }, "png", File(File(dir).apply { mkdirs() }, "nuvio.png"))
                }
            } finally { done.countDown() }
        }
        assertTrue(done.await(30, TimeUnit.SECONDS), "the UI thread is stuck")
        for (t in listOf("Example plugins", "2 of 3 plugins on · A few plugins to try", "v1.2.0 · Films, series · EN", "3 streams · 2.1 s", "HTTP 503", "Off · https://q.example/manifest.json"))
            assertTrue(t in texts, "$t in $texts")
        assertTrue(texts.count { it == "Alpha" } == 1, "a repository that's off keeps its plugins to itself")
    }
}
