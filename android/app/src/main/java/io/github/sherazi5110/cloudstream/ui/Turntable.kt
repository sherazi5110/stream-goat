// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import io.github.sherazi5110.cloudstream.Memory
import io.github.sherazi5110.cloudstream.Music
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Where things are on the record player, in parts of its height (its width is [WIDTH]): the same on Android and the
 * desktop. The arm's angle is 0 on its rest (straight down) and grows clockwise, over the record.
 */
internal object Deck {
    const val WIDTH = 1.16f
    val centre = Offset(0.5f, 0.5f)
    const val PLATTER = 0.45f
    const val RECORD = 0.43f
    /** The cover, in parts of the record. */
    const val LABEL = 0.46f
    val pivot = Offset(1.045f, 0.135f)
    /** From the pivot to the needle. */
    const val ARM = 0.60f
    /** The needle at the record's edge, and at the label. */
    const val FIRST = 18.4f
    const val LAST = 35.9f
    val button = Offset(0.075f, 0.925f)

    /** The arm's angle with this much of the song played (0..1). */
    fun angle(played: Float) = FIRST + (LAST - FIRST) * played.coerceIn(0f, 1f)
    /** Where the needle is at an angle. */
    fun needle(angle: Float): Offset { val a = angle * PI / 180; return Offset(pivot.x - ARM * sin(a).toFloat(), pivot.y + ARM * cos(a).toFloat()) }
}

/** How the arm stands: its angle, and how far it's lifted (0: down). [TurntableTest] reads it. */
internal class Tonearm(playing: Boolean, played: Float) {
    val angle = Animatable(if (playing) Deck.angle(played) else 0f)
    val lift = Animatable(0f)

    /** Off its rest and down on the record; from there it follows the song. */
    suspend fun play(played: () -> Float) {
        if (abs(angle.value - Deck.angle(played())) > 0.8f) move(Deck.angle(played()), 850)
        else lift.animateTo(0f, tween(160))
        snapshotFlow { Deck.angle(played()) }.collect { to ->
            // A jump in the song (or the next one): the needle is lifted over; else it creeps on, about once a second.
            val by = abs(to - angle.value)
            if (by > 0.8f) move(to, 450) else if (by > 0.06f) angle.snapTo(to)
        }
    }

    /** Up from the record and back on its rest. */
    suspend fun rest() { if (angle.value > 0f || lift.value > 0f) move(0f, 750) }

    private suspend fun move(to: Float, ms: Int) {
        lift.animateTo(1f, tween(200, easing = LinearOutSlowInEasing))
        angle.animateTo(to, tween(ms, easing = FastOutSlowInEasing))
        lift.animateTo(0f, tween(260))
    }
}

/**
 * The full player's record player: the cover is the record's label. Play: the platter starts and the arm swings onto
 * the record; it moves inwards as the song goes on. Pause: the arm lifts and goes back to its rest, the platter slows
 * down and stops. In Saver the record doesn't turn (that redraws the screen all the time), the arm still moves.
 */
