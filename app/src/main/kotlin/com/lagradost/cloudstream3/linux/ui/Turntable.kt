// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Music
import com.lagradost.cloudstream3.linux.Settings
import javafx.animation.AnimationTimer
import javafx.animation.Interpolator
import javafx.animation.KeyFrame
import javafx.animation.KeyValue
import javafx.animation.Timeline
import javafx.beans.property.SimpleDoubleProperty
import javafx.scene.CacheHint
import javafx.scene.Group
import javafx.scene.Node
import javafx.scene.image.Image
import javafx.scene.image.ImageView
import javafx.scene.image.WritableImage
import javafx.scene.layout.Pane
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.paint.Color
import javafx.scene.paint.CycleMethod
import javafx.scene.paint.LinearGradient
import javafx.scene.paint.Paint
import javafx.scene.paint.Stop
import javafx.scene.shape.Circle
import javafx.scene.shape.CubicCurveTo
import javafx.scene.shape.Line
import javafx.scene.shape.LineTo
import javafx.scene.shape.MoveTo
import javafx.scene.shape.Path
import javafx.scene.shape.Rectangle
import javafx.scene.shape.StrokeLineCap
import javafx.scene.transform.Rotate
import javafx.scene.transform.Scale
import javafx.scene.transform.Translate
import javafx.util.Duration
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Where things are on the record player, in thousandths of its height: the same as on Android (ui/Turntable.kt there).
 * The arm's angle is 0 on its rest (straight down) and grows clockwise, over the record.
 */
internal object Deck {
    const val WIDTH = 1160.0
    const val HEIGHT = 1000.0
    const val CX = 500.0
    const val CY = 500.0
    const val PLATTER = 450.0
    const val RECORD = 430.0
    /** The cover, in parts of the record. */
    const val LABEL = 0.46
    const val PX = 1045.0
    const val PY = 135.0
    /** From the pivot to the needle. */
    const val ARM = 600.0
    /** The needle at the record's edge, and at the label. */
    const val FIRST = 18.4
    const val LAST = 35.9

    /** The arm's angle with this much of the song played (0..1). */
    fun angle(played: Double) = FIRST + (LAST - FIRST) * played.coerceIn(0.0, 1.0)
    /** How far the needle is from the middle of the record at an angle. */
    fun out(angle: Double): Double { val a = angle * PI / 180; return hypot(PX - ARM * sin(a) - CX, PY + ARM * cos(a) - CY) }
}

/**
 * The full player's record player: the cover is the record's label. Play: the platter starts and the arm swings onto
 * the record; it moves inwards as the song goes on. Pause: the arm lifts and goes back to its rest, the platter slows
 * down and stops. With the battery saver the record doesn't turn, the arm still moves.
 */
internal class Turntable : Region() {
    private val art = ImageView()
    private val turning = record()
    private val lamp = Group(circle(75.0, 925.0, 50.0, "music-deck-glow"), circle(75.0, 925.0, 9.0, "music-deck-lamp"))
    /** The arm: its angle (0: on its rest), and how far it's lifted (0: down). */
    internal val angle = SimpleDoubleProperty(0.0)
    private val lift = SimpleDoubleProperty(0.0)
    private val size = Scale(1.0, 1.0, 0.0, 0.0)
    private val deck = Pane().apply {
        isManaged = false; isMouseTransparent = true; resize(Deck.WIDTH, Deck.HEIGHT); transforms += size
        // What doesn't move is kept as one picture: the record turning over it doesn't draw it again.
        children.addAll(Group(board(), fixed()).apply { isCache = true }, lamp, turning, ImageView(SHINE).apply { x = Deck.CX - Deck.RECORD; y = Deck.CY - Deck.RECORD; fitWidth = Deck.RECORD * 2; fitHeight = Deck.RECORD * 2 },
            Group(arm(shadow = true)).apply {
                // The shadow falls further away the higher the arm is lifted.
                val by = Translate(); by.xProperty().bind(lift.multiply(-16).subtract(6)); by.yProperty().bind(lift.multiply(22).add(10))
                transforms.addAll(by, swing()); opacityProperty().bind(lift.multiply(-0.14).add(0.42))
            },
            Group(arm(shadow = false)).apply {
                val grow = Scale(1.0, 1.0, Deck.PX, Deck.PY); grow.xProperty().bind(lift.multiply(0.018).add(1)); grow.yProperty().bind(grow.xProperty())
                transforms.addAll(swing(), grow)
            })
    }
    private fun swing() = Rotate(0.0, Deck.PX, Deck.PY).also { it.angleProperty().bind(angle) }

