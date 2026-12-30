package com.lagradost.cloudstream3.linux.ui

import javafx.animation.AnimationTimer
import javafx.event.EventHandler
import javafx.scene.Node
import javafx.scene.Parent
import javafx.scene.control.ScrollPane
import javafx.scene.input.InputEvent
import javafx.scene.input.KeyEvent
import javafx.scene.input.MouseEvent
import javafx.scene.input.ScrollEvent
import javafx.scene.layout.Region
import kotlin.math.abs

/**
 * Where a page is scrolled to: every scrolling area in it, and how far each row was moved sideways. Pages draw
 * themselves again when they come back (what was watched meanwhile, new favourites), which used to leave Home, Live TV,
 * the library and Settings at the top after Back.
 */
class Place @PublishedApi internal constructor(private val scrolls: List<Pair<ScrollPane, Double>>, private val rows: Map<String, Double>) {

    /** One try; true when everything is where it was. */
    private fun apply(page: Node): Boolean {
        var there = true
        for ((pane, offset) in scrolls) {
            val range = pane.range()
            if (range <= 0) { if (offset > 1) there = false; continue }
            val value = (offset / range).coerceIn(0.0, 1.0)
            if (abs(pane.vvalue - value) * range > 0.5) pane.vvalue = value
            if (offset > range + 1) there = false
        }
        if (rows.isNotEmpty()) shelves(page).forEach { (key, shelf) -> rows[key]?.let { if (!shelf.jump(it)) there = false } }
        return there
    }

    /**
     * Puts [page] back, at once and then on the next frames while it lays itself out (rows still loading make it
     * longer). Gives way as soon as someone scrolls, clicks or presses a key.
     */
    fun restore(page: Parent) {
        if (scrolls.all { it.second < 1 } && rows.isEmpty()) return
        (page.properties[TIMER] as? Runnable)?.run()
        page.applyCss()
        page.layout()
        apply(page)
        val started = System.nanoTime()
        var steady = 0
        lateinit var stop: () -> Unit
        val timer = object : AnimationTimer() {
            override fun handle(now: Long) {
                steady = if (apply(page)) steady + 1 else 0
                if (steady >= 12 || System.nanoTime() - started > 4_000_000_000L || page.scene == null) stop()
            }
        }
        val taken = EventHandler<InputEvent> { stop() }
        val events = listOf(ScrollEvent.SCROLL, MouseEvent.MOUSE_PRESSED, KeyEvent.KEY_PRESSED)
        stop = {
            timer.stop()
            events.forEach { page.removeEventFilter(it, taken) }
            page.properties -= TIMER
        }
        events.forEach { page.addEventFilter(it, taken) }
        page.properties[TIMER] = Runnable { stop() }
        timer.start()
    }

    companion object {
        private const val KEY = "app.place"
        private const val TIMER = "app.place.timer"

        private fun ScrollPane.range() = (((content as? Region)?.height ?: 0.0) - viewportBounds.height).coerceAtLeast(0.0)

        private fun walk(n: Node, visit: (Node) -> Unit) {
            visit(n)
            if (n is ScrollPane) n.content?.let { walk(it, visit) }
            // A row's cards hold nothing that scrolls.
            else if (n is Parent && n !is Shelf) n.childrenUnmodifiable.forEach { walk(it, visit) }
        }

        /** The page's rows by title (and which one, when two share a title). */
        private fun shelves(page: Node): List<Pair<String, Shelf>> {
            val seen = HashMap<String, Int>()
            return buildList {
                walk(page) { n -> if (n is Shelf) add("${n.title}#${seen.merge(n.title, 1, Int::plus)}" to n) }
            }
        }

        fun of(page: Node): Place {
            val scrolls = ArrayList<Pair<ScrollPane, Double>>()
            walk(page) { n -> if (n is ScrollPane) scrolls += n to n.vvalue * n.range() }
            return Place(scrolls, shelves(page).filter { it.second.moved > 1 }.associate { it.first to it.second.moved })
        }

        /** Before [page] is covered or left. */
        fun save(page: Node?) { page?.let { it.properties[KEY] = of(it) } }

        /** After [page] is shown and has drawn itself again. */
        fun back(page: Node?) {
            val place = page?.properties?.remove(KEY) as? Place ?: return
            (page as? Parent)?.let { place.restore(it) }
        }

        /** The page goes somewhere else now: whatever was being put back isn't wanted any more. */
        fun forget(page: Node?) {
            page?.properties?.remove(KEY)
            (page?.properties?.get(TIMER) as? Runnable)?.run()
        }

        /** Runs [render], which draws (part of) [page] again, and keeps it where it was. */
        inline fun keep(page: Parent, render: () -> Unit) {
            if (page.scene == null) return render()
            val place = of(page)
            render()
            place.restore(page)
        }
    }
}