@Composable
internal fun Turntable(art: String?, modifier: Modifier, arm: Tonearm = remember { Snapshot.withoutReadObservation { Tonearm(Music.playing, played()) } }) {
    val still = LocalInspectionMode.current
    val playing = Music.playing
    // Loading the next song with the needle on the record: it stays there.
    val lying by remember(arm) { derivedStateOf { arm.angle.value > 0f } }
    val on = playing || (Music.loading && lying)
    if (!still) LaunchedEffect(on) {
        if (on) arm.play(::played)
        // A pause this short is only the player catching up.
        else { delay(150); arm.rest() }
    }

    // The platter gets up to speed and runs out, as a real one does.
    val turns = playing && !still && !Memory.saver
    var turned by remember { mutableFloatStateOf(0f) }
    val speed = remember { Animatable(if (turns) 1f else 0f) }
    if (!still) {
        LaunchedEffect(turns) { speed.animateTo(if (turns) 1f else 0f, tween(if (turns) 900 else 1200, easing = LinearOutSlowInEasing)) }
        LaunchedEffect(turns) {
            var last = 0L
            while (turns || speed.value > 0.002f) withFrameNanos { now ->
                if (last != 0L) turned = (turned + (now - last) / 1e9f * TURN * speed.value) % 360f
                last = now
            }
        }
    }

    val accent = Palette.accent
    // In the theme's colour: its card colour as it looks on the page (Glass's is see-through).
    val base = lerp(Palette.surfaceHigh.compositeOver(Palette.background.copy(alpha = 1f)), Color(0xFF101114), 0.25f)
    BoxWithConstraints(modifier.aspectRatio(Deck.WIDTH, matchHeightConstraintsFirst = false).shadow(22.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp))
        .drawWithCache {
            val u = size.height
            val wood = Brush.linearGradient(listOf(lerp(base, Color.White, 0.13f), base, lerp(base, Color.Black, 0.35f)), Offset.Zero, Offset(size.width, size.height))
            onDrawBehind { drawRect(wood); drawDeck(u, accent) }
        }.border(1.dp, Color.White.copy(alpha = 0.13f), RoundedCornerShape(26.dp))) {
        val u = maxHeight
        // The button's light: on while it plays.
        Box(Modifier.offset(u * (Deck.button.x - 0.05f), u * (Deck.button.y - 0.05f)).size(u * 0.1f).drawBehind {
            if (on) { drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.55f), Color.Transparent)), radius = size.minDimension / 2); drawCircle(accent, radius = size.minDimension * 0.09f) }
            else drawCircle(accent.copy(alpha = 0.28f), radius = size.minDimension * 0.09f)
        })
        // Its own layer: turning it doesn't draw it again.
        Box(Modifier.offset(u * (Deck.centre.x - Deck.RECORD), u * (Deck.centre.y - Deck.RECORD)).size(u * Deck.RECORD * 2)
            .graphicsLayer { rotationZ = turned; compositingStrategy = CompositingStrategy.Offscreen }
            .drawBehind { drawRecord() }, contentAlignment = Alignment.Center) {
            NetImage(art, Modifier.fillMaxSize(Deck.LABEL).clip(CircleShape).border(2.dp, Color(0xFF0A0A0D), CircleShape))
            Box(Modifier.size(u * 0.026f).drawBehind { drawCircle(Color(0xFFB9BDC4)); drawCircle(Color(0xFF55585E), style = Stroke(1.5f)) })
        }
        // The light on the record stays where the lamp is.
        Box(Modifier.offset(u * (Deck.centre.x - Deck.RECORD), u * (Deck.centre.y - Deck.RECORD)).size(u * Deck.RECORD * 2).drawBehind { drawShine() })
        val middle = TransformOrigin(Deck.pivot.x / Deck.WIDTH, Deck.pivot.y)
        // The arm's shadow falls further away the higher it's lifted.
        Box(Modifier.fillMaxSize().graphicsLayer {
            transformOrigin = middle; rotationZ = arm.angle.value
            val up = arm.lift.value
            translationX = -size.height * (0.006f + 0.016f * up); translationY = size.height * (0.010f + 0.022f * up)
            alpha = 0.42f - 0.14f * up
        }.drawBehind { drawArm(accent, shadow = true) })
        Box(Modifier.fillMaxSize().graphicsLayer {
            transformOrigin = middle; rotationZ = arm.angle.value
            val grow = 1f + 0.018f * arm.lift.value; scaleX = grow; scaleY = grow
        }.drawBehind { drawArm(accent, shadow = false) })
    }
}

private fun played() = if (Music.length > 0) Music.position / Music.length.toFloat() else 0f

/** Degrees a second: one turn every six (a real one would make the cover hard to look at). */
private const val TURN = 60f

private val Metal = listOf(Color(0xFF8E939B), Color(0xFFF4F6F8), Color(0xFFB4B9C0), Color(0xFF6F747C))