    private val turns get() = Music.playing && !Settings.batterySaver
    /** Turns the platter: it gets up to speed, and runs out. */
    private val motor = object : AnimationTimer() {
        private var last = 0L
        private var speed = 0.0
        private var on = false
        override fun handle(now: Long) {
            val s = if (last == 0L) 0.0 else ((now - last) / 1e9).coerceAtMost(0.1)
            last = now
            speed += ((if (turns) 1.0 else 0.0) - speed) * (1 - exp(-s / 0.35))
            if (!turns && speed < 0.01) return stop()
            turning.rotate = (turning.rotate + s * TURN * speed) % 360
        }
        override fun start() { if (!on) { on = true; last = 0L; super.start() } }
        override fun stop() { on = false; speed = 0.0; super.stop() }
    }

    init {
        children += deck
        sceneProperty().addListener { _, _, s -> if (s == null) { motor.stop(); moving?.stop(); moving = null; placed = false } }
        followMusic(this, ticks = true) { follow() }
    }

    private var moving: Timeline? = null
    private var aim = 0.0
    private var placed = false

    private fun follow() {
        // Loading the next song with the needle on the record: it stays there.
        val on = Music.playing || (Music.loading && angle.value > 0)
        lamp.children[0].isVisible = on; lamp.children[1].opacity = if (on) 1.0 else 0.3
        if (turns) motor.start()
        val to = if (on) Deck.angle(if (Music.length > 0) Music.position / Music.length.toDouble() else 0.0) else 0.0
        when {
            // Opened while it plays: it's already there.
            !placed -> { placed = true; aim = to; angle.value = to; lift.value = 0.0 }
            moving != null -> if (abs(to - aim) > 0.8) move(to)
            // To the record or off it, a jump in the song, the next one: lifted over. Else it creeps on.
            abs(to - angle.value) > 0.8 -> move(to)
            else -> angle.value = to
        }
    }

    private fun move(to: Double) {
        moving?.stop()
        aim = to
        val ms = when { to == 0.0 -> 750.0; angle.value == 0.0 -> 850.0; else -> 450.0 }
        moving = Timeline(
            KeyFrame(Duration.ZERO, KeyValue(lift, lift.value), KeyValue(angle, angle.value)),
            KeyFrame(Duration.millis(200.0), KeyValue(lift, 1.0, Interpolator.EASE_OUT), KeyValue(angle, angle.value)),
            KeyFrame(Duration.millis(200 + ms), KeyValue(lift, 1.0), KeyValue(angle, to, Interpolator.EASE_BOTH)),
            KeyFrame(Duration.millis(460 + ms), KeyValue(lift, 0.0, Interpolator.EASE_BOTH))).apply { setOnFinished { moving = null; follow() }; play() }
    }

    private var shown: String? = null
    fun art(url: String?) {
        if (url == shown) return
        shown = url
        (Deck.RECORD * 2 * Deck.LABEL).let { Images.load(art, url?.let(::webAddress), it, it, bias = 0.5) }
    }

