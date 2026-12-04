package com.lagradost.cloudstream3.linux.ui

import javafx.scene.Group
import javafx.scene.Node
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.layout.Pane
import javafx.scene.paint.Color
import javafx.scene.paint.CycleMethod
import javafx.scene.paint.LinearGradient
import javafx.scene.paint.Stop
import javafx.scene.shape.Arc
import javafx.scene.shape.ArcType
import javafx.scene.shape.Circle
import javafx.scene.shape.Ellipse
import javafx.scene.shape.Polygon
import javafx.scene.shape.Rectangle
import javafx.scene.shape.SVGPath
import javafx.scene.shape.Shape
import javafx.scene.shape.StrokeLineCap
import javafx.scene.transform.Scale
import java.io.File

/**
 * Profile pictures (the same as on Android): illustrated and cartoon avatars ("avatar:i01", "avatar:c01", in
 * /ui/avatars), or a picture file ("file:<path>"). Older pictures ("art:goat-blue", "smile:blue") show as a fixed new
 * avatar, the same one Android picks for them.
 */
object Avatars {
    val illustrated = (1..33).map { "i%02d".format(it) }
    val cartoon = (1..23).map { "c%02d".format(it) }
    /** DiceBear's styles (dicebear.com): drawn without a background, so the colour behind them is yours to pick. */
    val dicebear = listOf("Adventurer" to "adv", "Avataaars" to "ava", "Big Smile" to "big", "Lorelei" to "lor", "Micah" to "mic",
        "Notionists" to "not", "Personas" to "per").map { (name, p) -> name to (1..12).map { "$p%02d".format(it) } }
    val all = illustrated + cartoon + dicebear.flatMap { it.second }

    /** The avatar [avatar] shows: its own, or for an old picture the same new one every time. */
    fun idOf(avatar: String): String = avatar.substringBefore('|').let { a -> a.removePrefix("avatar:").takeIf { a.startsWith("avatar:") && it in all }
        ?: all[Math.floorMod(a.hashCode(), all.size)] }

    /** The colour behind the avatar ("avatar:i05|#ff3366", set on any device); none = see-through. */
    fun colourOf(avatar: String): String? = avatar.substringAfter('|', "").takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) }

    fun withColour(avatar: String, colour: String?): String = avatar.substringBefore('|') + (colour?.let { "|$it" } ?: "")

    fun random(): String = "avatar:" + illustrated.random()

    private val cache = java.util.concurrent.ConcurrentHashMap<String, Image>()

    private fun picture(id: String): Image? = cache[id] ?: Avatars::class.java.getResource("/ui/avatars/$id.png")
        ?.let { Image(it.toExternalForm(), 192.0, 192.0, true, true, false) }?.also { cache[id] = it }

    fun node(avatar: String, size: Double, round: Boolean = true): Node {
        val pane = Pane().apply {
            setMinSize(size, size); setPrefSize(size, size); setMaxSize(size, size)
            isPickOnBounds = false
            clip = javafx.scene.shape.Circle(size / 2, size / 2, size / 2)
            colourOf(avatar)?.let { style = "-fx-background-color: $it;" }
        }
        val file = avatar.removePrefix("file:").takeIf { avatar.startsWith("file:") }?.let(::File)?.takeIf { it.isFile }
        val made = com.lagradost.cloudstream3.linux.AvatarMaker.parse(avatar)
        val image = when {
            made != null -> Image(com.lagradost.cloudstream3.linux.AvatarMaker.url(made, 256), size * 2, size * 2, true, true, true)
            file != null -> Image(file.toURI().toString(), size * 2, size * 2, false, true, true)
            else -> picture(idOf(avatar))
        }
        if (image != null) pane.children += ImageView(image).apply { fitWidth = size; fitHeight = size; isSmooth = true }
        return pane
    }
}