/** What doesn't move: the platter with its dots, the arm's base and rest, the button and the speed slider. */
private fun DrawScope.drawDeck(u: Float, accent: Color) {
    fun at(x: Float, y: Float) = Offset(x * u, y * u)
    val dark = Color(0xFF15161A)
    val line = Color.White.copy(alpha = 0.13f)
    val c = at(Deck.centre.x, Deck.centre.y)
    // The well around the platter, the platter, its strobe dots.
    drawCircle(Color.Black.copy(alpha = 0.35f), radius = (Deck.PLATTER + 0.018f) * u, center = c + Offset(0f, 0.006f * u))
    drawCircle(Brush.linearGradient(listOf(Color(0xFF9BA0A8), Color(0xFF3A3D43), Color(0xFF7C8189), Color(0xFF2C2E33)), at(0.1f, 0.1f), at(0.9f, 0.9f)), radius = Deck.PLATTER * u, center = c)
    for (k in 0 until 90) { val a = k * 2 * PI / 90; drawCircle(Color.White.copy(alpha = 0.55f), radius = 0.0022f * u, center = c + Offset(cos(a).toFloat(), sin(a).toFloat()) * ((Deck.PLATTER + Deck.RECORD) / 2 * u)) }
    // The arm's base and its rest.
    val p = at(Deck.pivot.x, Deck.pivot.y)
    drawCircle(Color.Black.copy(alpha = 0.25f), radius = 0.083f * u, center = p + Offset(0f, 0.008f * u))
    drawCircle(Brush.linearGradient(listOf(Color(0xFF4A4D54), Color(0xFF1B1C20)), p - at(0.07f, 0.07f), p + at(0.07f, 0.07f)), radius = 0.08f * u, center = p)
    drawCircle(line, radius = 0.08f * u, center = p, style = Stroke(0.003f * u))
    drawRoundRect(dark, at(Deck.pivot.x - 0.031f, 0.445f), Size(0.062f * u, 0.030f * u), CornerRadius(0.01f * u))
    drawRoundRect(line, at(Deck.pivot.x - 0.031f, 0.445f), Size(0.062f * u, 0.030f * u), CornerRadius(0.01f * u), style = Stroke(0.0025f * u))
    // Start / stop.
    val b = at(Deck.button.x, Deck.button.y)
    drawCircle(Brush.linearGradient(listOf(Color(0xFF50535A), Color(0xFF202126)), b - at(0.04f, 0.04f), b + at(0.04f, 0.04f)), radius = 0.042f * u, center = b)
    drawCircle(line, radius = 0.042f * u, center = b, style = Stroke(0.003f * u))
    // The speed slider.
    drawRoundRect(dark, at(1.066f, 0.80f), Size(0.014f * u, 0.145f * u), CornerRadius(0.007f * u))
    for (k in 0..4) drawLine(line, at(1.092f, 0.815f + k * 0.029f), at(if (k == 2) 1.112f else 1.104f, 0.815f + k * 0.029f), 0.003f * u)
    drawRoundRect(Brush.verticalGradient(Metal.take(3), 0.857f * u, 0.888f * u), at(1.050f, 0.857f), Size(0.046f * u, 0.031f * u), CornerRadius(0.006f * u))
    drawLine(accent, at(1.052f, 0.8725f), at(1.094f, 0.8725f), 0.004f * u)
}

/** The record: black, its grooves, and the gaps between its songs. */
private fun DrawScope.drawRecord() {
    val r = size.minDimension / 2
    drawCircle(Color(0xFF0B0B0E))
    drawCircle(Color.White.copy(alpha = 0.16f), radius = r * 0.992f, style = Stroke(r * 0.008f))
    for (k in 0..22) drawCircle(Color.White.copy(alpha = if (k % 6 == 5) 0.10f else 0.04f), radius = r * (0.52f + k * 0.0205f), style = Stroke(if (k % 6 == 5) r * 0.010f else r * 0.004f))
}

