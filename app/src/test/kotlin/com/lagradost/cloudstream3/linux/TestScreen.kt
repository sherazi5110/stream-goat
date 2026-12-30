package com.lagradost.cloudstream3.linux

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Whether windows can be drawn here (CI's Linux has no screen). JavaFX says "already started" also when an earlier start
 * failed, and then waits for ever: so something really has to run on its thread.
 */
object TestScreen {
    val available: Boolean by lazy {
        val drawn = CountDownLatch(1)
        Thread {
            runCatching { javafx.application.Platform.startup {} }
            runCatching { javafx.application.Platform.runLater { drawn.countDown() } }
        }.apply { isDaemon = true }.start()
        drawn.await(10, TimeUnit.SECONDS)
    }
}
