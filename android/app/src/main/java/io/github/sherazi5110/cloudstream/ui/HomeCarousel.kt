// Copyright © 2026–2027 Syed Ali Hamza. Part of Stream Goat, under the GPL-3.0 with the terms in COPYRIGHT.md.
package io.github.sherazi5110.cloudstream.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.animation.core.FastOutSlowInEasing
import kotlin.math.ceil
import kotlin.math.floor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.lagradost.cloudstream3.SearchResponse
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * Home's banner: the top titles on a turning 3D ring. The card in front is the button (OK or a tap opens the title
 * page); ◀ ▶ or a swipe turns the ring, and it turns by itself every few seconds. Landscape cards on TV and tablets,
 * portrait on phones. Light on purpose: only the front card and two each side are drawn, each is one picture with
 * a 3D tilt (no blur, no shadows), and nothing moves while the banner is off screen.
 */
@Stable
class CarouselState {
    /** The ring's turn, in cards (0 = the first title in front). Not wrapped, so it always turns the short way. */
    val turn = Animatable(0f)
    /** How many titles the ring holds now (set by [CarouselBanner]). */
    var count by mutableStateOf(0)
    /**
     * The title drawn in front (the nearest whole turn). Read as derived state: a turn or a swipe changes it only when
     * another card reaches the front, so screens reading it don't recompose on every frame.
     */
    val front: Int by androidx.compose.runtime.derivedStateOf { if (count == 0) 0 else Math.floorMod(turn.value.roundToInt(), count) }
    fun front(n: Int): Int = if (n == 0) 0 else Math.floorMod(turn.value.roundToInt(), n)
    var holding by mutableStateOf(false)
}

/** How many titles the ring holds: 10, or 5 on low-memory devices (most older TV boxes). */
fun carouselTitles(featured: List<SearchResponse>): List<SearchResponse> =
    featured.take(if (io.github.sherazi5110.cloudstream.Memory.saver) 5 else 10)

private val turnEasing = CubicBezierEasing(0.45f, 0.05f, 0.25f, 1f)
/** The banner turning by itself: slower, easing in and out evenly, so no part of the turn rushes. */
private val driftEasing = CubicBezierEasing(0.42f, 0f, 0.3f, 1f)
private const val DRIFT_MS = 2_000
private const val REST_MS = 9_000L

/** Ring position of card [i] when the ring is turned [turn]: −n/2…n/2 cards from the front. */
internal fun ringOffset(i: Int, turn: Float, n: Int): Float {
    var d = (i - turn) % n
    if (d > n / 2f) d -= n
    if (d < -n / 2f) d += n
    return d
}

