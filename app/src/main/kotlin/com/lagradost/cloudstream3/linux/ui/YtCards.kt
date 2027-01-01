// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.yt.Yt
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import javafx.geometry.Insets
import javafx.geometry.Orientation
import javafx.geometry.Pos
import javafx.scene.Node
import javafx.scene.image.ImageView
import javafx.scene.input.MouseButton
import javafx.scene.layout.HBox
import javafx.scene.layout.Pane
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox

/** A picture's place: as wide as it's given, its height following (16:9 unless said otherwise), no taller than [tallest]. */
class AspectBox(private val ratio: Double = 9.0 / 16) : StackPane() {
    var tallest = Double.MAX_VALUE
        set(v) { if (v != field) { field = v; requestLayout() } }

    override fun getContentBias() = Orientation.HORIZONTAL
    private fun tall(width: Double) = snapSizeY(minOf((if (width < 0) prefWidth(-1.0) else width) * ratio, tallest))
    override fun computePrefWidth(height: Double) = 160.0
    override fun computeMinWidth(height: Double) = 0.0
    override fun computePrefHeight(width: Double) = tall(width)
    override fun computeMinHeight(width: Double) = tall(width)
    override fun computeMaxHeight(width: Double) = tall(width)
}

/** Cards side by side, as many as fit at about [wanted] wide each, sharing the whole width; each line as tall as its tallest card. */
class CardGrid(private val wanted: Double = 270.0, private val gap: Double = 14.0, private val gapY: Double = 18.0) : Pane() {
    override fun getContentBias() = Orientation.HORIZONTAL
    private fun columns(width: Double) = ((width + gap) / (wanted + gap)).toInt().coerceAtLeast(1)
    private fun cell(width: Double) = columns(width).let { snapSizeX((width - gap * (it - 1)) / it - 0.5) }

    override fun computePrefWidth(height: Double) = wanted
    override fun computeMinWidth(height: Double) = 0.0
    override fun computePrefHeight(width: Double): Double {
        val w = if (width <= 0) wanted else width
        val lines = shownCards.chunked(columns(w)).map { line -> line.maxOf { it.prefHeight(cell(w)) } }
        return lines.sum() + gapY * (lines.size - 1).coerceAtLeast(0)
    }
    override fun computeMinHeight(width: Double) = computePrefHeight(width)

    override fun layoutChildren() {
        val each = cell(width)
        var y = 0.0
        shownCards.chunked(columns(width)).forEach { line ->
            val tall = line.maxOf { it.prefHeight(each) }
            line.forEachIndexed { i, n -> n.resizeRelocate(i * (each + gap), y, each, snapSizeY(tall)) }
            y += snapSizeY(tall) + gapY
        }
    }

    /** How wide each card is when the grid is [width] wide. */
    fun cardWidth(width: Double) = cell(width)

    private val shownCards: List<Node> get() = children.filter { it.isManaged }
}

/** "1:02:03" or "4:05". */
internal fun ytTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0); val h = s / 3600; val m = s % 3600 / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** What a feed's item is known by. */
internal val Yt.Item.key: String? get() = videoId ?: playlistId ?: channelId

/** The channel a video is from, as an item of its own (its page). */
internal fun Yt.Item.channel(id: String? = channelId, name: String? = null): Yt.Item? = id?.let {
    copy(videoId = null, playlistId = null, channelId = it, title = name ?: subtitle.substringBefore('•').trim(), type = MediaItem.TYPE_CHANNEL)
}

/**
 * The picture for a card: YouTube's own thumbnail for a video (the address in the feed is often one that doesn't open),
 * the feed's picture for channels and playlists. YouTube's is 4:3 with black bars above and below: cut to the middle.
 */
internal fun ytThumbnail(item: Yt.Item): String? =
    item.videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" } ?: item.thumbnail?.let(::webAddress)

internal fun webAddress(url: String) = if (url.startsWith("//")) "https:$url" else url

/** A round picture (a channel's, a comment writer's) over the first letter of [name], which shows until it's there. */
internal fun ytAvatar(name: String?, url: String?, size: Double, accent: Boolean = false): StackPane {
    val letter = name.orEmpty().trim().removePrefix("@").take(1).uppercase().ifEmpty { "▶" }
    return StackPane(label(letter, "yt-avatar-letter").apply { style = "-fx-font-size: ${(size * 0.42).toInt()}px;" }).apply {
        styleClass += if (accent) "yt-avatar-accent" else "yt-avatar"
        setMinSize(size, size); setPrefSize(size, size); setMaxSize(size, size)
        if (!url.isNullOrBlank()) {
            val view = ImageView()
            roundedClip(this, size / 2)
            children += view
            Images.load(view, webAddress(url), size, size)
        }
    }
}

