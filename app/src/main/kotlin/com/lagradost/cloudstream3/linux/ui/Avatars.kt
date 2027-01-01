// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.AvatarSet
import javafx.scene.Node
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.layout.Pane
import java.io.File

/**
 * Draws profile pictures (see [AvatarSet]; the same as on Android), or a picture file ("file:<path>"), in front of a
 * colour or a pattern.
 */
object Avatars {
    val colours: List<String> get() = Accent.entries.map { it.hex } + listOf("#ffffff", "#1f2937")
    fun random(): String = AvatarSet.random(colours)

    private val cache = object : java.util.LinkedHashMap<String, Image>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Image>) = size > 200
    }

    /** One of the app's own pictures at [px] pixels, kept for the next time. */
    private fun picture(file: String, px: Int): Image? = synchronized(cache) {
        cache.getOrPut("$file@$px") { Image(Avatars::class.java.getResourceAsStream("/ui/avatars/$file") ?: return null, px.toDouble(), px.toDouble(), true, true) }
    }

    fun node(avatar: String, size: Double, round: Boolean = true): Node {
        val pane = Pane().apply {
            setMinSize(size, size); setPrefSize(size, size); setMaxSize(size, size)
            isPickOnBounds = false
            clip = javafx.scene.shape.Circle(size / 2, size / 2, size / 2)
            AvatarSet.colourOf(avatar)?.let { style = "-fx-background-color: $it;" }
        }
        fun add(image: Image?) { if (image != null) pane.children += ImageView(image).apply { fitWidth = size; fitHeight = size; isSmooth = true } }
        val px = (size * 2).toInt().coerceIn(64, 256)
        AvatarSet.patternOf(avatar)?.let { add(picture("$it.jpg", px)) }
        val file = avatar.removePrefix("file:").takeIf { avatar.startsWith("file:") }?.substringBefore('|')?.let(::File)?.takeIf { it.isFile }
        add(if (file != null) Image(file.toURI().toString(), size * 2, size * 2, false, true, true) else picture(AvatarSet.personOf(avatar).removePrefix("person:") + ".png", px))
        return pane
    }

    /** Only the pattern, to choose it. */
    fun pattern(name: String, size: Double): Node = ImageView(picture("$name.jpg", (size * 2).toInt())).apply {
        fitWidth = size; fitHeight = size; isSmooth = true; clip = javafx.scene.shape.Circle(size / 2, size / 2, size / 2) }
}
