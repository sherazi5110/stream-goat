package io.github.sherazi5110.cloudstream.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The player's sleep timer: pause after some minutes, or at the end of this episode (no next episode then). Kept
 * outside the player, so it keeps counting when the next episode starts. Not saved: closing the app ends it.
 */
object SleepTimer {
    /** When to pause (wall clock, ms), or 0. */
    var until by mutableLongStateOf(0L)
        private set
    /** Stop when this episode ends, instead of going on to the next. */
    var atEnd by mutableStateOf(false)
        private set

    val on: Boolean get() = until > 0 || atEnd

    fun set(minutes: Int) {
        atEnd = minutes < 0
        until = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L
    }

    fun off() = set(0)

    /** "25 min" / "End of episode" / null. */
    fun label(now: Long = System.currentTimeMillis()): String? = when {
        atEnd -> "End of episode"
        until > now -> "${((until - now + 59_999) / 60_000)} min"
        else -> null
    }

    val choices = listOf(0 to "Off", 15 to "15 minutes", 30 to "30 minutes", 45 to "45 minutes", 60 to "1 hour", 90 to "1 hour 30 minutes", -1 to "End of this episode")
}