/**
 * A video as on YouTube's TV app and on Android: the picture with rounded corners (its length or LIVE on it, how far you
 * watched along its foot), then the title and the channel under it. A right click opens the channel.
 */
class VideoCard(val item: Yt.Item, width: Double? = null, /** A Short: upright. */ tall: Boolean = false, /** On this channel's own page: its name isn't repeated. */ ofChannel: String? = null, /** In a list, with its words beside it. */ pictureOnly: Boolean = false, action: (Yt.Item) -> Unit) : VBox(10.0) {
    init {
        styleClass += "yt-card"
        width?.let { minWidth = it; prefWidth = it; maxWidth = it }
        val view = ImageView()
        val picture = AspectBox(if (tall) 16.0 / 9 else 9.0 / 16).apply { styleClass += "yt-picture"; children += view }
        view.fitWidthProperty().bind(picture.widthProperty())
        view.fitHeightProperty().bind(picture.heightProperty())
        roundedClip(picture, if (pictureOnly) 11.0 else 16.0)
        if (tall) Images.load(view, item.thumbnail?.let(::webAddress) ?: ytThumbnail(item), 220.0, 391.0, bias = 0.5)
        else Images.load(view, ytThumbnail(item), 360.0, 202.5, bias = 0.5)
        val badge = when {
            item.live -> "LIVE"
            item.isPlaylist -> if (item.videoId != null) "Mix" else "Playlist"
            item.durationMs > 0 -> ytTime(item.durationMs)
            else -> item.badge
        }
        badge?.takeIf { it.isNotBlank() }?.let {
            picture.children += label(if (item.live) "●  $it" else it, if (item.live) "yt-badge-live" else "yt-badge").apply {
                StackPane.setAlignment(this, Pos.BOTTOM_RIGHT); StackPane.setMargin(this, Insets(8.0))
            }
        }
        if (item.watched in 1..100) picture.children += Region().apply {
            styleClass += "yt-watched"
            minHeight = 4.0; prefHeight = 4.0; maxHeight = 4.0
            minWidth = 0.0
            maxWidthProperty().bind(picture.widthProperty().multiply(item.watched / 100.0)); prefWidthProperty().bind(maxWidthProperty())
            StackPane.setAlignment(this, Pos.BOTTOM_LEFT)
        }
        val words = vbox(3.0, label(item.title, "yt-card-title").apply { isWrapText = true; maxHeight = 40.0; alignment = Pos.TOP_LEFT })
        val under = if (ofChannel == null) item.subtitle else item.subtitle.split(" • ").filter { !it.trim().equals(ofChannel, ignoreCase = true) }.joinToString(" • ")
        if (under.isNotBlank()) words.children += label(under, "muted", "small").apply { isWrapText = true; maxHeight = 34.0; alignment = Pos.TOP_LEFT }
        words.minWidth = 0.0
        HBox.setHgrow(words, Priority.ALWAYS)
        children += picture
        if (!pictureOnly) children += HBox(words).apply { padding = Insets(0.0, 2.0, 4.0, 2.0) }
        if (!pictureOnly) onClick { action(item) }
        item.channel()?.takeIf { !item.isChannel && ofChannel == null }?.let { channel ->
            setOnContextMenuRequested { e -> Nav.window.push(YtChannelPage(channel)); e.consume() }
        }
    }
}

/** Opens what a card stands for: a channel's or playlist's page, else the watch page (a mix plays, with the whole list as Up next). */
internal fun openYt(item: Yt.Item) {
    when {
        item.isChannel -> Nav.window.push(YtChannelPage(item))
        item.isPlaylist && item.videoId == null -> Nav.window.push(YouTubeListPage(YtPlace.Playlist(item)))
        else -> Nav.window.watchYt(item)
    }
}

/** Chips on one line that can be scrolled sideways (wheel, trackpad or the arrow keys), e.g. Up next's filters. */
internal fun chipLine(row: HBox): Node = javafx.scene.control.ScrollPane(row).apply {
    styleClass += "chip-scroll"
    hbarPolicy = javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER; vbarPolicy = javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER
    isFitToHeight = true
    minWidth = 0.0
    // A mouse wheel only goes up and down: over the chips it moves them, when they don't all fit.
    addEventFilter(javafx.scene.input.ScrollEvent.SCROLL) { e ->
        val extra = row.width - viewportBounds.width
        if (extra <= 1) return@addEventFilter
        val by = if (e.deltaX != 0.0) e.deltaX else if (Wheel.precise(e)) return@addEventFilter else e.deltaY
        hvalue = (hvalue - by / extra).coerceIn(0.0, 1.0)
        e.consume()
    }
}
