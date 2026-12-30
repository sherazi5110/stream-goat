package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Os
import com.sun.jna.Function
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import javafx.animation.AnimationTimer
import javafx.animation.PauseTransition
import javafx.scene.Node
import javafx.scene.control.ScrollPane
import javafx.scene.input.MouseEvent
import javafx.scene.input.ScrollEvent
import javafx.scene.layout.Region
import javafx.util.Duration
import kotlin.math.abs
import kotlin.math.exp

/**
 * Moves something a little further towards where it should be on every frame drawn. Scroll events don't arrive in step
 * with the screen (none in one frame, two in the next); following them through this turns that into an even movement.
 * It replaces an animation restarted for each event, which stopped and sped up again 60 times a second on a trackpad.
 * Positions are in pixels.
 */
class Glide(private val read: () -> Double, private val write: (Double) -> Unit, private val done: () -> Unit = {}) {
    private var target = 0.0
    /** Kept here, not read back: a page rounds its position to whole pixels, and a slow scroll would never add up to one. */
    private var at = 0.0
    private var written = 0.0
    private var smoothing = PAD
    private var lastFrame = 0L
    var running = false
        private set

    private val timer = object : AnimationTimer() {
        override fun handle(now: Long) {
            val seconds = if (lastFrame == 0L) 1 / 60.0 else ((now - lastFrame) / 1e9).coerceIn(0.001, 0.05)
            lastFrame = now
            // Moved by something else meanwhile (the keyboard, rows added above): carry on from there.
            val moved = read() - written
            if (abs(moved) > 1.0) { at += moved; target += moved }
            at = step(at, target, seconds, smoothing)
            write(at)
            written = read()
            if (at == target) this@Glide.stop()
        }
    }

    /** Scrolls [by] pixels more, within [range]. */
    fun by(by: Double, range: ClosedFloatingPointRange<Double>, smoothing: Double) =
        to((if (running) target else read()) + by, range, smoothing)

    fun to(position: Double, range: ClosedFloatingPointRange<Double>, smoothing: Double) {
        target = position.coerceIn(range)
        this.smoothing = smoothing
        if (running) return
        running = true
        lastFrame = 0
        at = read()
        written = at
        timer.start()
    }

    fun stop() {
        if (!running) return
        timer.stop()
        running = false
        done()
    }

    companion object {
        /** Seconds to cover about two thirds of the way: just enough to even out a trackpad's events… */
        const val PAD = 0.030
        /** …and longer for a mouse wheel, whose notches are big jumps. */
        const val WHEEL = 0.065

        fun step(at: Double, target: Double, seconds: Double, smoothing: Double): Double {
            val left = target - at
            return if (abs(left) < 0.4) target else at + left * (1 - exp(-seconds / smoothing))
        }
    }
}

/** How a scroll event moves the page. */
object Wheel {
    /** A wheel notch is only 40 pixels in JavaFX (a few on a Mac): a notch should go about half a card row. */
    private const val NOTCH = 3.2

    /** A trackpad (or a Magic Mouse) already sends the exact distance the fingers moved, and its own momentum. */
    fun precise(e: ScrollEvent): Boolean = Os.isMac && (e.isInertia || e.touchCount > 0 || MacScroll.precise() ?: true)

    fun gain(precise: Boolean) = if (precise) 1.0 else NOTCH
    fun smoothing(precise: Boolean) = if (precise) Glide.PAD else Glide.WHEEL

    // Fingers never move perfectly straight: which way a swipe goes is decided over its last few events, so a sideways
    // swipe over a row moves the row, and a vertical one with a little drift moves the page.
    private var x = 0.0
    private var y = 0.0
    private var sideways = false
    private var last = 0L
    private var lastEvent: Any? = null

    fun sideways(e: ScrollEvent): Boolean {
        if (e.isShiftDown) return true
        // The page asks first and the row under the pointer second, about the same event.
        val id = Triple(e.deltaX, e.deltaY, System.identityHashCode(e.eventType))
        val now = System.nanoTime() / 1_000_000
        if (id == lastEvent && now - last < 4) return sideways
        lastEvent = id
        return decide(e.deltaX, e.deltaY, now)
    }

    internal fun decide(dx: Double, dy: Double, nowMs: Long): Boolean {
        val fresh = nowMs - last > 150
        last = nowMs
        if (fresh) { x = 0.0; y = 0.0 }
        x = x * 0.8 + abs(dx)
        y = y * 0.8 + abs(dy)
        return when {
            fresh -> x > y
            sideways -> y < x * 2
            else -> x > y * 2
        }.also { sideways = it }
    }
}