    override fun layoutChildren() {
        val k = minOf(width * 0.98 / Deck.WIDTH, height * 0.94 / Deck.HEIGHT, 0.62).coerceAtLeast(0.05)
        size.x = k; size.y = k
        deck.relocate((width - Deck.WIDTH * k) / 2, (height - Deck.HEIGHT * k) / 2)
    }

    private fun board() = Region().apply { styleClass += "music-deck"; setMinSize(Deck.WIDTH, Deck.HEIGHT); setMaxSize(Deck.WIDTH, Deck.HEIGHT) }

    /** What doesn't move: the platter with its dots, the arm's base and rest, the button and the speed slider. */
    private fun fixed() = Group().apply {
        children.addAll(
            circle(Deck.CX, Deck.CY + 6, Deck.PLATTER + 18, "music-deck-well"),
            circle(Deck.CX, Deck.CY, Deck.PLATTER).apply { fill = shade("#9ba0a8", "#3a3d43", "#7c8189", "#2c2e33") },
            // Ninety dots around the platter's edge.
            circle(Deck.CX, Deck.CY, (Deck.PLATTER + Deck.RECORD) / 2).apply { fill = null; stroke = Color.web("#ffffff", 0.55); strokeWidth = 4.4; strokeLineCap = StrokeLineCap.ROUND; strokeDashArray.setAll(0.01, 2 * PI * radius / 90 - 0.01) },
            circle(Deck.PX, Deck.PY + 8, 83.0, "music-deck-well"), circle(Deck.PX, Deck.PY, 80.0, "music-deck-knob"),
            box(Deck.PX - 31, 445.0, 62.0, 30.0, 10.0, "music-deck-dark"),
            circle(75.0, 925.0, 42.0, "music-deck-knob"),
            box(1066.0, 800.0, 14.0, 145.0, 7.0, "music-deck-dark"))
        for (k in 0..4) children += Line(1092.0, 815.0 + k * 29, if (k == 2) 1112.0 else 1104.0, 815.0 + k * 29).apply { styleClass += "music-deck-line" }
        children += box(1050.0, 857.0, 46.0, 31.0, 6.0).apply { fill = LinearGradient(0.0, 0.0, 0.0, 1.0, true, CycleMethod.NO_CYCLE, Stop(0.0, METAL[0]), Stop(0.5, METAL[1]), Stop(1.0, METAL[2])) }
        children += Line(1052.0, 872.5, 1094.0, 872.5).apply { styleClass += "music-deck-mark" }
    }

    /** The record: black, its grooves, the gaps between its songs, the cover and the spindle. Turned as a picture on the graphics card. */
    private fun record(): Pane = Pane().apply {
        val r = Deck.RECORD; val d = r * 2 * Deck.LABEL
        resizeRelocate(Deck.CX - r, Deck.CY - r, r * 2, r * 2); isManaged = false
        children += Circle(r, r, r, Color.web("#0b0b0e"))
        children += ring(r, r * 0.992, r * 0.008, 0.16)
        for (k in 0..22) children += ring(r, r * (0.52 + k * 0.0205), if (k % 6 == 5) r * 0.010 else r * 0.004, if (k % 6 == 5) 0.10 else 0.04)
        children += StackPane(art).apply { styleClass += "music-deck-label"; resizeRelocate(r - d / 2, r - d / 2, d, d); isManaged = false; clip = Circle(d / 2, d / 2, d / 2) }
        children += Circle(r, r, d / 2, null).apply { stroke = Color.web("#0a0a0d"); strokeWidth = 5.0 }
        children += Circle(r, r, 13.0, Color.web("#b9bdc4")).apply { stroke = Color.web("#55585e"); strokeWidth = 2.5 }
        isCache = true; cacheHint = CacheHint.ROTATE
    }

    private fun ring(middle: Double, radius: Double, width: Double, alpha: Double) = Circle(middle, middle, radius, null).apply { stroke = Color.web("#ffffff", alpha); strokeWidth = width }

