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
    val all = illustrated + cartoon

    /** The avatar [avatar] shows: its own, or for an old picture the same new one every time. */
    fun idOf(avatar: String): String = avatar.removePrefix("avatar:").takeIf { avatar.startsWith("avatar:") && it in all }
        ?: all[Math.floorMod(avatar.hashCode(), all.size)]

    fun random(): String = "avatar:" + illustrated.random()

    private val cache = java.util.concurrent.ConcurrentHashMap<String, Image>()

    private fun picture(id: String): Image? = cache[id] ?: Avatars::class.java.getResource("/ui/avatars/$id.png")
        ?.let { Image(it.toExternalForm(), 192.0, 192.0, true, true, false) }?.also { cache[id] = it }

    fun node(avatar: String, size: Double, round: Boolean = true): Node {
        val pane = Pane().apply {
            setMinSize(size, size); setPrefSize(size, size); setMaxSize(size, size)
            isPickOnBounds = false
            clip = javafx.scene.shape.Circle(size / 2, size / 2, size / 2)
        }
        val file = avatar.removePrefix("file:").takeIf { avatar.startsWith("file:") }?.let(::File)?.takeIf { it.isFile }
        val image = if (file != null) Image(file.toURI().toString(), size * 2, size * 2, false, true, true) else picture(idOf(avatar))
        if (image != null) pane.children += ImageView(image).apply { fitWidth = size; fitHeight = size; isSmooth = true }
        return pane
    }
}