@Composable
fun CarouselBanner(
    titles: List<SearchResponse>,
    state: CarouselState,
    landscape: Boolean,
    modifier: Modifier = Modifier,
    firstFocus: FocusRequester? = null,
    // The most room the banner (ring and dots) may take; the front card grows to fill it.
    maxHeight: Dp = Dp.Unspecified,
) {
    val n = titles.size
    if (n == 0) return
    val scope = rememberCoroutineScope()
    val list by androidx.compose.runtime.rememberUpdatedState(titles)
    if (state.count != n) state.count = n
    // Turns by itself (Settings → Appearance → Home), also on low-memory devices: one tilt of five pictures.
    // Saver: the banner doesn't turn by itself (each turn loads a title page and a big picture, and animates five cards).
    val saver = io.github.sherazi5110.cloudstream.Memory.saver
    val autoTurn = io.github.sherazi5110.cloudstream.Settings.heroSlider && !saver
    fun turnTo(target: Float) = scope.launch { state.turn.animateTo(target, tween(1100, easing = turnEasing)) }
    fun step(by: Int) { if (n > 1) turnTo(state.turn.targetValue.roundToInt() + by.toFloat()) }
    LaunchedEffect(n, state.holding, autoTurn) {
        // A turn stopped halfway (the remote arrived, the banner left the screen) finishes, so the card drawn in
        // front is the one OK opens.
        if (state.turn.value != state.turn.value.roundToInt().toFloat() && !state.turn.isRunning)
            launch { state.turn.animateTo(state.turn.value.roundToInt().toFloat(), tween(400, easing = turnEasing)) }.join()
        while (autoTurn && n > 1 && !state.holding) {
            delay(REST_MS)
            // In its own job: a tap or swipe meanwhile cancels this turn, not the loop.
            launch { state.turn.animateTo(state.turn.value.roundToInt() + 1f, tween(DRIFT_MS, easing = driftEasing)) }.join()
        }
    }
    var focused by remember { mutableStateOf(false) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current // a light tick when a swipe changes the title
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Landscape: the front card takes about 60% of the width, as tall as the room above the rows allows.
        val roomW = if (maxHeight != Dp.Unspecified) (maxHeight - 41.dp) * (16f / 9f) else 900.dp
        val cardW: Dp = if (landscape) minOf((maxWidth * 0.6f).coerceIn(320.dp, 900.dp), roomW.coerceAtLeast(320.dp))
            else (maxWidth * 0.64f).coerceIn(200.dp, 300.dp)
        val cardH: Dp = if (landscape) cardW * (9f / 16f) else cardW * 1.5f
        val density = LocalDensity.current
        val wPx = with(density) { cardW.toPx() }
        // Spaced as a ring of 10 even when it holds fewer (5 in Saver mode), so it looks and turns the same, just with
        // fewer titles. Only cards within 2.5 places of the front show, faded out at 2.5, so with 5 or more a card
        // goes round the back unseen. Smaller rings (2–4 titles) keep their own spacing.
        val slots = if (n >= 5) maxOf(n, 10) else n
        val slice = 2 * PI / slots
        // The ring's radius: the cards just touch, plus a little space.
        // At least far enough apart that the side cards stand clear of the front one (rings of 2 or 3 titles).
        // Side cards are drawn smaller than the front one (sideSize), so the ring is sized for them.
        val sideSize = if (landscape) 0.75f else 0.85f
        val ringW = wPx * (1f + sideSize) / 2f
        val radius = if (n < 2) 0f else maxOf((ringW / 2f) / tan(PI / slots).toFloat() + ringW * 0.08f, ringW * 0.75f)
        val camera = radius * 2.2f
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier.fillMaxWidth().height(cardH + 24.dp)
                    .then(if (firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier)
                    .onFocusChanged { focused = it.hasFocus; state.holding = it.hasFocus }
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionLeft -> { step(-1); true }
                            Key.DirectionRight -> { step(1); true }
                            else -> false
                        }
                    }
                    .card(androidx.compose.ui.graphics.RectangleShape, focusScale = 1f, focusBorder = false) { openTitle(list[state.front(list.size)]) }
                    .pointerInput(n, wPx) {
                        // A short, easy swipe: a third of a card's width moves the ring one card, a flick carries it
                        // on to the next, one title at a time (#161), and a small push in one direction is enough (no spring back).
                        val perCard = wPx * 0.35f
                        val tracker = VelocityTracker()
                        var startTurn = 0f
                        fun settle() {
                            val v = -tracker.calculateVelocity().x / perCard // cards per second
                            val now = state.turn.value
                            val moved = now - startTurn
                            val target = when {
                                abs(v) > 1.2f -> if (v > 0) floor(now) + 1f else ceil(now) - 1f
                                moved > 0.15f -> ceil(now)
                                moved < -0.15f -> floor(now)
                                else -> now.roundToInt().toFloat()
                            }
                            if (target.roundToInt() != startTurn.roundToInt()) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            scope.launch { state.turn.animateTo(target, tween(620, easing = FastOutSlowInEasing), initialVelocity = v.coerceIn(-3f, 3f)) }
                            state.holding = focused
                        }
                        // Takes the finger as soon as it moves more sideways than up or down, before the page's own
                        // scrolling does, so a slanted swipe turns the ring without moving the page up and down.
                        // A mostly vertical drag is left to the page.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (n < 2) return@awaitEachGesture
                            val slop = viewConfiguration.touchSlop / 2f
                            var sx = 0f; var sy = 0f
                            var turning = false
                            try { while (true) {
                                val e = awaitPointerEvent()
                                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                                if (!c.pressed) { if (turning) { turning = false; settle() }; break }
                                val d = c.positionChange()
                                if (!turning) {
                                    if (c.isConsumed) break
                                    sx += d.x; sy += d.y
                                    if (abs(sy) > slop * 2 && abs(sy) > abs(sx)) break
                                    if (abs(sx) > slop && abs(sx) > abs(sy)) {
                                        turning = true
                                        tracker.resetTracking()
                                        state.holding = true
                                        scope.launch { state.turn.stop() }
                                        startTurn = state.turn.value
                                    } else continue
                                }
                                c.consume()
                                tracker.addPosition(c.uptimeMillis, c.position)
                                scope.launch { state.turn.snapTo(state.turn.value - d.x / perCard) }
                            } } finally { if (turning && state.holding && !state.turn.isRunning) settle() }
                        }
                    }
                    .pointerInput(n, wPx) {
                        detectTapGestures { pos ->
                            // A tap on a side card brings it to the front; on the front card it opens the title.
                            val dx = pos.x - size.width / 2f
                            val side = when {
                                abs(dx) < wPx / 2f -> 0
                                dx < 0 -> -1
                                else -> 1
                            }
                            if (side == 0 || n < 2) openTitle(list[state.front(list.size)]) else step(side)
                        }
                    },
                contentAlignment = Alignment.TopCenter,
            ) {
                // Only which cards show and their order are read here; their movement is read while drawing, so a
                // turn redraws the five cards without composing them again each frame.
                val shown by remember(n) { androidx.compose.runtime.derivedStateOf { (0 until n).filter { abs(ringOffset(it, state.turn.value, n)) <= 2.5f } } }
                for (i in shown) key(titles[i].url) {
                    val order by remember(n, i) { androidx.compose.runtime.derivedStateOf { (abs(ringOffset(i, state.turn.value, n)) * 2).roundToInt() } }
                    val isFront by remember(n, i) { androidx.compose.runtime.derivedStateOf { abs(ringOffset(i, state.turn.value, n)) < 0.5f } }
                    val near by remember(n, i) { androidx.compose.runtime.derivedStateOf { abs(ringOffset(i, state.turn.value, n)) <= (if (saver) 0.5f else 1.5f) } }
                    CarouselCard(titles[i], landscape, front = isFront, ring = focused && isFront, load = near,
                        modifier = Modifier.padding(top = 12.dp).size(cardW, cardH).zIndex(-order.toFloat())
                            .graphicsLayer {
                                val d = ringOffset(i, state.turn.value, n)
                                val a = d * slice
                                val z = (radius * cos(a) - radius).toFloat()
                                // The card in front is the big one; the others shrink as they turn away from it.
                                val scale = (camera / (camera - z)).toFloat() * (1f - (1f - sideSize) * abs(d).coerceAtMost(1f))
                                translationX = (radius * sin(a)).toFloat() * scale
                                scaleX = scale; scaleY = scale
                                rotationY = (-a * 180 / PI).toFloat() * 0.9f
                                cameraDistance = 14f * density.density
                                // Fades without an extra picture buffer per card.
                                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                                alpha = (1f - abs(d) * 0.22f).coerceIn(0f, 1f) * (if (abs(d) > 2f) ((2.5f - abs(d)) * 2f).coerceAtLeast(0f) else 1f)
                            })
                }
            }
            if (n > 1) Row(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val front = state.front
                repeat(n) { i ->
                    if (landscape) Box(Modifier.size(width = if (i == front) 20.dp else 7.dp, height = 7.dp)
                        .background(if (i == front) Palette.text else Color.White.copy(alpha = 0.35f), CircleShape))
                    else Box(Modifier.size(width = if (i == front) 26.dp else 8.dp, height = 8.dp)
                        .background(if (i == front) Palette.chosen else Color.White.copy(alpha = 0.32f), CircleShape))
                }
            }
        }
    }
}