    /** The arm as it lies on its rest: weight, bearing, bent tube, head and needle. [shadow]: only its outline, in black. */
    private fun arm(shadow: Boolean): List<Node> {
        val x = Deck.PX; val y = Deck.PY
        fun across(half: Double): Paint = if (shadow) Color.BLACK else LinearGradient(x - half, 0.0, x + half, 0.0, false, CycleMethod.NO_CYCLE, METAL.mapIndexed { i, c -> Stop(i / 3.0, c) })
        fun tube(width: Double, paint: Paint) = Path(MoveTo(x, y - 60), LineTo(x, y + 330), CubicCurveTo(x, y + 410, x + 36, y + 420, x + 34, y + 485)).apply { stroke = paint; strokeWidth = width; strokeLineCap = StrokeLineCap.ROUND; fill = null }
        val head = Group(box(x + 12, y + 478, 44.0, 125.0, 10.0).apply { fill = if (shadow) Color.BLACK else Color.web("#1d1e22"); if (!shadow) { stroke = Color.web("#ffffff", 0.22); strokeWidth = 2.5 } })
        head.transforms += Rotate(16.0, x + 34, y + 485)
        val weight = box(x - 31, y - 112, 62.0, 58.0, 10.0).apply { fill = across(34.0); if (!shadow) { stroke = Color.web("#000000", 0.4); strokeWidth = 2.5 } }
        if (shadow) return listOf(tube(16.0, Color.BLACK), weight, Circle(x, y, 37.0, Color.BLACK), head)
        head.children += box(x + 17, y + 535, 34.0, 62.0, 6.0, "music-deck-needle")
        head.children += Line(x + 56, y + 505, x + 82, y + 498).apply { stroke = METAL[1]; strokeWidth = 6.0; strokeLineCap = StrokeLineCap.ROUND }
        return listOf(tube(21.0, Color.web("#000000", 0.55)), tube(16.0, across(12.0)), weight, Line(x - 30, y - 66, x + 30, y - 66).apply { styleClass += "music-deck-mark" },
            Circle(x, y, 37.0, shade("#f1f3f5", "#7d828a")), Circle(x, y, 21.0, Color.web("#26272b")), Circle(x, y, 7.0, Color.web("#b4b9c0")), head)
    }

    private fun circle(x: Double, y: Double, r: Double, vararg style: String) = Circle(x, y, r).apply { styleClass += style }
    private fun box(x: Double, y: Double, w: Double, h: Double, round: Double, vararg style: String) = Rectangle(x, y, w, h).apply { arcWidth = round * 2; arcHeight = round * 2; styleClass += style }
    private fun shade(vararg colours: String) = LinearGradient(0.0, 0.0, 1.0, 1.0, true, CycleMethod.NO_CYCLE, colours.mapIndexed { i, c -> Stop(i / (colours.size - 1.0), Color.web(c)) })

    private companion object {
        /** Degrees a second: one turn every six (a real one would make the cover hard to look at). */
        const val TURN = 60.0
        val METAL = listOf("#8e939b", "#f4f6f8", "#b4b9c0", "#6f747c").map { Color.web(it) }
        /** The lamp's light on the record: two soft beams from the middle. It stays where it is while the record turns. */
        val SHINE: Image by lazy {
            val n = 640; val r = n / 2.0
            WritableImage(n, n).apply { for (py in 0 until n) for (px in 0 until n) {
                val dx = px + 0.5 - r; val dy = py + 0.5 - r; val out = hypot(dx, dy)
                if (out > r) continue
                val a = (atan2(dy, dx) * 180 / PI + 360) % 180
                val beam = (1 - abs(a - 45) / 45).coerceAtLeast(0.0)
                pixelWriter.setColor(px, py, Color.color(1.0, 1.0, 1.0, 0.15 * beam * beam * (if (dx < 0) 0.87 else 1.0) * (r - out).coerceAtMost(1.0)))
            } }
        }
    }
}