private fun DrawScope.drawShine() {
    drawCircle(Brush.sweepGradient(0f to Color.Transparent, 0.06f to Color.White.copy(alpha = 0.03f), 0.125f to Color.White.copy(alpha = 0.15f), 0.19f to Color.White.copy(alpha = 0.03f), 0.25f to Color.Transparent,
        0.5f to Color.Transparent, 0.56f to Color.White.copy(alpha = 0.03f), 0.625f to Color.White.copy(alpha = 0.13f), 0.69f to Color.White.copy(alpha = 0.03f), 0.75f to Color.Transparent, 1f to Color.Transparent))
}

/** The arm as it lies on its rest: weight, bearing, bent tube, head and needle. [shadow]: only its outline, in black. */
private fun DrawScope.drawArm(accent: Color, shadow: Boolean) {
    val u = size.height
    val p = Offset(Deck.pivot.x * u, Deck.pivot.y * u)
    fun at(x: Float, y: Float) = p + Offset(x * u, y * u)
    fun across(half: Float) = if (shadow) Brush.linearGradient(listOf(Color.Black, Color.Black)) else Brush.horizontalGradient(Metal, p.x - half * u, p.x + half * u)
    val tube = Path().apply {
        moveTo(at(0f, -0.06f).x, at(0f, -0.06f).y); lineTo(at(0f, 0.33f).x, at(0f, 0.33f).y)
        cubicTo(at(0f, 0.41f).x, at(0f, 0.41f).y, at(0.036f, 0.42f).x, at(0.036f, 0.42f).y, at(0.034f, 0.485f).x, at(0.034f, 0.485f).y)
    }
    if (!shadow) drawPath(tube, Color.Black.copy(alpha = 0.55f), style = Stroke(0.021f * u, cap = StrokeCap.Round))
    drawPath(tube, across(0.012f), style = Stroke(0.016f * u, cap = StrokeCap.Round))
    // The weight at the back.
    drawRoundRect(across(0.034f), at(-0.031f, -0.112f), Size(0.062f * u, 0.058f * u), CornerRadius(0.010f * u))
    if (!shadow) {
        drawRoundRect(Color.Black.copy(alpha = 0.4f), at(-0.031f, -0.112f), Size(0.062f * u, 0.058f * u), CornerRadius(0.010f * u), style = Stroke(0.0025f * u))
        drawLine(accent, at(-0.030f, -0.066f), at(0.030f, -0.066f), 0.005f * u)
    }
    // The bearing.
    drawCircle(if (shadow) across(0.04f) else Brush.linearGradient(listOf(Color(0xFFF1F3F5), Color(0xFF7D828A)), at(-0.03f, -0.03f), at(0.03f, 0.03f)), radius = 0.037f * u, center = p)
    if (!shadow) { drawCircle(Color(0xFF26272B), radius = 0.021f * u, center = p); drawCircle(Color(0xFFB4B9C0), radius = 0.007f * u, center = p) }
    // The head, turned towards the middle of the record, with the needle at its end.
    rotate(HEAD, at(0.034f, 0.485f)) {
        drawRoundRect(if (shadow) Color.Black else Color(0xFF1D1E22), at(0.012f, 0.478f), Size(0.044f * u, 0.125f * u), CornerRadius(0.010f * u))
        if (!shadow) {
            drawRoundRect(accent, at(0.017f, 0.535f), Size(0.034f * u, 0.062f * u), CornerRadius(0.006f * u))
            drawRoundRect(Color.White.copy(alpha = 0.22f), at(0.012f, 0.478f), Size(0.044f * u, 0.125f * u), CornerRadius(0.010f * u), style = Stroke(0.0025f * u))
            drawLine(Metal[1], at(0.056f, 0.505f), at(0.082f, 0.498f), 0.006f * u, StrokeCap.Round)
        }
    }
}

/** How far the head is turned in from the tube. */
private const val HEAD = 16f