@Composable
private fun CarouselCard(item: SearchResponse, landscape: Boolean, front: Boolean, ring: Boolean, load: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(22.dp)
    // The title's page (backdrop, year, plot) is loaded only for the front card and its neighbours, once they get
    // there; the cards further round show the catalog's own picture.
    var wanted by remember(item.url) { mutableStateOf(load) }
    if (load) wanted = true
    val details = rememberDetails(item.apiName.takeIf { wanted }, item.url)
    val info = if (landscape) rememberMetadata(details) else null
    val art = io.github.sherazi5110.cloudstream.Metadata.artwork
    val picture = if (landscape) info?.backdrop?.takeIf { art } ?: details?.backgroundPosterUrl ?: details?.posterUrl ?: item.posterUrl
        else details?.posterUrl ?: item.posterUrl
    Box(modifier.clip(shape).background(Palette.surface)
        .then(if (ring) Modifier.border(3.dp, Color.White, shape) else Modifier)) {
        NetImage(picture, Modifier.fillMaxSize(), details?.posterHeaders ?: item.posterHeaders, placeholder = false)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = if (landscape) 22.dp else 14.dp, vertical = if (landscape) 18.dp else 14.dp)) {
            Text(item.name, style = if (landscape) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val facts = listOfNotNull(details?.year?.toString(), details?.duration?.takeIf { it > 0 }?.let { formatMinutes(it) },
                (details?.score?.toString(10) ?: item.scoreText())?.takeIf { it != "0" }?.let { "★ $it" })
            if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f),
                maxLines = 1, modifier = Modifier.padding(top = 2.dp))
            if (front && landscape) (details?.plot?.takeIf { it.isNotBlank() } ?: info?.overview)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f), maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}