/**
 * Whether the scroll event macOS is delivering comes from a trackpad (exact distances) or a mouse wheel (notches):
 * JavaFX hands both over the same way. Asks AppKit; null when that isn't possible.
 */
object MacScroll {
    private const val SCROLL_WHEEL = 22L
    private val objc: NativeLibrary? by lazy {
        if (!Os.isMac) null
        else runCatching { NativeLibrary.getInstance("/usr/lib/libobjc.A.dylib") }.recoverCatching { NativeLibrary.getInstance("objc") }.getOrNull()
    }
    private val send: Function? by lazy { objc?.getFunction("objc_msgSend") }
    private fun selector(name: String): Pointer = objc!!.getFunction("sel_registerName").invokePointer(arrayOf(name))
    private val currentEvent by lazy { selector("currentEvent") }
    private val type by lazy { selector("type") }
    private val hasPrecise by lazy { selector("hasPreciseScrollingDeltas") }
    private val app: Pointer? by lazy {
        val cls = objc!!.getFunction("objc_getClass").invokePointer(arrayOf("NSApplication"))
        cls?.let { send!!.invokePointer(arrayOf(it, selector("sharedApplication"))) }
    }
    private var broken = false

    /** For the event being delivered now (on the UI thread, which on a Mac is AppKit's own). */
    fun precise(): Boolean? {
        if (!Os.isMac || broken) return null
        return try {
            val event = app?.let { send!!.invokePointer(arrayOf(it, currentEvent)) }
            event?.let { precise(it) }
        } catch (t: Throwable) {
            broken = true
            null
        }
    }

    /** For an NSEvent; null when it isn't a scroll event (asking one about its distances is an error). */
    internal fun precise(event: Pointer): Boolean? {
        val send = send ?: return null
        if (send.invokeLong(arrayOf(event, type)) != SCROLL_WHEEL) return null
        return send.invokeInt(arrayOf(event, hasPrecise)) and 0xff != 0
    }
}

/** Marks a page's own scrolling area (a page can have others: a side list, a menu). */
internal const val PAGE_SCROLL = "app.pageScroll"

/** Vertical page scrolling: a trackpad moves the page exactly as far as the fingers, a wheel notch about half a row. */
fun pageScroll(content: Node): ScrollPane = ScrollPane(content).apply {
    properties[PAGE_SCROLL] = true
    isFitToWidth = true
    // As tall as the room there is, never as its content: that made pages reach past the bottom of the window.
    minHeight = 0.0
    hbarPolicy = ScrollPane.ScrollBarPolicy.NEVER
    vbarPolicy = ScrollPane.ScrollBarPolicy.AS_NEEDED
    fun range() = ((this.content as Region).height - viewportBounds.height).coerceAtLeast(0.0)
    // While the page moves, what passes under the pointer doesn't light up and grow: each of those redrew a card with
    // its shadow, several times a second. It's back as soon as the page rests or the mouse moves.
    val rest = PauseTransition(Duration.millis(90.0))
    rest.setOnFinished { this.content?.isMouseTransparent = false }
    val glide = Glide({ vvalue * range() }, { p -> range().let { if (it > 0) vvalue = (p / it).coerceIn(0.0, 1.0) } }, { rest.playFromStart() })
    fun awake() { rest.stop(); this.content?.isMouseTransparent = false }
    addEventFilter(MouseEvent.MOUSE_MOVED) { if (!glide.running) awake() }
    addEventFilter(MouseEvent.MOUSE_PRESSED) { glide.stop(); awake() }
    // Closed in the middle of a scroll: nothing left running.
    sceneProperty().addListener { _, _, s -> if (s == null) { glide.stop(); awake() } }
    addEventFilter(ScrollEvent.SCROLL) { e ->
        if (Wheel.sideways(e)) { if (!glide.running) awake(); return@addEventFilter }
        val range = range()
        if (e.deltaY == 0.0 || range <= 0) return@addEventFilter
        val precise = Wheel.precise(e)
        rest.stop()
        this.content.isMouseTransparent = true
        glide.by(-e.deltaY * Wheel.gain(precise), 0.0..range, Wheel.smoothing(precise))
        // Already at the edge: no frame will come to end it.
        if (!glide.running) rest.playFromStart()
        e.consume()
    }
}
